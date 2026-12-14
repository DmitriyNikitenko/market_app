package service

import (
	"context"
	"errors"
	"testing"
)

type mockFavouriteRepo struct {
	ids       []int
	addedID   int
	removedID int
	err       error
}

func (m *mockFavouriteRepo) Add(ctx context.Context, userID int64, productID int) error {
	m.addedID = productID
	return m.err
}

func (m *mockFavouriteRepo) GetByUserID(ctx context.Context, userID int64) ([]int, error) {
	return m.ids, m.err
}

func (m *mockFavouriteRepo) Remove(ctx context.Context, userID int64, productID int) error {
	m.removedID = productID
	return m.err
}

func TestFavouriteService(t *testing.T) {
	catalogSrv := newMockCatalogServer()
	defer catalogSrv.Close()

	repo := &mockFavouriteRepo{ids: []int{1, 3}}
	svc := NewFavouriteService(repo, catalogSrv.URL)

	if err := svc.ChooseAsFavourite(context.Background(), 10, 0); err == nil {
		t.Error("expected error for invalid product_id")
	}
	if err := svc.ChooseAsFavourite(context.Background(), 10, 999); err == nil {
		t.Error("expected error when product does not exist")
	}
	if err := svc.ChooseAsFavourite(context.Background(), 10, 1); err != nil {
		t.Fatalf("unexpected ChooseAsFavourite error: %v", err)
	}
	if repo.addedID != 1 {
		t.Errorf("expected product_id=1 to be added, got %d", repo.addedID)
	}

	favs, err := svc.GetFavourites(context.Background(), 10)
	if err != nil {
		t.Fatalf("unexpected GetFavourites error: %v", err)
	}
	if len(favs) != 2 || favs[0].Name != "Cappuccino" {
		t.Errorf("unexpected favourites result: %+v", favs)
	}

	if err := svc.RemoveFavourite(context.Background(), 10, -1); err == nil {
		t.Error("expected error for invalid product_id on remove")
	}
	if err := svc.RemoveFavourite(context.Background(), 10, 3); err != nil {
		t.Fatalf("unexpected RemoveFavourite error: %v", err)
	}
	if repo.removedID != 3 {
		t.Errorf("expected product_id=3 to be removed, got %d", repo.removedID)
	}

	repoErr := &mockFavouriteRepo{err: errors.New("db error")}
	svcErr := NewFavouriteService(repoErr, catalogSrv.URL)
	if _, err := svcErr.GetFavourites(context.Background(), 10); err == nil {
		t.Error("expected error from repository")
	}
}
