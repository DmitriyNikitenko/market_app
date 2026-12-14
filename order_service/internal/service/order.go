package service

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"order_service/internal/model"
	"order_service/internal/pkg"
	"strings"
	"time"

	"go.uber.org/zap"
)

var (
	ErrProductsDeleted     = errors.New("некоторые товары из корзины были удалены из меню и убраны из корзины")
	ErrProductsUnavailable = errors.New("некоторые товары из корзины сейчас недоступны для заказа")
)

type OrderRepository interface {
	Checkout(ctx context.Context, userID uint64) (int, error)
	DeleteUserData(ctx context.Context, userID int64) error
}

type OrderCartRepository interface {
	GetByUserID(ctx context.Context, userID int64) ([]model.CartItem, error)
	RemoveItem(ctx context.Context, userID int64, productID int) error
}

type OrderService struct {
	repo       OrderRepository
	cartRepo   OrderCartRepository
	catalogURL string
	client     *http.Client
}

func NewOrderService(repo OrderRepository, cartRepo OrderCartRepository, catalogURL string) *OrderService {
	return &OrderService{
		repo:       repo,
		cartRepo:   cartRepo,
		catalogURL: strings.TrimRight(catalogURL, "/"),
		client:     &http.Client{Timeout: 5 * time.Second},
	}
}

func (s *OrderService) Checkout(ctx context.Context, userID uint64) (int, error) {
	log := pkg.FromContext(ctx)

	if s.cartRepo != nil && s.catalogURL != "" {
		items, err := s.cartRepo.GetByUserID(ctx, int64(userID))
		if err != nil {
			log.Error("Failed to get cart items before checkout", zap.Error(err))
			return 0, errors.New("failed to verify cart items")
		}
		if len(items) == 0 {
			return 0, ErrCartEmpty
		}

		url := fmt.Sprintf("%s/api/menu", s.catalogURL)
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, url, nil)
		if err != nil {
			return 0, errors.New("internal error")
		}

		resp, err := s.client.Do(req)
		if err != nil {
			log.Error("Failed to reach catalog service during checkout", zap.Error(err), zap.String("url", url))
			return 0, errors.New("catalog service is unavailable")
		}
		defer resp.Body.Close()

		if resp.StatusCode != http.StatusOK {
			return 0, errors.New("failed to verify products in catalog")
		}

		var menu []model.CatalogProduct
		if err := json.NewDecoder(resp.Body).Decode(&menu); err != nil {
			return 0, errors.New("invalid response from catalog service")
		}

		menuMap := make(map[int]model.CatalogProduct, len(menu))
		for _, p := range menu {
			menuMap[p.ID] = p
		}

		hasDeleted := false
		hasUnavailable := false
		for _, item := range items {
			p, exists := menuMap[item.ProductID]
			if !exists {
				hasDeleted = true
				_ = s.cartRepo.RemoveItem(ctx, int64(userID), item.ProductID)
				continue
			}
			if !p.IsAvailable {
				hasUnavailable = true
			}
		}

		if hasDeleted {
			return 0, ErrProductsDeleted
		}
		if hasUnavailable {
			return 0, ErrProductsUnavailable
		}
	}

	orderID, err := s.repo.Checkout(ctx, userID)
	if err != nil {
		return 0, fmt.Errorf("checkout error: %w", err)
	}
	return orderID, nil
}

func (s *OrderService) DeleteUserData(ctx context.Context, userID int64) error {
	if userID <= 0 {
		return errors.New("invalid user_id")
	}
	if err := s.repo.DeleteUserData(ctx, userID); err != nil {
		return fmt.Errorf("failed to delete user data: %w", err)
	}
	return nil
}
