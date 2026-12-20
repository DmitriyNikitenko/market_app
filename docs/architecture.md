# Архитектура, CI/CD и пользовательские пути (`market_app`)

## 1. Общая архитектура

Приложение построено по микросервисной архитектуре с паттерном **Database per Service**: у каждого сервиса с данными своя отдельная база данных PostgreSQL.

Nginx направляет запросы к `/api/` в `api-gateway`, а запросы страниц — во `frontend`. Внутренние бэкенд-сервисы не публикуют порты на хост и общаются только внутри Docker-сети.

### Состав сервисов и связи

| Сервис | Стек | Хранилище | Назначение и взаимодействия                                                                                                                                    |
| :--- | :--- | :--- |:---------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `frontend` | TypeScript, Next.js, React, Zustand, Tailwind CSS | — | Пользовательский интерфейс; обращается к `api-gateway` (`NEXT_PUBLIC_GATEWAY_URL`)                                                                             |
| `api-gateway` | Java 21, Spring Boot, Spring Cloud Gateway, JJWT | — | Единая точка входа API (порт `8080`); проверяет JWT, очищает внешние `X-User-*` и `X-Internal-Secret`, передаёт `X-User-Id`, `X-User-Email`, `X-User-Role`     |
| `auth-service` | Java 21, Spring Boot, Spring Security, Spring Data JPA, JJWT | `auth_db` (`users`) | Регистрация (`BCrypt`), вход, выпуск JWT и внутреннее управление ролями/аккаунтами (порт `8081`)                                                               |
| `user-service` | Java 21, Spring Boot, Spring Data JPA | `user_db` (`user_profiles`) | Профили пользователей, ролевая модель, синхронизация ролей и каскадное удаление аккаунта (порт `8082`)                                                         |
| `catalog-service` | Go, Gin, `pgxpool`, `zap` | `catalog_db` (`products`) + `./public/images` | Меню, CRUD товаров, загрузка и раздача изображений (порт `8080`)                                                                                               |
| `order-service` | Go, Gin, `pgxpool`, `zap` | `order_db` (`cart_items`, `favourites`, `orders`, `order_items`) | Корзина, избранное, промокоды, заказы, удаление данных пользователя (порт `8080`); вызывает `catalog-service` и `promo-service`                                |
| `promo-service` | Python, FastAPI, SQLAlchemy, asyncpg | PostgreSQL (`promocodes`) | Управление промокодами, проверка условий и расчёт скидки (порт `8000`)                                                                                         |

### Взаимодействие сервисов

```mermaid
flowchart LR
    B[Браузер] --> N[Nginx]
    N -->|Страницы| F[frontend]
    N -->|API| G[api-gateway]
    G --> A[auth-service]
    G --> U[user-service]
    G --> C[catalog-service]
    G --> O[order-service]
    G --> P[promo-service]
    U -->|Роль и аккаунт| A
    U -->|Удаление данных| O
    O -->|Товары| C
    O -->|Скидка| P
    A --> DA[(Аккаунты)]
    U --> DU[(Профили)]
    C --> DC[(Каталог)]
    O --> DO[(Корзины и заказы)]
    P --> DP[(Промокоды)]
```

Методы, заголовки и примеры запросов приведены в [описании API](api.md).


---

## 2. Устройство сервисов

### Каталог и заказы

Оба Go-сервиса разделены на слои и используют **чистый SQL через `pgxpool` без ORM** (для полного контроля над `ON CONFLICT`-запросами и явными транзакциями).

| Слой | Папка | Назначение |
| :--- | :--- | :--- |
| Точка входа | `cmd/app/main.go` | Инициализация конфига, логгера, пула БД, маршрутов и HTTP-сервера |
| Транспорт | `internal/handler` | Разбор HTTP-запросов, валидация параметров и формирование JSON-ответов |
| Бизнес-логика | `internal/service` | Проверки правил, межсервисные HTTP-вызовы, обработка ошибок |
| Доступ к данным | `internal/repository` | SQL-запросы и транзакции в PostgreSQL через `pgxpool` |
| Вспомогательные | `internal/model`, `internal/pkg`, `internal/config`, `internal/middleware` | JSON-модели, логгер `zap` через `context`, конфигурация и middleware |

#### Авторизация и сетевые границы

* Контейнеры не пробрасывают порты на хост и доступны только внутри Docker-сети.
* JWT проверяется один раз на `api-gateway` и не передаётся в Go-сервисы.
* **`catalog_service`:** чтение меню (`/api/menu`, `/api/menu/:id`) и статики (`/static/images/*`) открыто. Операции изменения и загрузки изображений защищены `RequireRoles("OWNER", "ADMIN", "STAFF")` по заголовку `X-User-Role` без учёта регистра (`401` без заголовка, `403` для других ролей).
* **`order_service`:** маршруты `/api/*` проходят через `AuthMiddleware` (читает `X-User-Id` и сохраняет `userID` в контекст Gin). Маршрут `DELETE /internal/users/:user_id` вынесен в отдельную группу `/internal` внутри Docker-сети.

