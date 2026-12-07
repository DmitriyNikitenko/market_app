package model

type CartItem struct {
	ID        int   `json:"id"`
	UserID    int64 `json:"user_id"`
	ProductID int   `json:"product_id"`
	Quantity  int   `json:"quantity"`
}

type CartProductResponse struct {
	ProductID   int     `json:"product_id"`
	Name        string  `json:"name"`
	Price       float64 `json:"price"`
	Category    string  `json:"category"`
	IsAvailable bool    `json:"is_available"`
	Image       string  `json:"image"`
	Quantity    int     `json:"quantity"`
}

type ApplyPromoRequest struct {
	Code string `json:"code"`
}

type PromoServiceRequest struct {
	Code      string  `json:"code"`
	CartTotal float64 `json:"cart_total"`
}
