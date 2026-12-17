package service

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"order_service/internal/model"
	"testing"
)

type mockCartRepo struct {
	items       []model.CartItem
	addedItem   *model.CartItem
	updatedQty  int
	removedID   int
	getItemsErr error
	addItemErr  error
}

func (m *mockCartRepo) AddItem(ctx context.Context, item model.CartItem) error {
	m.addedItem = &item
	return m.addItemErr
}

func (m *mockCartRepo) GetByUserID(ctx context.Context, userID int64) ([]model.CartItem, error) {
	return m.items, m.getItemsErr
}

func (m *mockCartRepo) UpdateQuantity(ctx context.Context, userID int64, productID int, quantity int) error {
	m.updatedQty = quantity
	return nil
}

func (m *mockCartRepo) RemoveItem(ctx context.Context, userID int64, productID int) error {
	m.removedID = productID
	return nil
}

func (m *mockCartRepo) ClearCart(ctx context.Context, userID int64) error {
	m.items = nil
	return nil
}

func newMockCatalogServer() *httptest.Server {
	return httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/api/menu/1":
			_ = json.NewEncoder(w).Encode(model.CatalogProduct{
				ID: 1, Name: "Cappuccino", Price: 260, IsAvailable: true,
			})
		case "/api/menu/2":
			_ = json.NewEncoder(w).Encode(model.CatalogProduct{
				ID: 2, Name: "Croissant", Price: 240, IsAvailable: false,
			})
		case "/api/menu":
			_ = json.NewEncoder(w).Encode([]model.CatalogProduct{
				{ID: 1, Name: "Cappuccino", Price: 260, IsAvailable: true},
				{ID: 3, Name: "Cheesecake", Price: 320, IsAvailable: true},
			})
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	}))
}

func TestCartService_AddItem(t *testing.T) {
	catalogSrv := newMockCatalogServer()
	defer catalogSrv.Close()

	tests := []struct {
		name    string
		item    model.CartItem
		wantErr bool
	}{
		{
			name:    "successfully adds available product",
			item:    model.CartItem{UserID: 10, ProductID: 1, Quantity: 2},
			wantErr: false,
		},
		{
			name:    "fails with invalid product_id",
			item:    model.CartItem{UserID: 10, ProductID: 0, Quantity: 1},
			wantErr: true,
		},
		{
			name:    "fails with zero quantity",
			item:    model.CartItem{UserID: 10, ProductID: 1, Quantity: 0},
			wantErr: true,
		},
		{
			name:    "fails when product is not found in catalog",
			item:    model.CartItem{UserID: 10, ProductID: 999, Quantity: 1},
			wantErr: true,
		},
		{
			name:    "fails when product is unavailable (is_available=false)",
			item:    model.CartItem{UserID: 10, ProductID: 2, Quantity: 1},
			wantErr: true,
		},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			repo := &mockCartRepo{}
			svc := NewCartService(repo, catalogSrv.URL, "")

			err := svc.AddItem(context.Background(), tt.item)
			if (err != nil) != tt.wantErr {
				t.Fatalf("expected error=%v, got err=%v", tt.wantErr, err)
			}
			if !tt.wantErr && (repo.addedItem == nil || repo.addedItem.ProductID != tt.item.ProductID) {
				t.Errorf("product was not saved to repository")
			}
		})
	}
}

func TestCartService_GetCart(t *testing.T) {
	catalogSrv := newMockCatalogServer()
	defer catalogSrv.Close()

	repo := &mockCartRepo{
		items: []model.CartItem{
			{UserID: 10, ProductID: 1, Quantity: 2},
			{UserID: 10, ProductID: 3, Quantity: 1},
		},
	}
	svc := NewCartService(repo, catalogSrv.URL, "")

	cart, err := svc.GetCart(context.Background(), 10)
	if err != nil {
		t.Fatalf("unexpected GetCart error: %v", err)
	}
	if len(cart) != 2 {
		t.Fatalf("expected 2 items in cart, got %d", len(cart))
	}
	if cart[0].Name != "Cappuccino" || cart[0].Quantity != 2 {
		t.Errorf("unexpected first cart item data: %+v", cart[0])
	}
}

func TestCartService_UpdateQuantity(t *testing.T) {
	repo := &mockCartRepo{}
	svc := NewCartService(repo, "", "")

	if err := svc.UpdateQuantity(context.Background(), 10, 1, 5); err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if repo.updatedQty != 5 {
		t.Errorf("expected quantity updated to 5, got %d", repo.updatedQty)
	}

	if err := svc.UpdateQuantity(context.Background(), 10, 1, 0); err != nil {
		t.Fatalf("unexpected error when removing via quantity=0: %v", err)
	}
	if repo.removedID != 1 {
		t.Errorf("expected product_id=1 to be removed, got %d", repo.removedID)
	}
}

func TestCartService_ApplyPromo(t *testing.T) {
	catalogSrv := newMockCatalogServer()
	defer catalogSrv.Close()

	var receivedReq model.PromoServiceRequest
	promoSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/api/v1/promocodes/apply" {
			w.WriteHeader(http.StatusNotFound)
			return
		}
		_ = json.NewDecoder(r.Body).Decode(&receivedReq)
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusOK)
		_, _ = w.Write([]byte(`{"is_valid":true,"discount_amount":100,"final_total":740}`))
	}))
	defer promoSrv.Close()

	svcEmpty := NewCartService(&mockCartRepo{}, catalogSrv.URL, promoSrv.URL)
	if _, _, err := svcEmpty.ApplyPromo(context.Background(), 10, "   "); !errors.Is(err, ErrEmptyPromo) {
		t.Errorf("expected ErrEmptyPromo, got %v", err)
	}

	if _, _, err := svcEmpty.ApplyPromo(context.Background(), 10, "COFFEE"); !errors.Is(err, ErrCartEmpty) {
		t.Errorf("expected ErrCartEmpty, got %v", err)
	}

	repo := &mockCartRepo{
		items: []model.CartItem{
			{UserID: 10, ProductID: 1, Quantity: 2},
			{UserID: 10, ProductID: 3, Quantity: 1},
		},
	}
	svc := NewCartService(repo, catalogSrv.URL, promoSrv.URL)

	body, status, err := svc.ApplyPromo(context.Background(), 10, " COFFEE ")
	if err != nil {
		t.Fatalf("unexpected ApplyPromo error: %v", err)
	}
	if status != http.StatusOK {
		t.Errorf("expected status 200, got %d", status)
	}
	if receivedReq.Code != "COFFEE" || receivedReq.CartTotal != 840 {
		t.Errorf("unexpected payload sent to promo_service: %+v", receivedReq)
	}
	if len(body) == 0 {
		t.Error("expected non-empty response body from promo_service")
	}
}
