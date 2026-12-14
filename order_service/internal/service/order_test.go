package service

import (
	"context"
	"errors"
	"order_service/internal/model"
	"testing"
)

type mockOrderRepo struct {
	orderID       int
	deletedUserID int64
	err           error
}

func (m *mockOrderRepo) Checkout(ctx context.Context, userID uint64) (int, error) {
	return m.orderID, m.err
}

func (m *mockOrderRepo) DeleteUserData(ctx context.Context, userID int64) error {
	m.deletedUserID = userID
	return m.err
}

func TestOrderService_Checkout(t *testing.T) {
	catalogSrv := newMockCatalogServer()
	defer catalogSrv.Close()

	cartOK := &mockCartRepo{
		items: []model.CartItem{{UserID: 10, ProductID: 1, Quantity: 2}},
	}
	svcSuccess := NewOrderService(&mockOrderRepo{orderID: 42}, cartOK, catalogSrv.URL)
	id, err := svcSuccess.Checkout(context.Background(), 10)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if id != 42 {
		t.Errorf("expected orderID=42, got %d", id)
	}

	cartWithDeleted := &mockCartRepo{
		items: []model.CartItem{
			{UserID: 10, ProductID: 1, Quantity: 1},
			{UserID: 10, ProductID: 999, Quantity: 1},
		},
	}
	svcDeleted := NewOrderService(&mockOrderRepo{orderID: 43}, cartWithDeleted, catalogSrv.URL)
	if _, err := svcDeleted.Checkout(context.Background(), 10); !errors.Is(err, ErrProductsDeleted) {
		t.Fatalf("expected ErrProductsDeleted, got %v", err)
	}
	if cartWithDeleted.removedID != 999 {
		t.Errorf("expected deleted product 999 to be removed from cart, got %d", cartWithDeleted.removedID)
	}

	svcEmpty := NewOrderService(&mockOrderRepo{}, &mockCartRepo{}, catalogSrv.URL)
	if _, err := svcEmpty.Checkout(context.Background(), 10); !errors.Is(err, ErrCartEmpty) {
		t.Fatalf("expected ErrCartEmpty, got %v", err)
	}
}

func TestOrderService_DeleteUserData(t *testing.T) {
	repo := &mockOrderRepo{}
	svc := NewOrderService(repo, nil, "")

	if err := svc.DeleteUserData(context.Background(), 0); err == nil {
		t.Fatal("expected error for userID=0, got nil")
	}

	if err := svc.DeleteUserData(context.Background(), 10); err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if repo.deletedUserID != 10 {
		t.Errorf("expected deletedUserID=10, got %d", repo.deletedUserID)
	}
}
