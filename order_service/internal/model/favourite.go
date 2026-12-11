package model

type FavoriteItem struct {
	ID        int   `json:"id"`
	UserID    int64 `json:"user_id"`
	ProductID int   `json:"product_id"`
}

type CatalogProduct struct {
	ID          int     `json:"id"`
	Name        string  `json:"name"`
	Price       float64 `json:"price"`
	Category    string  `json:"category"`
	IsAvailable bool    `json:"is_available"`
	Image       string  `json:"image"`
}

type FavoriteProductResponse struct {
	ProductID   int     `json:"product_id"`
	Name        string  `json:"name"`
	Price       float64 `json:"price"`
	Category    string  `json:"category"`
	IsAvailable bool    `json:"is_available"`
	Image       string  `json:"image"`
}
