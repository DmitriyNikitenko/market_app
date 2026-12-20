# order_service

Сервис отвечает за корзину, избранное, промокоды, заказы и удаление данных пользователя.
Использует отдельную базу данных PostgreSQL (Database per Service).
Доступ к данным работает через чистый SQL и пул `pgxpool` без ORM.

## Стек и конфигурация

| Параметр | Значение |
| :--- | :--- |
| Стек | Go, Gin, `pgxpool`, `zap` |
| БД | `order_db` (`cart_items`, `favourites`, `orders`, `order_items`) |
| Порт | `PORT` (по умолчанию `8080`) |
| Внешние сервисы | `CATALOG_SERVICE_URL` (`http://catalog-service:8080`), `PROMO_SERVICE_URL` (`http://promo-service:8000`), таймаут HTTP-клиента `5s` |

## Бизнес-логика

- **Проверка товаров и автоочистка корзины:** при `POST /api/cart` сервис проверяет существование товара и `is_available` в `catalog_service` (`400 Bad Request`, если товар не найден или недоступен). При `GET /api/cart` позиции обогащаются актуальными данными и ценами из каталога, а удалённые из меню товары автоматически убираются из `cart_items`.
- **Upsert и обновление корзины:** повторное добавление увеличивает `quantity` через `INSERT ... ON CONFLICT (user_id, product_id) DO UPDATE`. При `PUT /api/cart` передача `quantity <= 0` удаляет позицию из корзины.
- **Идемпотентность избранного:** при добавлении проверяется существование товара в каталоге, повторный запрос не возвращает ошибку благодаря `ON CONFLICT (user_id, product_id) DO NOTHING`. При `GET /api/favourites` список пополняется актуальными данными из каталога.
- **Промокоды:** `POST /api/cart/promo` проверяет, что промокод и корзина не пусты, а все товары доступны (`is_available: true`), округляет сумму корзины до 2 знаков (`cart_total`) и отправляет запрос на `POST /api/promocodes/apply` в `promo_service`, проксируя статус и тело ответа (`502 Bad Gateway` при ошибке связи с каталогом или `promo_service`).
- **Транзакция `Checkout`:** до старта транзакции сервис сверяет корзину с актуальным меню. Затем в одной ACID-транзакции создаётся запись в `orders`, позиции копируются из `cart_items` в `order_items` (`INSERT ... SELECT`) и корзина очищается (при пустой корзине транзакция откатывается).
- **Транзакция `DeleteUserData`:** одна ACID-транзакция удаляет записи пользователя из `cart_items`, `favourites`, `order_items` и `orders`. Метод идемпотентен и возвращает `200 OK` при отсутствии записей.

## Доступ и маршруты

Контейнер `order-service` не публикует порты на хост и принимает запросы только внутри Docker-сети.
JWT проверяется на `api-gateway` и не передаётся в этот сервис.

- **Корзина (`/api/cart*`, через `AuthMiddleware` по `X-User-Id`):** `POST /api/cart`, `GET /api/cart`, `PUT /api/cart`, `DELETE /api/cart/:product_id`, `DELETE /api/cart`, `POST /api/cart/promo`.
- **Заказы (`/api/checkout`, через `AuthMiddleware` по `X-User-Id`):** `POST /api/checkout`.
- **Избранное (`/api/favourites*`, через `AuthMiddleware` по `X-User-Id`):** `POST /api/favourites`, `GET /api/favourites`, `DELETE /api/favourites/:product_id`.
- **Внутренний маршрут:** `DELETE /internal/users/:user_id` (вынесен в отдельную группу `/internal` внутри Docker-сети, недоступен снаружи).
- **Исходящие HTTP-вызовы:** `catalog_service` (`GET /api/menu`, `GET /api/menu/:id`) и `promo_service` (`POST /api/promocodes/apply`).

Подробные форматы запросов, ответов и ошибок описаны в [docs/api.md](../docs/api.md).