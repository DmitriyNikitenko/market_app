# API Documentation

## Авторизация и заголовки

Клиент обращается к API Gateway по адресу из `NEXT_PUBLIC_GATEWAY_URL` (по умолчанию `http://localhost:8080`). Внутренние вызовы показаны на [схеме взаимодействия](architecture.md). В путях `:id` обозначает идентификатор ресурса.

При ошибке клиент ищет сообщение в полях `details`, `detail`, `message`, `error` в указанном порядке. При HTTP 401 клиент сбрасывает сессию.

| Заголовок | Где используется | Описание                                                                                                                                    |
| :--- | :--- |:--------------------------------------------------------------------------------------------------------------------------------------------|
| `Authorization` | Фронтенд → Gateway | `Bearer <JWT>` для защищённых запросов                                                                                                      |
| `X-User-Role` | Управление промокодами | Gateway передаёт роль в `promo_service`. Допустимы `OWNER` и `ADMIN`                                                                        |
| `X-User-Id` | `order_service` (`/api/*`) | Идентификатор пользователя от `api-gateway` (читается в `AuthMiddleware` и сохраняется в контекст как `userID`)                             |
| `X-User-Role` | `catalog_service` (защищённые маршруты) | Роль пользователя от `api-gateway`. Допустимые значения: `OWNER`, `ADMIN`, `STAFF` (`RequireRoles`, без учёта регистра и пробелов по краям) |
| `X-User-Email` | `api-gateway` → `user-service` | Email пользователя из JWT. Внешние заголовки `X-User-*` и `X-Internal-Secret` с клиента шлюз удаляет                                        |
| `X-Internal-Secret` | `user-service` → `auth-service`| Общий секрет `INTERNAL_SECRET` для внутренних маршрутов `/internal/**`                                                                      |
| `Content-Type` | Запросы с телом | `application/json` или `multipart/form-data` (для `POST /api/menu/image`)                                                                   |

## Коды ответов

| Код | Значение |
| :--- | :--- |
| `200 OK` | Успешное чтение, обновление, удаление или загрузка изображения |
| `201 Created` | Ресурс создан (`POST /api/auth/register`, `POST /api/users`, `POST /api/menu`, `POST /api/cart`, `POST /api/favourites`, `POST /api/checkout`, `POST /api/promocodes`) |
| `204 No Content` | Промокод, пользователь или аккаунт удалён либо роль обновлена без тела (`DELETE /api/users/me`, `DELETE /api/users/:id`, `/internal/users/:id*`, `DELETE /api/promocodes/:id`) |
| `400 Bad Request` | Некорректный JSON или ID, ошибка валидации, неверные учётные данные, дубликат email/ID, пользователь/профиль не найден, несуществующий/недоступный товар, пустая корзина или пустой промокод |
| `401 Unauthorized` | Gateway отклонил токен или отсутствует обязательный заголовок `X-User-Role` (в `catalog_service`) |
| `403 Forbidden` | Недостаточно прав (товары, промокоды, пользователи, защита `OWNER`) или неверный `X-Internal-Secret` |
| `404 Not Found` | Товар или промокод не найден |
| `409 Conflict` | Код уже существует |
| `422 Unprocessable Entity` | Ошибка проверки данных промокода |
| `500 Internal Server Error` | Внутренняя ошибка сервиса, БД, файловой системы или отсутствие `userID` в контексте |
| `502 Bad Gateway` | Сбой межсервисного вызова (`user-service` → `auth-service`/`order-service`, `order-service` → `catalog-service`/`promo-service` в `POST /api/cart/promo`) |

---

## Auth service

Сервис выдаёт JWT (`sub`, `userId`, `role`) в поле `token`. Пароль должен быть не короче 6 символов; если `email` совпадает с `OWNERS_EMAIL`, присваивается роль `OWNER`, иначе `USER`. Ошибки возвращаются в формате `{"details": "..."}`.

### Маршруты

