package main

import (
	"context"
	"log"
	"order_service/internal/handler"
	"order_service/internal/middleware"
	"order_service/internal/pkg"
	"order_service/internal/repository"
	"order_service/internal/service"
	"os"

	"github.com/gin-gonic/gin"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/joho/godotenv"
	"go.uber.org/zap"
)

func main() {

	_ = godotenv.Load()

	cfg := pkg.NewConfigMust()
	logger, err := pkg.NewLogger(cfg)
	if err != nil {
		log.Fatalf("Failed to init logger: %v", err)
	}
	defer logger.Close()
	zap.ReplaceGlobals(logger.Logger)

	ctx := pkg.ToContext(context.Background(), logger)

	//подключение к бд заказов
	dbURL := os.Getenv("DATABASE_URL")
	if dbURL == "" {
		logger.Fatal("DATABASE_URL IS NOT SET")
	}

	pool, err := pgxpool.New(ctx, dbURL)
	if err != nil {
		logger.Fatal("Failed to connect to DB", zap.Error(err))
	}
	defer pool.Close()

	//внедрение dependency injection
	cartRepo := repository.NewCartRepository(pool)
	orderRepo := repository.NewOrderRepository(pool)

	//подключене к каталогу
	catalogURL := os.Getenv("CATALOG_SERVICE_URL")
	if catalogURL == "" {
		catalogURL = "http://catalog-service:8080"
	}

	//подключение к сервису промокодов
	promoURL := os.Getenv("PROMO_SERVICE_URL")
	if promoURL == "" {
		promoURL = "http://promo_service:8000"
	}

	//подключение к заказу
	orderURL := "" //заглушка

	cartService := service.NewCartService(cartRepo, catalogURL, promoURL)
	cartHandler := handler.NewCartHandler(cartService)

	orderService := service.NewOrderService(orderRepo, orderURL)
	orderHandler := handler.NewOrderHandler(orderService)

	favouriteRepo := repository.NewFavouriteRepository(pool)
	favouriteService := service.NewFavouriteService(favouriteRepo, catalogURL)
	favouriteHandler := handler.NewFavouriteHandler(favouriteService)

	//настройка роутера Gin
	r := gin.Default()

	r.Use(func(c *gin.Context) {
		ctx := pkg.ToContext(c.Request.Context(), logger)
		c.Request = c.Request.WithContext(ctx)
		c.Next()
	})

	//группируем роуты
	api := r.Group("/api")

	api.Use(middleware.AuthMiddleware()) // берем X-User-Id от api-gateway
	{
		api.POST("/cart", cartHandler.AddItem)
		api.GET("/cart", cartHandler.GetCart)
		api.PUT("/cart", cartHandler.UpdateItem)
		api.DELETE("/cart/:product_id", cartHandler.RemoveItem)
		api.DELETE("/cart", cartHandler.ClearCart)
		api.POST("/cart/promo", cartHandler.ApplyPromo)

		api.POST("/checkout", orderHandler.Checkout)

		api.POST("/favourites", favouriteHandler.ChooseAsFavourite)
		api.GET("/favourites", favouriteHandler.GetFavourites)
		api.DELETE("/favourites/:product_id", favouriteHandler.RemoveFavourite)
	}

	//запускаем сервер
	port := os.Getenv("PORT")
	if port == "" {
		port = "8080"
	}

	logger.Info("Starting Order Service", zap.String("port", port))
	if err := r.Run(":" + port); err != nil {
		logger.Fatal("Server failed to start", zap.Error(err))
	}

}
