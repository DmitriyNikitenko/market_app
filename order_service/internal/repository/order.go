package repository

import (
	"context"
	"errors"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
)

type OrderRepository struct {
	db *pgxpool.Pool
}

func NewOrderRepository(db *pgxpool.Pool) *OrderRepository {
	return &OrderRepository{db: db}
}

func (r *OrderRepository) Checkout(ctx context.Context, userID uint64) (int, error) {
	ctx, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()

	tx, err := r.db.Begin(ctx)
	if err != nil {
		return 0, err
	}
	defer tx.Rollback(ctx)

	var orderID int

	err = tx.QueryRow(ctx, "INSERT INTO orders (user_id, status) VALUES ($1, 'created') RETURNING id", userID).Scan(&orderID)
	if err != nil {
		return 0, err
	}

	queryToCopyGoods := `
		INSERT INTO order_items (order_id, product_id, quantity) 
		SELECT $1, product_id, quantity
		FROM cart_items
		WHERE user_id = $2;
	`

	cmdTag, err := tx.Exec(ctx, queryToCopyGoods, orderID, userID)
	if err != nil {
		return 0, err
	}
	if cmdTag.RowsAffected() == 0 {
		return 0, errors.New("cannot checkout empty cart")
	}

	queryToClear := `
		DELETE FROM cart_items
		WHERE user_id = $1;
	`
	_, err = tx.Exec(ctx, queryToClear, userID)
	if err != nil {
		return 0, err
	}

	err = tx.Commit(ctx)
	if err != nil {
		return 0, err
	}

	return int(orderID), nil
}

func (r *OrderRepository) DeleteUserData(ctx context.Context, userID int64) error {
	ctx, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()

	tx, err := r.db.Begin(ctx)
	if err != nil {
		return err
	}
	defer tx.Rollback(ctx)

	queries := []string{
		`DELETE FROM cart_items WHERE user_id = $1`,
		`DELETE FROM favourites WHERE user_id = $1`,
		`DELETE FROM order_items WHERE order_id IN (SELECT id FROM orders WHERE user_id = $1)`,
		`DELETE FROM orders WHERE user_id = $1`,
	}

	for _, q := range queries {
		if _, err := tx.Exec(ctx, q, userID); err != nil {
			return err
		}
	}

	return tx.Commit(ctx)
}
