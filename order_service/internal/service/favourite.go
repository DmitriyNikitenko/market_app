package service

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"order_service/internal/model"
	"order_service/internal/pkg"
	"time"

	"go.uber.org/zap"
)

type FavouriteRepository interface {
	Add(ctx context.Context, userID int64, productID int) error
	GetByUserID(ctx context.Context, userID int64) ([]int, error)
	Remove(ctx context.Context, userID int64, productID int) error
}

type FavouriteService struct {
	repo       FavouriteRepository
	catalogURL string
	client     *http.Client
}

func NewFavouriteService(repo FavouriteRepository, catalogURL string) *FavouriteService {
	return &FavouriteService{
		repo:       repo,
		catalogURL: catalogURL,
		client:     &http.Client{Timeout: 5 * time.Second},
	}
}

func (s *FavouriteService) ChooseAsFavourite(ctx context.Context, userID int64, productID int) error {
	log := pkg.FromContext(ctx)

	if productID <= 0 {
		log.Warn("Attempted to add invalid product_id to favourites", zap.Int("product_id", productID))
		return errors.New("invalid product_id")
	}

	url := fmt.Sprintf("%s/api/menu/%d", s.catalogURL, productID)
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
		log.Warn("Product not found in catalog", zap.Int("product_id", productID))
		return errors.New("product does not exist")
	}
	if resp.StatusCode != http.StatusOK {
		log.Error("Catalog service returned error", zap.Int("status", resp.StatusCode))
		return errors.New("failed to verify product")
	}

	log.Info("Product verified via catalog, adding to favourites", zap.Int64("user_id", userID), zap.Int("product_id", productID))
	return s.repo.Add(ctx, userID, productID)
}

func (s *FavouriteService) GetFavourites(ctx context.Context, userID int64) ([]model.FavoriteProductResponse, error) {
	log := pkg.FromContext(ctx)

	productIDs, err := s.repo.GetByUserID(ctx, userID)
	if err != nil {
		log.Error("Failed to get favourite product IDs from db", zap.Error(err))
		return nil, err
	}

	if len(productIDs) == 0 {
		return []model.FavoriteProductResponse{}, nil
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

	result := make([]model.FavoriteProductResponse, 0, len(productIDs))
	for _, id := range productIDs {
		if p, ok := menuMap[id]; ok {
			result = append(result, model.FavoriteProductResponse{
				ProductID:   p.ID,
				Name:        p.Name,
				Price:       p.Price,
				Category:    p.Category,
				IsAvailable: p.IsAvailable,
				Image:       p.Image,
			})
		}
	}

	return result, nil
}

func (s *FavouriteService) RemoveFavourite(ctx context.Context, userID int64, productID int) error {
	if productID <= 0 {
		return errors.New("invalid product_id")
	}
	return s.repo.Remove(ctx, userID, productID)
}
