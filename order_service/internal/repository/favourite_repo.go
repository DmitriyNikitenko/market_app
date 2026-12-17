package repository

import (
	"context"
	"fmt"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
)

type FavouriteRepository struct {
	db *pgxpool.Pool
}

func NewFavouriteRepository(db *pgxpool.Pool) *FavouriteRepository {
	return &FavouriteRepository{db: db}
}

func (r *FavouriteRepository) Add(ctx context.Context, userID int64, productID int) error {
	ctx, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()

	query := `
		INSERT INTO favourites (user_id, product_id)
		VALUES ($1, $2)
		ON CONFLICT (user_id, product_id) DO NOTHING
	`

	_, err := r.db.Exec(ctx, query, userID, productID)
	if err != nil {
		return fmt.Errorf("could not add item into favourites: %w", err)
	}

	return nil
}

func (r *FavouriteRepository) GetByUserID(ctx context.Context, userID int64) ([]int, error) {
	ctx, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()

	query := `
		SELECT product_id
		FROM favourites
		WHERE user_id = $1
		ORDER BY created_at ASC;
	`

	rows, err := r.db.Query(ctx, query, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var productIDs []int
	for rows.Next() {
		var productID int
		if err := rows.Scan(&productID); err != nil {
			return nil, err
		}

		productIDs = append(productIDs, productID)
	}

	return productIDs, rows.Err()
}

func (r *FavouriteRepository) Remove(ctx context.Context, userID int64, productID int) error {
	ctx, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()

	query := `
		DELETE FROM favourites
		WHERE user_id = $1 AND product_id = $2;
	`

	_, err := r.db.Exec(ctx, query, userID, productID)
	if err != nil {
		return fmt.Errorf("could not delete item: %w", err)
	}

	return nil
}