| Метод | Путь | Доступ | Назначение |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/register` | Публичный | Зарегистрировать пользователя по `email` и `password` (`201`) |
| `POST` | `/api/auth/login` | Публичный | Проверить `email` и `password` и выдать токен (`200`) |
| `PATCH` | `/internal/users/:id/role` | `X-Internal-Secret` | Обновить роль пользователя (кроме `OWNER`, `204`) |
| `DELETE` | `/internal/users/:id` | `X-Internal-Secret` | Удалить аккаунт пользователя (кроме `OWNER`, `204`) |

---

## User service

После регистрации клиент передаёт имя через `PUT /api/users/me`. После входа он получает профиль и роль через `GET /api/users/me` (при первом обращении профиль создаётся автоматически из `X-User-Id`, `X-User-Email`, `X-User-Role`). Ошибки возвращаются в формате `{"details": "..."}`.

Правила доступа: `ADMIN` управляет только `USER` и `STAFF`; `OWNER` дополнительно управляет `ADMIN`; роль `OWNER` нельзя назначить, изменить или удалить. Смена роли и удаление аккаунта синхронизируются с `auth-service` и `order-service` через `/internal/users/:id*`.

### Маршруты

| Метод | Путь | Доступ | Назначение |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/users/me` | Свой профиль | Получить профиль с полем `role` |
| `PUT` | `/api/users/me` | Свой профиль | Сохранить `firstName` при регистрации или обновить `firstName`, `lastName`, `phone` |
| `DELETE` | `/api/users/me` | Кроме `OWNER` | Удалить свой аккаунт (`204`) |
| `GET` | `/api/users` | `OWNER`, `ADMIN` | Получить все профили или отфильтровать их параметром `roles` |
| `GET` | `/api/users/staff` | `OWNER`, `ADMIN` | Получить список сотрудников |
| `GET` | `/api/users/admins` | `OWNER`, `ADMIN` | Получить список администраторов. В панели раздел виден только владельцу |
| `GET` | `/api/users/admins-and-staff` | `OWNER`, `ADMIN` | Получить списки `ADMIN` и `STAFF` |
| `GET` | `/api/users/:id` | Свой профиль, `OWNER`, `ADMIN` | Получить профиль пользователя по ID |
| `POST` | `/api/users` | `OWNER`, `ADMIN` | Создать профиль в `user_db` по заданному `id` (`201`, без создания аккаунта в `auth_db`) |
| `PUT` | `/api/users/:id` | По роли | Изменить `firstName`, `lastName`, `phone` |
| `PATCH` | `/api/users/:id/role` | По роли | Передать `role` со значением `USER`, `STAFF` или `ADMIN` |
| `DELETE` | `/api/users/:id` | По роли | Удалить выбранного пользователя (`204`) |

---

## Catalog service

Отвечает за меню, CRUD товаров, загрузку и раздачу изображений (`catalog_db`, таблица `products`).

### Формат ошибок

Все ошибки возвращают JSON с двумя полями:

```json
{
  "error": "item not found",
  "details": "Товар с указанным ID не найден"
}
```

### Маршруты

