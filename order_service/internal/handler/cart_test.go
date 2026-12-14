package handler

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"order_service/internal/model"
	"order_service/internal/service"
	"testing"

	"github.com/gin-gonic/gin"
)

type stubCartRepo struct {
	items []model.CartItem
}

func (s *stubCartRepo) AddItem(ctx context.Context, item model.CartItem) error { return nil }
func (s *stubCartRepo) GetByUserID(ctx context.Context, userID int64) ([]model.CartItem, error) {
	return s.items, nil
}
func (s *stubCartRepo) UpdateQuantity(ctx context.Context, userID int64, productID int, quantity int) error {
	return nil
}
func (s *stubCartRepo) RemoveItem(ctx context.Context, userID int64, productID int) error { return nil }
func (s *stubCartRepo) ClearCart(ctx context.Context, userID int64) error                 { return nil }

type stubFavouriteRepo struct {
	ids []int
}

func (s *stubFavouriteRepo) Add(ctx context.Context, userID int64, productID int) error { return nil }
func (s *stubFavouriteRepo) GetByUserID(ctx context.Context, userID int64) ([]int, error) {
	return s.ids, nil
}
func (s *stubFavouriteRepo) Remove(ctx context.Context, userID int64, productID int) error {
	return nil
}

type stubOrderRepo struct {
	orderID int
	err     error
}

func (s *stubOrderRepo) Checkout(ctx context.Context, userID uint64) (int, error) {
	return s.orderID, s.err
}

func (s *stubOrderRepo) DeleteUserData(ctx context.Context, userID int64) error {
	return s.err
}

func setupOrderRouter(cartSvc *service.CartService, orderSvc *service.OrderService, favSvc *service.FavouriteService) *gin.Engine {
	gin.SetMode(gin.TestMode)
	r := gin.New()
	r.Use(func(c *gin.Context) {
		c.Set("userID", int64(10))
		c.Next()
	})

	ch := NewCartHandler(cartSvc)
	oh := NewOrderHandler(orderSvc)
	fh := NewFavouriteHandler(favSvc)

	r.POST("/api/cart", ch.AddItem)
	r.GET("/api/cart", ch.GetCart)
	r.PUT("/api/cart", ch.UpdateItem)
	r.DELETE("/api/cart/:product_id", ch.RemoveItem)
	r.DELETE("/api/cart", ch.ClearCart)
	r.POST("/api/cart/promo", ch.ApplyPromo)
	r.POST("/api/checkout", oh.Checkout)

	r.POST("/api/favourites", fh.ChooseAsFavourite)
	r.GET("/api/favourites", fh.GetFavourites)
	r.DELETE("/api/favourites/:product_id", fh.RemoveFavourite)
	return r
}

