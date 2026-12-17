package service

import (
	"catalog_service/internal/model"
	"context"
	"errors"
	"testing"
)

type mockProductRepo struct {
	products []model.Product
	product  model.Product
	err      error
}

func (m *mockProductRepo) GetAll(ctx context.Context) ([]model.Product, error) {
	return m.products, m.err
}

func (m *mockProductRepo) GetByID(ctx context.Context, id int) (model.Product, error) {
	return m.product, m.err
}

func (m *mockProductRepo) Create(ctx context.Context, p model.Product) (model.Product, error) {
	if m.err != nil {
		return model.Product{}, m.err
	}
	p.ID = 1
	return p, nil
}

func (m *mockProductRepo) Update(ctx context.Context, id int, p model.Product) error {
	return m.err
}

func (m *mockProductRepo) Delete(ctx context.Context, id int) error {
	return m.err
}

func TestProductService_Create(t *testing.T) {
	tests := []struct {
		name    string
		input   model.Product
		repoErr error
		wantErr bool
	}{
		{
			name: "successfully creates product",
			input: model.Product{
				Name:        "Cappuccino",
				Price:       260,
				Category:    "Coffee",
				IsAvailable: true,
			},
			wantErr: false,
		},
		{
			name: "fails when product name is empty",
			input: model.Product{
				Name:  "",
				Price: 260,
			},
			wantErr: true,
		},
		{
			name: "fails when price is zero or negative",
			input: model.Product{
				Name:  "Espresso",
				Price: 0,
			},
			wantErr: true,
		},
		{
			name: "fails on repository database error",
			input: model.Product{
				Name:  "Latte",
				Price: 290,
			},
			repoErr: errors.New("db error"),
			wantErr: true,
		},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			svc := NewProductService(&mockProductRepo{err: tt.repoErr})
			created, err := svc.Create(context.Background(), tt.input)

			if (err != nil) != tt.wantErr {
				t.Fatalf("expected error=%v, got err=%v", tt.wantErr, err)
			}
			if !tt.wantErr && created.ID != 1 {
				t.Errorf("expected ID=1, got %d", created.ID)
			}
		})
	}
}

func TestProductService_GetByID(t *testing.T) {
	repo := &mockProductRepo{
		product: model.Product{ID: 5, Name: "Cheesecake", Price: 320},
	}
	svc := NewProductService(repo)

	if _, err := svc.GetByID(context.Background(), 0); err == nil {
		t.Fatal("expected error for id=0, got nil")
	}

	got, err := svc.GetByID(context.Background(), 5)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if got.Name != "Cheesecake" {
		t.Errorf("expected 'Cheesecake', got %q", got.Name)
	}
}

func TestProductService_UpdateAndDelete(t *testing.T) {
	svc := NewProductService(&mockProductRepo{})

	if err := svc.Update(context.Background(), -1, model.Product{Name: "Test Product", Price: 100}); err == nil {
		t.Error("expected Update error when id <= 0")
	}
	if err := svc.Update(context.Background(), 1, model.Product{Name: "Test Product", Price: -50}); err == nil {
		t.Error("expected Update error when price <= 0")
	}
	if err := svc.Update(context.Background(), 1, model.Product{Name: "Test Product", Price: 150}); err != nil {
		t.Errorf("unexpected Update error: %v", err)
	}

	if err := svc.Delete(context.Background(), 0); err == nil {
		t.Error("expected Delete error when id <= 0")
	}
	if err := svc.Delete(context.Background(), 1); err != nil {
		t.Errorf("unexpected Delete error: %v", err)
	}
}
