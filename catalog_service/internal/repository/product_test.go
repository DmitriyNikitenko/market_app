package repository

import (
	"catalog_service/internal/model"
	"context"
	"errors"
	"os"
	"testing"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
	"go.uber.org/zap"
)

func setupTestDB(t *testing.T) *pgxpool.Pool {
	//read the connection string
	dsn := os.Getenv("TEST_DATABASE_URL")
	if dsn == "" {
		t.Skip("TEST_DATABASE_URL is not set")
	}

	ctx := context.Background()
	//creating a connection pool
	pool, err := pgxpool.New(ctx, dsn)

	if err != nil {
		t.Fatalf("could not establish connection with test database: %v", err)
	}
	if err := pool.Ping(ctx); err != nil {
		t.Fatal("DataBase ping is failed", zap.Error(err))
	}

	query := "TRUNCATE TABLE order_items, orders, cart_items, favourites RESTART IDENTITY CASCADE"
	if _, err := pool.Exec(ctx, query); err != nil {
		pool.Close()
		t.Fatalf("failed to truncate order tables: %v", err)
	}
	t.Cleanup(pool.Close)
	return pool
}

func TestProductRepository_CRUD(t *testing.T) {
	pool := setupTestDB(t)
	repo := NewProductRepository(pool)
	ctx := context.Background()

	//Create
	created, err := repo.Create(ctx, model.Product{
		Name:        "Cappuccino",
		Price:       260,
		Category:    "Coffee",
		IsAvailable: true,
	})
	if err != nil {
		t.Fatalf("Create failed: %v", err)
	}
	if created.ID != 1 {
		t.Fatalf("expected ID=1, got %d", created.ID)
	}

	//GetByID
	got, err := repo.GetByID(ctx, created.ID)
	if err != nil {
		t.Fatalf("GetByID failed: %v", err)
	}
	if got.Name != "Cappuccino" || got.Price != 260 {
		t.Errorf("unexpected product data: %+v", got)
	}

	//GetAll
	all, err := repo.GetAll(ctx)
	if err != nil {
		t.Fatalf("GetAll failed: %v", err)
	}
	if len(all) != 1 {
		t.Errorf("expected 1 product, got %d", len(all))
	}

	//Update
	err = repo.Update(ctx, created.ID, model.Product{
		Name:        "Double Cappuccino",
		Price:       310,
		Category:    "Coffee",
		IsAvailable: false,
	})
	if err != nil {
		t.Fatalf("Update failed: %v", err)
	}

	updated, err := repo.GetByID(ctx, created.ID)
	if err != nil {
		t.Fatalf("GetByID after Update failed: %v", err)
	}
	if updated.Name != "Double Cappuccino" || updated.Price != 310 || updated.IsAvailable {
		t.Errorf("product was not updated properly: %+v", updated)
	}

	//Delete
	if err := repo.Delete(ctx, created.ID); err != nil {
		t.Fatalf("Delete failed: %v", err)
	}

	if _, err := repo.GetByID(ctx, created.ID); !errors.Is(err, pgx.ErrNoRows) {
		t.Errorf("expected pgx.ErrNoRows after delete, got %v", err)
	}
}

func TestProductRepository_DBConstraints(t *testing.T) {
	pool := setupTestDB(t)
	ctx := context.Background()

	// Проверка NOT NULL на поле name
	if _, err := pool.Exec(ctx, "INSERT INTO products (name, price, category) VALUES (NULL, 250, 'Кофе')"); err == nil {
		t.Fatal("expected NOT NULL constraint error for name, got nil")
	}

	// Проверка CHECK (price >= 0) на поле price
	if _, err := pool.Exec(ctx, "INSERT INTO products (name, price, category) VALUES ('Эспрессо', -10, 'Кофе')"); err == nil {
		t.Fatal("expected CHECK (price >= 0) constraint error for negative price, got nil")
	}
}