func TestAllOrderHandlers(t *testing.T) {
	catalogSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/api/menu/1":
			_ = json.NewEncoder(w).Encode(model.CatalogProduct{ID: 1, Name: "Latte", Price: 290, IsAvailable: true})
		case "/api/menu":
			_ = json.NewEncoder(w).Encode([]model.CatalogProduct{{ID: 1, Name: "Latte", Price: 290, IsAvailable: true}})
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	}))
	defer catalogSrv.Close()

	promoSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusOK)
		_, _ = w.Write([]byte(`{"is_valid":true,"discount_amount":50}`))
	}))
	defer promoSrv.Close()

	cartRepo := &stubCartRepo{items: []model.CartItem{{UserID: 10, ProductID: 1, Quantity: 2}}}
	cartSvc := service.NewCartService(cartRepo, catalogSrv.URL, promoSrv.URL)
	orderSvc := service.NewOrderService(&stubOrderRepo{orderID: 77}, cartRepo, catalogSrv.URL)
	favSvc := service.NewFavouriteService(&stubFavouriteRepo{ids: []int{1}}, catalogSrv.URL)
	r := setupOrderRouter(cartSvc, orderSvc, favSvc)

	wBad := httptest.NewRecorder()
	r.ServeHTTP(wBad, httptest.NewRequest(http.MethodPost, "/api/cart", bytes.NewBufferString("{bad")))
	if wBad.Code != http.StatusBadRequest {
		t.Errorf("expected 400 for malformed JSON, got %d", wBad.Code)
	}

	validItem, _ := json.Marshal(model.CartItem{ProductID: 1, Quantity: 2})
	wAdd := httptest.NewRecorder()
	r.ServeHTTP(wAdd, httptest.NewRequest(http.MethodPost, "/api/cart", bytes.NewBuffer(validItem)))
	if wAdd.Code != http.StatusCreated {
		t.Errorf("expected 201 on AddItem, got %d", wAdd.Code)
	}

	wGet := httptest.NewRecorder()
	r.ServeHTTP(wGet, httptest.NewRequest(http.MethodGet, "/api/cart", nil))
	if wGet.Code != http.StatusOK {
		t.Errorf("expected 200 on GetCart, got %d", wGet.Code)
	}

	updItem, _ := json.Marshal(model.CartItem{ProductID: 1, Quantity: 3})
	wUpd := httptest.NewRecorder()
	r.ServeHTTP(wUpd, httptest.NewRequest(http.MethodPut, "/api/cart", bytes.NewBuffer(updItem)))
	if wUpd.Code != http.StatusOK {
		t.Errorf("expected 200 on UpdateItem, got %d", wUpd.Code)
	}

	wRemBad := httptest.NewRecorder()
	r.ServeHTTP(wRemBad, httptest.NewRequest(http.MethodDelete, "/api/cart/invalid", nil))
	if wRemBad.Code != http.StatusBadRequest {
		t.Errorf("expected 400 on invalid RemoveItem id, got %d", wRemBad.Code)
	}

	wRemOK := httptest.NewRecorder()
	r.ServeHTTP(wRemOK, httptest.NewRequest(http.MethodDelete, "/api/cart/1", nil))
	if wRemOK.Code != http.StatusOK {
		t.Errorf("expected 200 on RemoveItem, got %d", wRemOK.Code)
	}

	wClear := httptest.NewRecorder()
	r.ServeHTTP(wClear, httptest.NewRequest(http.MethodDelete, "/api/cart", nil))
	if wClear.Code != http.StatusOK {
		t.Errorf("expected 200 on ClearCart, got %d", wClear.Code)
	}

	emptyPromo, _ := json.Marshal(model.ApplyPromoRequest{Code: ""})
	wPromoEmpty := httptest.NewRecorder()
	r.ServeHTTP(wPromoEmpty, httptest.NewRequest(http.MethodPost, "/api/cart/promo", bytes.NewBuffer(emptyPromo)))
	if wPromoEmpty.Code != http.StatusBadRequest {
		t.Errorf("expected 400 for empty promo, got %d", wPromoEmpty.Code)
	}

	validPromo, _ := json.Marshal(model.ApplyPromoRequest{Code: "COFFEE"})
	wPromoOK := httptest.NewRecorder()
	r.ServeHTTP(wPromoOK, httptest.NewRequest(http.MethodPost, "/api/cart/promo", bytes.NewBuffer(validPromo)))
	if wPromoOK.Code != http.StatusOK {
		t.Errorf("expected 200 for valid promo, got %d", wPromoOK.Code)
	}

	favBody, _ := json.Marshal(model.FavoriteItem{ProductID: 1})
	wFavAdd := httptest.NewRecorder()
	r.ServeHTTP(wFavAdd, httptest.NewRequest(http.MethodPost, "/api/favourites", bytes.NewBuffer(favBody)))
	if wFavAdd.Code != http.StatusCreated {
		t.Errorf("expected 201 on ChooseAsFavourite, got %d", wFavAdd.Code)
	}

	wFavGet := httptest.NewRecorder()
	r.ServeHTTP(wFavGet, httptest.NewRequest(http.MethodGet, "/api/favourites", nil))
	if wFavGet.Code != http.StatusOK {
		t.Errorf("expected 200 on GetFavourites, got %d", wFavGet.Code)
	}

	wFavDelBad := httptest.NewRecorder()
	r.ServeHTTP(wFavDelBad, httptest.NewRequest(http.MethodDelete, "/api/favourites/abc", nil))
	if wFavDelBad.Code != http.StatusBadRequest {
		t.Errorf("expected 400 on invalid RemoveFavourite id, got %d", wFavDelBad.Code)
	}

	wFavDelOK := httptest.NewRecorder()
	r.ServeHTTP(wFavDelOK, httptest.NewRequest(http.MethodDelete, "/api/favourites/1", nil))
	if wFavDelOK.Code != http.StatusOK {
		t.Errorf("expected 200 on RemoveFavourite, got %d", wFavDelOK.Code)
	}

	wCheckout := httptest.NewRecorder()
	r.ServeHTTP(wCheckout, httptest.NewRequest(http.MethodPost, "/api/checkout", nil))
	if wCheckout.Code != http.StatusCreated {
		t.Errorf("expected 201 on Checkout, got %d", wCheckout.Code)
	}

	rErr := setupOrderRouter(cartSvc, service.NewOrderService(&stubOrderRepo{err: errors.New("empty cart")}, nil, ""), favSvc)
	wCheckoutErr := httptest.NewRecorder()
	rErr.ServeHTTP(wCheckoutErr, httptest.NewRequest(http.MethodPost, "/api/checkout", nil))
	if wCheckoutErr.Code != http.StatusInternalServerError {
		t.Errorf("expected 500 on Checkout error, got %d", wCheckoutErr.Code)
	}
}
