package service

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"math"
	"net/http"
	"order_service/internal/model"
	"order_service/internal/pkg"
	"strings"
	"time"

	"go.uber.org/zap"
)

var (
	ErrCartEmpty  = errors.New("корзина пуста")
	ErrEmptyPromo = errors.New("промокод не указан")
)

type CartRepository interface {
	AddItem(ctx context.Context, item model.CartItem) error
	GetByUserID(ctx context.Context, userID int64) ([]model.CartItem, error)
	UpdateQuantity(ctx context.Context, userID int64, productID int, quantity int) error
	RemoveItem(ctx context.Context, userID int64, productID int) error
	ClearCart(ctx context.Context, userID int64) error
}

type CartService struct {
	repo       CartRepository
	catalogURL string
	promoURL   string
	client     *http.Client
}

func NewCartService(repo CartRepository, catalogURL string, promoURL string) *CartService {
	return &CartService{
		repo:       repo,
		catalogURL: catalogURL,
		promoURL:   promoURL,
		client:     &http.Client{Timeout: 5 * time.Second},
	}
}

func (s *CartService) AddItem(ctx context.Context, item model.CartItem) error {
	log := pkg.FromContext(ctx)

	if item.ProductID <= 0 {
		return errors.New("invalid product_id")
	}

	if item.Quantity <= 0 {
		log.Warn("Attempted to add item with invalid quantity", zap.Int("quantity", item.Quantity))
		return errors.New("quantity must be greater than zero")
	}

	url := fmt.Sprintf("%s/api/menu/%d", s.catalogURL, item.ProductID)
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, url, nil)
	if err != nil {
		log.Error("Failed to create request to catalog", zap.Error(err))
		return errors.New("internal error")
	}

	resp, err := s.client.Do(req)
	if err != nil {
		log.Error("Failed to reach catalog service", zap.Error(err), zap.String("url", url))
		return errors.New("catalog service is unavailable")
	}
	defer resp.Body.Close()

	if resp.StatusCode == http.StatusNotFound {
		log.Warn("Product not found in catalog", zap.Int("product_id", item.ProductID))
		return errors.New("product does not exist")
	}
	if resp.StatusCode != http.StatusOK {
		log.Error("Catalog service returned error", zap.Int("status", resp.StatusCode))
		return errors.New("failed to verify product")
	}

	var product model.CatalogProduct
	if err := json.NewDecoder(resp.Body).Decode(&product); err != nil {
		log.Error("Failed to decode catalog product response", zap.Error(err))
		return errors.New("invalid response from catalog service")
	}
	if !product.IsAvailable {
		log.Warn("Attempted to add unavailable product to cart", zap.Int("product_id", item.ProductID))
		return errors.New("product is not available")
	}

	log.Info("Product verified via catalog, adding to cart", zap.Int("product_id", item.ProductID))
	return s.repo.AddItem(ctx, item)
}

func (s *CartService) GetCart(ctx context.Context, userID int64) ([]model.CartProductResponse, error) {
	log := pkg.FromContext(ctx)

	items, err := s.repo.GetByUserID(ctx, userID)
	if err != nil {
		log.Error("Failed to get cart items from db", zap.Error(err))
		return nil, err
	}

	if len(items) == 0 {
		return []model.CartProductResponse{}, nil
	}

	url := fmt.Sprintf("%s/api/menu", s.catalogURL)
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, url, nil)
	if err != nil {
		log.Error("Failed to create request to catalog menu", zap.Error(err))
		return nil, errors.New("internal error")
	}

	resp, err := s.client.Do(req)
	if err != nil {
		log.Error("Failed to reach catalog service", zap.Error(err), zap.String("url", url))
		return nil, errors.New("catalog service is unavailable")
	}
	defer resp.Body.Close()

	if resp.StatusCode != http.StatusOK {
		log.Error("Catalog service returned error on menu fetch", zap.Int("status", resp.StatusCode))
		return nil, errors.New("failed to fetch catalog menu")
	}

	var menu []model.CatalogProduct
	if err := json.NewDecoder(resp.Body).Decode(&menu); err != nil {
		log.Error("Failed to decode catalog menu response", zap.Error(err))
		return nil, errors.New("invalid response from catalog service")
	}

	menuMap := make(map[int]model.CatalogProduct, len(menu))
	for _, p := range menu {
		menuMap[p.ID] = p
	}

	result := make([]model.CartProductResponse, 0, len(items))
	for _, item := range items {
		p, ok := menuMap[item.ProductID]
		if !ok {
			log.Info("Removing deleted product from user cart",
				zap.Int64("user_id", userID),
				zap.Int("product_id", item.ProductID),
			)
			_ = s.repo.RemoveItem(ctx, userID, item.ProductID)
			continue
		}

		result = append(result, model.CartProductResponse{
			ProductID:   p.ID,
			Name:        p.Name,
			Price:       p.Price,
			Category:    p.Category,
			IsAvailable: p.IsAvailable,
			Image:       p.Image,
			Quantity:    item.Quantity,
		})
	}

	return result, nil
}

func (s *CartService) UpdateQuantity(ctx context.Context, userID int64, productID int, quantity int) error {
	if productID <= 0 {
		return errors.New("invalid product_id")
	}

	if quantity <= 0 {
		return s.repo.RemoveItem(ctx, userID, productID)
	}

	return s.repo.UpdateQuantity(ctx, userID, productID, quantity)
}

func (s *CartService) RemoveItem(ctx context.Context, userID int64, productID int) error {
	if productID <= 0 {
		return errors.New("invalid product_id")
	}
	return s.repo.RemoveItem(ctx, userID, productID)
}

func (s *CartService) ClearCart(ctx context.Context, userID int64) error {
	return s.repo.ClearCart(ctx, userID)
}

func (s *CartService) ApplyPromo(ctx context.Context, userID int64, code string) ([]byte, int, error) {
	log := pkg.FromContext(ctx)

	cleanCode := strings.TrimSpace(code)
	if cleanCode == "" {
		return nil, 0, ErrEmptyPromo
	}

	items, err := s.GetCart(ctx, userID)
	if err != nil {
		return nil, 0, err
	}

	if len(items) == 0 {
		return nil, 0, ErrCartEmpty
	}

	var rawTotal float64
	for _, item := range items {
		if !item.IsAvailable {
			return nil, 0, ErrProductsUnavailable
		}
		rawTotal += item.Price * float64(item.Quantity)
	}
	cartTotal := math.Round(rawTotal*100) / 100

	payload, err := json.Marshal(model.PromoServiceRequest{
		Code:      cleanCode,
		CartTotal: cartTotal,
	})
	if err != nil {
		log.Error("Failed to marshal promo request", zap.Error(err))
		return nil, 0, errors.New("internal error")
	}

	url := fmt.Sprintf("%s/api/v1/promocodes/apply", strings.TrimRight(s.promoURL, "/"))
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, url, bytes.NewBuffer(payload))
	if err != nil {
		log.Error("Failed to create request to promo service", zap.Error(err))
		return nil, 0, errors.New("internal error")
	}
	req.Header.Set("Content-Type", "application/json")

	resp, err := s.client.Do(req)
	if err != nil {
		log.Error("Failed to reach promo service", zap.Error(err), zap.String("url", url))
		return nil, 0, errors.New("promo service is unavailable")
	}
	defer resp.Body.Close()

	body, err := io.ReadAll(resp.Body)
	if err != nil {
		log.Error("Failed to read promo service response body", zap.Error(err))
		return nil, 0, errors.New("failed to read response from promo service")
	}

	return body, resp.StatusCode, nil
}
