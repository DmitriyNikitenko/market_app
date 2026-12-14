package repository

import (
	"context"
	"order_service/internal/model"
	"os"
	"testing"

	"github.com/jackc/pgx/v5/pgxpool"
)

func setupOrderTestDB(t *testing.T) *pgxpool.Pool {
	t.Helper()

	dsn := os.Getenv("TEST_DATABASE_URL")
	if dsn == "" {
		t.Skip("TEST_DATABASE_URL is not set")
	}

	ctx := context.Background()
	pool, err := pgxpool.New(ctx, dsn)
	if err != nil {
		t.Fatalf("failed to create connection pool: %v", err)
	}

	if err := pool.Ping(ctx); err != nil {
		pool.Close()
		t.Fatalf("database ping failed: %v", err)
	}

	query := "TRUNCATE TABLE order_items, orders, cart_items, favourites RESTART IDENTITY CASCADE"
	if _, err := pool.Exec(ctx, query); err != nil {
		pool.Close()
		t.Fatalf("failed to truncate order tables: %v", err)
	}

	t.Cleanup(pool.Close)
	return pool
}

func TestOrderRepository_CheckoutTransaction(t *testing.T) {
	pool := setupOrderTestDB(t)
	ctx := context.Background()

	cartRepo := NewCartRepository(pool)
	orderRepo := NewOrderRepository(pool)
	const userID = 10

	// 1. Кладём два товара в корзину
	if err := cartRepo.AddItem(ctx, model.CartItem{UserID: userID, ProductID: 1, Quantity: 2}); err != nil {
		t.Fatalf("AddItem 1 failed: %v", err)
	}
	if err := cartRepo.AddItem(ctx, model.CartItem{UserID: userID, ProductID: 3, Quantity: 1}); err != nil {
		t.Fatalf("AddItem 2 failed: %v", err)
	}

	orderID, err := orderRepo.Checkout(ctx, userID)
	if err != nil {
		t.Fatalf("Checkout failed: %v", err)
	}
	if orderID <= 0 {
		t.Fatalf("expected positive orderID, got %d", orderID)
	}

	var ordersCount, orderItemsCount, cartCount int
	if err := pool.QueryRow(ctx, "SELECT COUNT(*) FROM orders WHERE id = $1 AND user_id = $2", orderID, userID).Scan(&ordersCount); err != nil {
		t.Fatalf("failed to query orders: %v", err)
	}
	if ordersCount != 1 {
		t.Errorf("expected 1 row in orders, got %d", ordersCount)
	}

	if err := pool.QueryRow(ctx, "SELECT COUNT(*) FROM order_items WHERE order_id = $1", orderID).Scan(&orderItemsCount); err != nil {
		t.Fatalf("failed to query order_items: %v", err)
	}
	if orderItemsCount != 2 {
		t.Errorf("expected 2 rows in order_items, got %d", orderItemsCount)
	}

	if err := pool.QueryRow(ctx, "SELECT COUNT(*) FROM cart_items WHERE user_id = $1", userID).Scan(&cartCount); err != nil {
		t.Fatalf("failed to query cart_items: %v", err)
	}
	if cartCount != 0 {
		t.Errorf("expected cart_items to be cleared after checkout, got %d rows", cartCount)
	}

	if _, err := orderRepo.Checkout(ctx, userID); err == nil {
		t.Fatal("expected error when checking out empty cart, got nil")
	}

	var totalOrders int
	if err := pool.QueryRow(ctx, "SELECT COUNT(*) FROM orders WHERE user_id = $1", userID).Scan(&totalOrders); err != nil {
		t.Fatalf("failed to count orders after failed checkout: %v", err)
	}
	if totalOrders != 1 {
		t.Errorf("expected rollback to leave orders count at 1, got %d", totalOrders)
	}
}
