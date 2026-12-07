package handler

import (
	"net/http"
	"order_service/internal/model"
	"order_service/internal/service"
	"strconv"

	"github.com/gin-gonic/gin"
)

type FavouriteHandler struct {
	service *service.FavouriteService
}

func NewFavouriteHandler(service *service.FavouriteService) *FavouriteHandler {
	return &FavouriteHandler{service: service}
}

func (h *FavouriteHandler) ChooseAsFavourite(c *gin.Context) {
	var input model.FavoriteItem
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

	err := h.service.ChooseAsFavourite(c.Request.Context(), userID, input.ProductID)
	if err != nil {
		if err.Error() == "product does not exist" || err.Error() == "invalid product_id" {
			c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
			return
		}
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}

	c.JSON(http.StatusCreated, gin.H{"message": "Product added to favourites"})
}

func (h *FavouriteHandler) GetFavourites(c *gin.Context) {
	value, exists := c.Get("userID")
	if !exists {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "userID not found in context"})
		return
	}
	userID := value.(int64)

	favourites, err := h.service.GetFavourites(c.Request.Context(), userID)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Could not retrieve favourites"})
		return
	}

	c.JSON(http.StatusOK, favourites)
}

func (h *FavouriteHandler) RemoveFavourite(c *gin.Context) {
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

	if err := h.service.RemoveFavourite(c.Request.Context(), userID, productID); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}

	c.JSON(http.StatusOK, gin.H{"message": "Product removed from favourites"})
}