#### Особенности реализации

* **`catalog_service`:** хранит товары в таблице `products` (`catalog_db`), сохраняет загруженные изображения, раздаёт их по `/static/images/*` и поддерживает graceful shutdown по `SIGINT` / `SIGTERM` (`5s`).
* **`order_service`:** обращается по HTTP к `CATALOG_SERVICE_URL` (`http://catalog-service:8080`) и `PROMO_SERVICE_URL` (`http://promo-service:8000`) с таймаутом `5s`.
    * **Корзина:** проверяет существование и `is_available` товара в каталоге; повторное добавление увеличивает `quantity` (`INSERT ... ON CONFLICT (user_id, product_id) DO UPDATE`). При `GET /api/cart` удалённые из каталога товары убираются из `cart_items`. При `PUT /api/cart` значение `quantity <= 0` удаляет позицию.
    * **Избранное:** добавление идемпотентно (`ON CONFLICT (user_id, product_id) DO NOTHING`); при чтении список обогащается данными из каталога.
    * **Промокоды (`POST /api/cart/promo`):** проверяет корзину и доступность товаров, округляет сумму до 2 знаков (`cart_total`) и проксирует запрос в `promo_service` (`502 Bad Gateway` при ошибке связи).
    * **Транзакция `Checkout` (`POST /api/checkout`):** до транзакции сверяет корзину с актуальным меню (удалённые позиции убирает, недоступные блокирует с `400`). В одной ACID-транзакции создаёт запись в `orders`, копирует позиции из `cart_items` в `order_items` (`INSERT ... SELECT`) и очищает корзину.
    * **Транзакция `DeleteUserData` (`DELETE /internal/users/:user_id`):** в одной ACID-транзакции удаляет записи пользователя из `cart_items`, `favourites`, `order_items` и `orders`.

### Клиент и маршрутизация

* **`frontend`** отображает страницы Next.js. Zustand хранит сессию, корзину и скидку. При изменении корзины клиент повторно проверяет применённый код. После оформления заказа он очищает локальную корзину и открывает каталог.
* **`api-gateway`** направляет запросы `/api/**` в сервисы (`/internal/**` наружу не маршрутизируются). Фильтр `JwtAuthenticationFilter` принудительно удаляет с входящего запроса `Authorization`, `X-User-*` и `X-Internal-Secret`; публичные маршруты (`OPTIONS`, `POST /api/auth/login`, `POST /api/auth/register`, `GET /api/menu/**`) пропускает без токена, а для остальных проверяет JWT (`401` при ошибке) и передаёт `X-User-Id`, `X-User-Email` и `X-User-Role`.

### Аккаунты и профили

* **`auth-service`** хранит учётные данные в `auth_db` (`users`), хеширует пароли через `BCrypt` и выдаёт JWT (`sub`, `userId`, `role`). При регистрации email из `OWNERS_EMAIL` получает роль `OWNER`, остальные — `USER`. Внутренние маршруты `PATCH /internal/users/:id/role` и `DELETE /internal/users/:id` проверяют `X-Internal-Secret` и запрещают изменять или удалять `OWNER`.
* **`user-service`** хранит профили в `user_db` (`user_profiles`, автосоздание при первом обращении к `/api/users/me`) и реализует иерархию ролей (`OWNER > ADMIN > STAFF > USER`). При смене роли обновляет `auth-service`, при удалении аккаунта каскадно вызывает `order-service`, затем `auth-service`, после чего удаляет профиль в `user_db` (при сбое внешнего вызова возвращает `502`).

### Промокоды

* **`promo-service`** проверяет активность кода, срок действия и минимальную сумму заказа. Сервис ограничивает скидку стоимостью корзины, учитывает верхний предел процентной скидки и округляет результат до копеек по правилу `ROUND_HALF_UP`.
* Для управления промокодами сервис проверяет роль из `X-User-Role`. Доступ имеют `OWNER` и `ADMIN`. При запуске контейнера Alembic применяет миграции, затем Uvicorn запускает FastAPI.


---

## 3. CI и развёртывание (DevOps)

Этапы CI ниже относятся к версии проекта с файлом `.github/workflows/ci.yml`. Развёртывание на сервере выполняется вручную через `docker compose` / `deploy.sh`.

### Этапы пайплайна и выкладки