| Метод | Путь | Доступ | Назначение |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/menu` | Публичный | Получить список товаров |
| `GET` | `/api/menu/:id` | Публичный | Получить товар по ID |
| `GET` | `/static/images/*` | Публичный | Вывод изображения |
| `POST` | `/api/menu` | `OWNER`, `ADMIN`, `STAFF` | Создать товар |
| `PUT` | `/api/menu/:id` | `OWNER`, `ADMIN`, `STAFF` | Обновить товар |
| `DELETE` | `/api/menu/:id` | `OWNER`, `ADMIN`, `STAFF` | Удалить товар |
| `POST` | `/api/menu/image` | `OWNER`, `ADMIN`, `STAFF` | Загрузить изображение товара |

---

### `GET /api/menu`

Возвращает список товаров меню.

* **Ответ `200 OK`:**

```json
[
  {
    "id": 1,
    "name": "Капучино",
    "price": 250.0,
    "category": "Кофе",
    "is_available": true,
    "image": "https://i.pinimg.com/1200x/13/50/2b/1350.jpg"
  }
]
```

* **Ошибки:** `500`.

### `GET /api/menu/:id`

Возвращает один товар по идентификатору.

* **Ответ `200 OK`:** JSON-объект товара .
* **Ошибки:** `400`, `404`, `500`.

### `POST /api/menu`

Создаёт новый товар в каталоге.

* **Заголовки:** `X-User-Role: OWNER | ADMIN | STAFF`, `Content-Type: application/json`.
* **Тело запроса:**

```json
{
  "name": "Латте",
  "price": 270.0,
  "category": "Кофе",
  "is_available": true,
  "image": ""
}
```

* **Ответ `201 Created`:** JSON созданного товара с присвоенным id.
* **Ошибки:** `400` (`incorrect JSON format` или ошибка создания/валидации в сервисном слое), `401` (`missing X-User-Role header`), `403` (`insufficient permissions`).

### `PUT /api/menu/:id`

Обновляет существующий товар по ID.

* **Заголовки:** `X-User-Role: OWNER | ADMIN | STAFF`, `Content-Type: application/json`.
* **Тело запроса:** JSON с полями `name`, `price`, `category`, `is_available`, `image`.
* **Ответ `200 OK`:**

```json
{
  "message": "Product was successfully updated!"
}
```

* **Ошибки:** `400` (`id <= 0` или некорректный JSON), `401`, `403`, `404` (`could not find product`), `500` (`could not UPDATE product`).

### `DELETE /api/menu/:id`

Удаляет товар по ID.

* **Заголовки:** `X-User-Role: OWNER | ADMIN | STAFF`.
* **Ответ `200 OK`:**

```json
{
  "message": "Product was successfully deleted"
}
```

* **Ошибки:** `400` (`id <= 0`), `401`, `403`, `404` (`could not find product`), `500` (`could not DELETE product`).

### `POST /api/menu/image`

Загружает файл изображения на диск в `./public/images` и возвращает ссылку для поля `image`.

- **Заголовки:** `X-User-Role: OWNER | ADMIN | STAFF`, `Content-Type: multipart/form-data`.
- **Поле формы:** `image` (файл изображения).
- **Ответ `200 OK`:**

```json
{
  "url": "/static/images/1734789012345678900.jpg"
}
```

* **Ошибки:** `400` (`failed to get image`), `401`, `403`, `500` (`internal server error` при ошибке сохранения на диск).

---

## Order service

Отвечает за корзину, избранное, применение промокодов, оформление заказов и удаление данных пользователя (`order_db`: `cart_items`, `favourites`, `orders`, `order_items`).

Межсервисные HTTP-вызовы (таймаут клиента 5s):
* `CATALOG_SERVICE_URL` (по умолчанию `http://catalog-service:8080`): `GET /api/menu` и `GET /api/menu/:id`.
* `PROMO_SERVICE_URL` (по умолчанию `http://promo-service:8000`): `POST /api/v1/promocodes/apply`.

### Форматы ошибок

* Стандартный ответ (`/api/cart*`, `/api/favourites*`, `/internal/users/:user_id`):
  ```json
  {
    "error": "<описание ошибки>"
  }
  ```
* `POST /api/cart/promo`:
  ```json
  {
    "is_valid": false,
    "message": "корзина пуста"
  }
  ```
* `POST /api/checkout`:
  ```json
  {
    "error": "корзина пуста",
    "details": "корзина пуста"
  }
  ```

### Маршруты

| Метод | Путь | Доступ | Назначение |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/cart` | `X-User-Id` | Добавить товар в корзину (upsert) |
| `GET` | `/api/cart` | `X-User-Id` | Получить корзину пользователя |
| `PUT` | `/api/cart` | `X-User-Id` | Изменить количество товара (при `quantity <= 0` удаляет позицию) |
| `DELETE` | `/api/cart/:product_id` | `X-User-Id` | Удалить позицию из корзины |
| `DELETE` | `/api/cart` | `X-User-Id` | Полностью очистить корзину |
| `POST` | `/api/cart/promo` | `X-User-Id` | Проверить корзину и применить промокод через `promo_service` |
| `POST` | `/api/checkout` | `X-User-Id` | Оформить заказ (ACID-транзакция `Checkout`) |
| `POST` | `/api/favourites` | `X-User-Id` | Добавить товар в избранное (идемпотентно) |
| `GET` | `/api/favourites` | `X-User-Id` | Получить избранное пользователя |
| `DELETE` | `/api/favourites/:product_id` | `X-User-Id` | Удалить товар из избранного |
| `DELETE` | `/internal/users/:user_id` | Внутренняя сеть | Удалить все данные пользователя |

---

### `POST /api/cart`

Добавляет товар в корзину. Повторное добавление увеличивает количество (`INSERT ... ON CONFLICT (user_id, product_id) DO UPDATE`). Поле `user_id` берётся из контекста `userID`.

* **Заголовки:** `X-User-Id: <user_id>`, `Content-Type: application/json`.
* **Тело запроса:**
  ```json
  {
    "product_id": 1,
    "quantity": 2
  }
  ```
* **Бизнес-правила:** проверяет `product_id > 0`, `quantity > 0`, существование товара и `is_available == true` через `GET {CATALOG_SERVICE_URL}/api/menu/:product_id`.
* **Ответ `201 Created`:**
  ```json
  {
    "message": "Item successfully added to cart"
  }
  ```
* **Ошибки:** `400` (`incorrect JSON format`, `invalid product_id`, `quantity must be greater than zero`, `product does not exist`, `product is not available`), `500` (ошибка БД или недоступность `catalog_service`).

### `GET /api/cart`

Возвращает позиции корзины, c данными из `GET {CATALOG_SERVICE_URL}/api/menu`. Позиции, удалённые из каталога, автоматически удаляются из `cart_items` и не попадают в ответ. При пустой корзине возвращает `[]` без запроса в каталог.

* **Заголовки:** `X-User-Id: <user_id>`.
* **Ответ `200 OK`:**
  ```json
  [
    {
      "product_id": 1,
      "name": "Капучино",
      "price": 250.0,
      "category": "Кофе",
      "is_available": true,
      "image": "https://i.pinimg.com/1200x/13/50/2b.jpg",
      "quantity": 2
    }
  ]
  ```
* **Ошибки:** `500`.

### `PUT /api/cart`

Обновляет количество товара в корзине. Если `quantity <= 0`, позиция удаляется из корзины.

* **Заголовки:** `X-User-Id: <user_id>`, `Content-Type: application/json`.
* **Тело запроса:**
  ```json
  {
    "product_id": 1,
    "quantity": 3
  }
  ```
* **Ответ `200 OK`:**
  ```json
  {
    "message": "Cart item updated"
  }
  ```
* **Ошибки:** `400` (`incorrect JSON format`, `invalid product_id`), `500`.

### `DELETE /api/cart/:product_id`

Удаляет позицию с указанным `product_id` (`> 0`) из корзины пользователя.

* **Заголовки:** `X-User-Id: <user_id>`.
* **Ответ `200 OK`:**
  ```json
  {
    "message": "Item removed from cart"
  }
  ```
* **Ошибки:** `400` (`invalid product_id parameter`), `500`.

### `DELETE /api/cart`

Полностью очищает корзину пользователя.

* **Заголовки:** `X-User-Id: <user_id>`.
* **Ответ `200 OK`:**
  ```json
  {
    "message": "Cart cleared"
  }
  ```
* **Ошибки:** `500`.

### `POST /api/cart/promo`

Проверяет промокод и корзину, вычисляет сумму с округлением до 2 знаков (`cart_total`) и проксирует запрос `POST {PROMO_SERVICE_URL}/api/v1/promocodes/apply` с телом `{"code": "VLAD", "cart_total": 480}`.

* **Заголовки:** `X-User-Id: <user_id>`, `Content-Type: application/json`.
* **Тело запроса:**
  ```json
  {
    "code": "VLAD"
  }
  ```
* **Ответ:** статус-код и JSON-тело (`application/json`), возвращённые `promo_service`. См. [поля ответа и пример расчёта](#promo-service).
* **Ошибки:**
    * `400 Bad Request` — некорректный JSON, пустой промокод (`промокод не указан`), пустая корзина (`корзина пуста`) или недоступный товар (`некоторые товары из корзины сейчас недоступны для заказа`).
    * `500 Internal Server Error` — отсутствует `userID` в контексте.
    * `502 Bad Gateway` — ошибка связи с `catalog_service` / `promo_service` или чтения ответа.

### `POST /api/checkout`

Оформляет заказ в одной ACID-транзакции: создаёт запись в `orders`, копирует позиции из `cart_items` в `order_items` (`INSERT ... SELECT`) и очищает корзину.

* **Заголовки:** `X-User-Id: <user_id>`.
* **Бизнес-правила:** до запуска транзакции сверяет корзину с `GET {CATALOG_SERVICE_URL}/api/menu`. Удалённые из меню товары убираются из корзины с возвратом `400`; если есть товары с `is_available: false`, также возвращается `400`.
* **Ответ `201 Created`:**
  ```json
  {
    "message": "order created",
    "order_id": 42
  }
  ```
* **Ошибки:**
    * `400 Bad Request` — пустая корзина, удалённые товары или недоступные товары.
    * `500 Internal Server Error` — сбой каталога, БД или отсутствие `userID` в контексте.

### `POST /api/favourites`

Добавляет товар в избранное. Проверяет `product_id > 0` и существование товара в `catalog_service`.

* **Заголовки:** `X-User-Id: <user_id>`, `Content-Type: application/json`.
* **Тело запроса:**
  ```json
  {
    "product_id": 1
  }
  ```
* **Ответ `201 Created`:**
  ```json
  {
    "message": "Product added to favourites"
  }
  ```
* **Ошибки:** `400` (`incorrect JSON format`, `invalid product_id`, `product does not exist`), `500`.

### `GET /api/favourites`

Возвращает список избранных товаров, обогащённый из `GET {CATALOG_SERVICE_URL}/api/menu`. При пустом списке возвращает `[]`.

* **Заголовки:** `X-User-Id: <user_id>`.
* **Ответ `200 OK`:**
  ```json
  [
    {
      "product_id": 1,
      "name": "Капучино",
      "price": 250.0,
      "category": "Кофе",
      "is_available": true,
      "image": "https://i.pinimg.com/1200x/13/50/2b.jpg"
    }
  ]
  ```
* **Ошибки:** `500` (`Could not retrieve favourites`).

### `DELETE /api/favourites/:product_id`

Удаляет товар с указанным `product_id` (`> 0`) из избранного.

* **Заголовки:** `X-User-Id: <user_id>`.
* **Ответ `200 OK`:**
  ```json
  {
    "message": "Product removed from favourites"
  }
  ```
* **Ошибки:** `400` (`invalid product_id parameter`), `500`.

### `DELETE /internal/users/:user_id`

Внутренний маршрут каскадного удаления данных пользователя. В одной ACID-транзакции удаляет записи из `cart_items`, `favourites`, `order_items` и `orders`. Операция идемпотентна.

* **Ответ `200 OK`:**
  ```json
  {
    "message": "user data deleted"
  }
  ```
* **Ошибки:** `400` (`invalid user_id parameter`), `500`.

---

## Promo service

Сервис рассчитывает скидку для корзины и управляет записями в таблице `promocodes`.

### Маршруты

| Метод | Путь | Доступ | Назначение |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/promocodes/apply` | Внутренний | Проверить код и рассчитать скидку |
| `GET` | `/api/promocodes` | `OWNER`, `ADMIN` | Получить список по убыванию ID |
| `GET` | `/api/promocodes/:id` | `OWNER`, `ADMIN` | Получить промокод |
| `POST` | `/api/promocodes` | `OWNER`, `ADMIN` | Создать промокод (`201`) |
| `PATCH` | `/api/promocodes/:id` | `OWNER`, `ADMIN` | Изменить промокод |
| `DELETE` | `/api/promocodes/:id` | `OWNER`, `ADMIN` | Удалить промокод (`204`, без тела) |
| `GET` | `/health` | Внутренний | Проверить приложение без обращения к БД |

---

### `POST /api/v1/promocodes/apply`

Сервис заказов сам рассчитывает стоимость товаров до скидки. Он отправляет внутренний запрос `POST /api/v1/promocodes/apply`.

```json
{"code": "VLAD", "cart_total": 480}
```

Поле `code` содержит от 1 до 50 символов. Поле `cart_total` содержит положительную сумму в рублях. Оба поля обязательны.

**Ответ `200 OK` для скидки 50 %**

```json
{
  "is_valid": true,
  "code": "VLAD",
  "discount_type": "percent",
  "discount_amount": 240,
  "fixed_discount_value": null,
  "percent_discount_value": 50,
  "final_total": 240,
  "message": "Промокод успешно применен"
}
```

Поля `fixed_discount_value` и `percent_discount_value` содержат заданный номинал соответствующего типа скидки. Поле `discount_amount` содержит фактическую скидку в рублях, а `final_total` — сумму после скидки.

* `200` с `is_valid: false` — код не найден, отключён, просрочен или сумма заказа слишком мала. Скидка равна нулю, итоговая сумма не меняется. Причина указана в `message`.
* `400` — при `cart_total <= 0` сервис возвращает `{"is_valid":false,"message":"Корзина пуста"}`.
* `422` — неверный формат данных.

### `POST /api/promocodes`

**Тело запроса**

```json
{
  "code": "VLAD",
  "discount_type": "percent",
  "discount_value": "50.00",
  "min_order_amount": "300.00",
  "max_discount_amount": null,
  "is_active": true,
  "valid_until": null
}
```

| Поле | Правило |
| --- | --- |
| `code` | Обязательная уникальная строка длиной 1–50 символов после нормализации |
| `discount_type` | Обязательно. Значение `percent` или `fixed` |
| `discount_value` | Обязательно. Положительное число, для `percent` не более 100 |
| `min_order_amount` | Минимальная стоимость корзины. По умолчанию 0 |
| `max_discount_amount` | Предел процентной скидки в рублях. По умолчанию `null` |
| `is_active` | Признак активности. По умолчанию `true` |
| `valid_until` | Дата и время с часовым поясом, например `2027-12-31T23:59:59+03:00`. По умолчанию `null` — без срока |

Суммы ограничений не могут быть отрицательными. Для сумм и номинала скидки допускается до 10 цифр, из них до двух после запятой. Ответ содержит те же поля и `id`. Значения `Decimal` в административных ответах передаются строками.

### `PATCH /api/promocodes/:id`

Для отключения кода достаточно отправить `PATCH /api/promocodes/42` с телом `{"is_active":false}`. Сервис объединяет изменения с сохранёнными полями и проверяет результат. Неизвестные поля запрещены.

### Ошибки управления

| Статус | Причина |
| --- | --- |
| `403` | Заголовок `X-User-Role` отсутствует или роль не даёт прав управления |
| `404` | Промокод с указанным ID не найден |
| `409` | Такой код уже существует |
| `422` | Нарушены правила полей или указан некорректный ID |

Пример ответа `409 Conflict` от промосервиса.

```json
{"detail": "Промокод с таким кодом уже существует"}
```

### `GET /health`

Внутренний запрос `GET /health` возвращает `200 OK` и `{"status":"ok","service":"promo-service"}`. Обработчик проверяет доступность приложения без запроса к базе данных.
