package handler

import (
	"errors"
	"fmt"
	"net/http"
	"order_service/internal/model"
	"order_service/internal/service"
	"strconv"

	"github.com/gin-gonic/gin"
)

type CartHandler struct {
	service *service.CartService
}

func NewCartHandler(service *service.CartService) *CartHandler {
	return &CartHandler{service: service}
}

func (h *CartHandler) AddItem(c *gin.Context) {
	var input model.CartItem
	if err := c.ShouldBindJSON(&input); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "incorrect JSON format"})
		return
	}

	value, exists := c.Get("userID")
	if !exists {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "userID not found in context"})
		return
	}
	userID := value.(int64)
	input.UserID = userID

	err := h.service.AddItem(c.Request.Context(), input)
	if err != nil {
		if err.Error() == "product does not exist" || err.Error() == "product is not available" || err.Error() == "invalid product_id" || err.Error() == "quantity must be greater than zero" {
			c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
			return
		}
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}

	c.JSON(http.StatusCreated, gin.H{"message": "Item successfully added to cart"})
}

func (h *CartHandler) GetCart(c *gin.Context) {
	value, exists := c.Get("userID")
	if !exists {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "userID not found in context"})
		return
	}
	userID := value.(int64)

	cart, err := h.service.GetCart(c.Request.Context(), userID)
	if err != nil {
		fmt.Println("Реальная ошибка БД/каталога:", err)
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Could not retrieve cart"})
		return
	}

	if cart == nil {
		cart = []model.CartProductResponse{}
	}

	c.JSON(http.StatusOK, cart)
}

func (h *CartHandler) UpdateItem(c *gin.Context) {
	var input model.CartItem
	if err := c.ShouldBindJSON(&input); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "incorrect JSON format"})
		return
	}

	value, exists := c.Get("userID")
	if !exists {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "userID not found in context"})
		return
	}
	userID := value.(int64)

	if err := h.service.UpdateQuantity(c.Request.Context(), userID, input.ProductID, input.Quantity); err != nil {
		if err.Error() == "invalid product_id" {
			c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
			return
		}
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}

	c.JSON(http.StatusOK, gin.H{"message": "Cart item updated"})
}

func (h *CartHandler) RemoveItem(c *gin.Context) {
	value, exists := c.Get("userID")
	if !exists {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "userID not found in context"})
		return
	}
	userID := value.(int64)

	productID, err := strconv.Atoi(c.Param("product_id"))
	if err != nil || productID <= 0 {
		c.JSON(http.StatusBadRequest, gin.H{"error": "invalid product_id parameter"})
		return
	}

	if err := h.service.RemoveItem(c.Request.Context(), userID, productID); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}

	c.JSON(http.StatusOK, gin.H{"message": "Item removed from cart"})
}

func (h *CartHandler) ClearCart(c *gin.Context) {
	value, exists := c.Get("userID")
	if !exists {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "userID not found in context"})
		return
	}
	userID := value.(int64)

	if err := h.service.ClearCart(c.Request.Context(), userID); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}

	c.JSON(http.StatusOK, gin.H{"message": "Cart cleared"})
}

func (h *CartHandler) ApplyPromo(c *gin.Context) {
	var input model.ApplyPromoRequest
	if err := c.ShouldBindJSON(&input); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{
			"is_valid": false,
			"message":  "Некорректный формат запроса",
		})
		return
	}

	value, exists := c.Get("userID")
	if !exists {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "userID not found in context"})
		return
	}
	userID := value.(int64)

	body, statusCode, err := h.service.ApplyPromo(c.Request.Context(), userID, input.Code)
	if err != nil {
		if errors.Is(err, service.ErrCartEmpty) || errors.Is(err, service.ErrEmptyPromo) || errors.Is(err, service.ErrProductsUnavailable) {
			c.JSON(http.StatusBadRequest, gin.H{
				"is_valid": false,
				"message":  err.Error(),
			})
			return
		}
		c.JSON(http.StatusBadGateway, gin.H{
			"is_valid": false,
			"message":  err.Error(),
		})
		return
	}

	c.Data(statusCode, "application/json", body)
}