| Этап                      | Где выполняется | Триггер / условие | Что происходит                                                                                                                                                             |
|:--------------------------| :--- | :--- |:---------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 1. Запуск CI              | GitHub Actions | `push` или `Pull Request` в `main` | Стартуют проверки из `.github/workflows/ci.yml`                                                                                                                            |
| 2. Проверка Go-сервисов   | GitHub Actions (`catalog-service`, `order-service`) | Параллельно с шагом 3 | Установка Go из `go.mod`, кеш `go.sum`, `go vet ./...`, `go test -v ./...`, `go build -o /tmp/... ./cmd/app`                                                               |
| 3. Проверка Java-сервисов | GitHub Actions (`java-services`) | Параллельно с шагами 2 и 3 | Установка JDK 21, кеш Maven, прогон юнит-тестов `mvn -B test` для `auth_service` и `user_service` (`fail-fast: false`)                                                     |
| 4. Валидация Compose      | GitHub Actions (`compose-check`) | Параллельно с шагом 2 | Проверка синтаксиса `docker-compose.yml` через `docker compose config --quiet`                                                                                             |
| 5. Сборка образов         | GitHub Actions (`docker-build`) | После успеха `compose-check` | Параллельная сборка 7 Docker-образов (`auth-service`, `user-service`, `catalog-service`, `order-service`, `api-gateway`, `promo-service`, `frontend`) с `fail-fast: false` |
| 6. Выкладка на сервер     | Сервер (вручную) | После merge в `main` | `git pull`, чтение `.env`, сборка и запуск контейнеров через `deploy.sh` / `docker compose up -d`                                                                          |
| 7. Работающее приложение  | Сервер (Docker) | Постоянно | 7 контейнеров приложений, а также PostgreSQL, Nginx и Certbot; данные PostgreSQL сохраняются в Docker volumes между перезапусками                                          |

* При `fail-fast: false` падение сборки одного образа не останавливает остальные — в отчёте сразу видно статус каждого сервиса.
* Локальный и серверный `.env` исключены из Git и не перезаписываются при обновлении.

---

## 4. Основные пользовательские пути

| № | Сценарий | Роль | Шаги |
| :--- | :--- | :--- | :--- |
| 1 | Просмотр меню | Гость / клиент | Открытие `frontend` → `GET /api/menu` через `api-gateway` → `catalog-service` возвращает товары из `catalog_db`; отдельный товар можно запросить через `GET /api/menu/:id` |
| 2 | Избранное | Клиент | Вход через `auth-service` (получение JWT, `api-gateway` передаёт `X-User-Id`) → `POST /api/favourites` (проверка товара в каталоге и идемпотентная запись в `favourites`) → `GET /api/favourites` возвращает список, с данными каталога |
| 3 | Корзина и промокод | Клиент | `POST /api/cart` (проверка `is_available: true` и upsert в `cart_items`) → изменение количества `PUT /api/cart` (при `quantity <= 0` удаляется) или очистка `DELETE /api/cart` → `POST /api/cart/promo` пересчитывает сумму по ценам каталога и вызывает `promo_service` |
| 4 | Оформление заказа | Клиент | `POST /api/checkout` без тела → сверка корзины с актуальным меню (удалённые товары убираются, недоступные возвращают `400`) → ACID-транзакция создаёт запись в `orders`, копирует позиции в `order_items`, очищает корзину → ответ `201 Created` с `order_id` |
| 5 | Управление меню | `OWNER`, `ADMIN`, `STAFF` | Ввод URL изображения в поле `image` → создание/редактирование/удаление товара (`POST /api/menu`, `PUT /api/menu/:id`, `DELETE /api/menu/:id`); `RequireRoles` отклоняет запросы без `X-User-Role` (`401`) или с другой ролью (`403`) |
| 6 | Удаление данных пользователя | Внутренний вызов | `DELETE /internal/users/:user_id` в `order-service` → одна ACID-транзакция удаляет записи из `cart_items`, `favourites`, `order_items` и `orders`, возвращает `200 OK` (идемпотентно) |
| 7 | Управление промокодами | `OWNER`, `ADMIN` | Открыть раздел промокодов в `/admin` → загрузить список через `GET /api/promocodes` → создать, изменить или удалить запись |
| 8 | Регистрация | Гость | `POST /api/auth/register` → получить JWT → передать имя через `PUT /api/users/me` → открыть каталог |
| 9 | Вход в панель управления | `STAFF`, `ADMIN`, `OWNER` | Получить профиль через `GET /api/users/me` → открыть `/admin`. Сотрудник управляет каталогом, администратор также управляет сотрудниками, покупателями и промокодами, владелец дополнительно управляет администраторами |
| 10 | Смена роли пользователя | `OWNER`, `ADMIN` | `PATCH /api/users/:id/role` → `user-service` проверяет иерархию ролей → обновляет роль в `auth-service` (`PATCH /internal/users/:id/role` с `X-Internal-Secret`) → сохраняет роль в `user_db` |
| 11 | Удаление аккаунта | Клиент / `ADMIN` / `OWNER` | `DELETE /api/users/me` или `DELETE /api/users/:id` (кроме `OWNER`) → `user-service` вызывает `DELETE /internal/users/:id` в `order-service` и `auth-service`, затем удаляет профиль в `user_db` (`204`) |