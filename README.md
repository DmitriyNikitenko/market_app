# market_app

Веб-приложение для просмотра меню и оформления заказов с авторизацией, корзиной, избранным, промокодами и ролевой панелью управления.
Проект построен по микросервисной архитектуре с паттерном **Database per Service**: каждый сервис с данными использует собственную базу данных PostgreSQL.

## Состав проекта

| Сервис | Стек                                                         | База данных | Назначение                                                                                          |
| :--- |:-------------------------------------------------------------| :--- |:----------------------------------------------------------------------------------------------------|
| `frontend` | TypeScript, Next.js, React, Tailwind CSS, Zustand            | — | Пользовательский интерфейс и ролевая панель управления                                              |
| `api-gateway` | Java 21, Spring Boot, Spring Cloud Gateway, JJWT             | — | Единая точка входа API, проверка JWT, проброс заголовков `X-User-Id`, `X-User-Email`, `X-User-Role` |
| `auth-service` | Java 21, Spring Boot, Spring Security, Spring Data JPA, JJWT | `auth_db` (`users`) | Регистрация, аутентификация, выпуск JWT                                                             |
| `user-service` | Java 21, Spring Boot, Spring Data JPA                        | `user_db` (`user_profiles`) | Профили пользователей, ролевая модель, синхронизация ролей и каскадное удаление аккаунта            |
| `catalog-service` | Go, Gin, `pgxpool`, `zap`                                    | `catalog_db` (`products`) | Меню, CRUD товаров, загрузка товаров                                                                |
| `order-service` | Go, Gin, `pgxpool`, `zap`                                    | `order_db` (`cart_items`, `favourites`, `orders`, `order_items`) | Корзина, избранное, промокоды, заказы и удаление данных пользователя                                |
| `promo-service` | Python, FastAPI, Uvicorn, SQLAlchemy, asyncpg, Alembic       | PostgreSQL (`promocodes`) | Управление промокодами, проверка условий и расчёт скидки                                            |

В сервисах `catalog-service` и `order-service` доступ к PostgreSQL реализован на чистом SQL через пул `pgxpool` без ORM для явного контроля транзакций и `ON CONFLICT`-запросов.

## Бизнес-логика

* **Вход и профиль.** После входа фронтенд получает JWT и запрашивает профиль через `GET /api/users/me`. Zustand хранит профиль, токен и состояние корзины. Пользователь может изменить имя, фамилию и телефон. Удаление своего аккаунта доступно всем ролям, кроме `OWNER`.
* **Панель управления.** Фронтенд выбирает разделы страницы `/admin` по роли из профиля. `STAFF` управляет каталогом. `ADMIN` также управляет сотрудниками, покупателями и промокодами. У `OWNER` дополнительно есть доступ к разделу администраторов.
* **Регистрация, вход и назначение владельца (`auth-service`).** При регистрации проверяется формат email, минимальная длина пароля (6 символов) и уникальность адреса, пароль хешируется `BCrypt`. Если email совпадает с `OWNERS_EMAIL`, пользователю автоматически присваивается роль `OWNER`, иначе `USER`. После регистрации или входа выдаётся JWT с `userId`, `email` и `role`.
* **Ролевое управление пользователями (`user-service`).** Действует иерархия `OWNER > ADMIN > STAFF > USER`: `ADMIN` управляет только `USER` и `STAFF`, `OWNER` дополнительно управляет `ADMIN`. Роль `OWNER` защищена от назначения, изменения и удаления.
* **Синхронизация ролей и каскадное удаление (`user-service`).** Смена роли (`PATCH /api/users/:id/role`) синхронизируется с `auth-service` через `PATCH /internal/users/:id/role`. Удаление аккаунта (`DELETE /api/users/me`, `DELETE /api/users/:id`) каскадно очищает учётную запись в `auth-service` и корзину/избранное/заказы в `order-service`.
* **Корзина на фронтенде.** Покупатель меняет количество товаров в каталоге и корзине. Фронтенд отправляет изменения в `order-service` и повторно проверяет применённый промокод. После успешного оформления заказа фронтенд показывает подтверждение, очищает локальную корзину и открывает каталог.
* **Ролевой доступ в каталоге (RBAC):** чтение меню (`/api/menu`, `/api/menu/:id`) доступно всем. Создавать, изменять, удалять товары и загружать изображения могут только роли `OWNER`, `ADMIN` и `STAFF` (`RequireRoles` проверяет `X-User-Role`: `401` без заголовка, `403` для остальных ролей).
* **Сверка с каталогом и очистка корзины:** при добавлении товара (`POST /api/cart`) `order-service` проверяет в `catalog-service`, что товар существует и `is_available == true`. При чтении корзины (`GET /api/cart`) позиции пополняются актуальными данными меню, а товары, удалённые из каталога, автоматически удаляются из `cart_items`.
* **Upsert и удаление в корзине:** повторное добавление товара увеличивает количество через `INSERT ... ON CONFLICT (user_id, product_id) DO UPDATE`. При обновлении (`PUT /api/cart`) передача `quantity <= 0` удаляет позицию из корзины.
* **Идемпотентное избранное:** добавление товара (`POST /api/favourites`) не возвращает ошибку при повторе благодаря `ON CONFLICT (user_id, product_id) DO NOTHING`. При чтении список обогащается актуальными данными из каталога.
* **Расчёт промокода:** при вызове `POST /api/cart/promo` сервис проверяет, что корзина не пуста и все позиции доступны (`is_available == true`), считает сумму корзины с округлением до 2 знаков (`cart_total`) и отправляет запрос в `promo_service` (`POST /api/v1/promocodes/apply`). При сбое связи с каталогом или `promo_service` возвращается `502 Bad Gateway`.
* **Условия скидки.** `promo-service` получает код и сумму корзины, проверяет активность промокода, срок действия и минимальную сумму заказа. Сервис рассчитывает фиксированную или процентную скидку. Для процентной скидки можно задать верхний предел. Скидка не превышает стоимость корзины. Сервис округляет её до копеек.
* **Отображение скидки.** Фронтенд отправляет только код. При `is_valid: true` он показывает сумму скидки в рублях. Для процентной скидки он также показывает заданный процент. При `is_valid: false` покупатель видит причину отказа.
* **Транзакция `Checkout`:** до старта транзакции `order-service` сверяет корзину с актуальным меню (удалённые товары убираются из корзины с ответом `400`, недоступные блокируют заказ с ответом `400`). Затем в одной ACID-транзакции создаётся запись в `orders`, позиции копируются из `cart_items` в `order_items` (`INSERT ... SELECT`) и корзина очищается.
* **Транзакция `DeleteUserData`:** внутренний маршрут `DELETE /internal/users/:user_id` в одной ACID-транзакции удаляет записи пользователя из `cart_items`, `favourites`, `order_items` и `orders`.

## Авторизация и сетевые границы

* `api-gateway` — единственная внешняя точка входа API: шлюз проверяет JWT, принудительно удаляет присланные клиентом заголовки `X-User-*` и `X-Internal-Secret`, а после валидации токена пробрасывает во внутренние сервисы доверенные `X-User-Id`, `X-User-Email` и `X-User-Role`. Маршруты `/internal/**` наружу не проксируются.
* Межсервисные вызовы от `user-service` к `auth-service` (`PATCH /internal/users/:id/role`, `DELETE /internal/users/:id`) и `order-service` (`DELETE /internal/users/:id`) защищены общим секретом `INTERNAL_SECRET` в заголовке `X-Internal-Secret` и выполняются только внутри Docker-сети.
* Фронтенд передаёт JWT в заголовке `Authorization: Bearer <JWT>`. При ответе `401` фронтенд сбрасывает сессию.
* Через `/api/promocodes` и `/api/promocodes/{id}` роли `OWNER` и `ADMIN` могут просматривать, создавать, изменять и удалять промокоды. `promo-service` проверяет заголовок `X-User-Role`, который формирует Gateway.
* Для расчёта скидки `order-service` обращается к `http://promo-service:8000/api/v1/promocodes/apply` внутри Docker-сети. Compose не публикует порт приложения `promo-service` на хост.
* JWT проверяется один раз на `api-gateway` и не передаётся в `catalog-service` и `order-service`.
* Контейнеры `catalog-service` и `order-service` не публикуют порты на хост и принимают запросы только внутри Docker-сети.
* `order-service` читает идентификатор пользователя из заголовка `X-User-Id` (`AuthMiddleware`) на всех маршрутах `/api/*`.
* Маршрут `DELETE /internal/users/:user_id` вынесен в отдельную группу `/internal` внутри Docker-сети.

## Запуск проекта

### Требования

* Docker и плагин Docker Compose (`docker compose`).
* Файл `.env` в корне репозитория (не хранится в Git).

### 1. Подготовка переменных окружения

Создать файл `.env` в корне проекта и задай переменные, используемые в `docker-compose.yml`:

```env
NEXT_PUBLIC_GATEWAY_URL=...
POSTGRES_USER=...
POSTGRES_PASSWORD=...
POSTGRES_DB=...

AUTH_DB_NAME=...
AUTH_DB_USER=...
AUTH_DB_PASSWORD=...

USER_DB_NAME=...
USER_DB_USER=...
USER_DB_PASSWORD=...

CATALOG_DB_NAME=...
CATALOG_DB_USER=...
CATALOG_DB_PASSWORD=...

ORDER_DB_NAME=...
ORDER_DB_USER=...
ORDER_DB_PASSWORD=...

JWT_SECRET=...
INTERNAL_SECRET=...
OWNERS_EMAIL=...
CORS_ALLOWED_ORIGINS=...
```

Переменная `NEXT_PUBLIC_GATEWAY_URL` задаёт доступный браузеру адрес Gateway без суффикса `/api` и завершающего слеша. Если Nginx обслуживает сайт и API на одном домене, укажи адрес сайта, например `https://shop.example.com`. Next.js подставляет адрес при сборке. После его изменения пересобери фронтенд командой `docker compose up -d --build frontend`.

Переменные `POSTGRES_USER`, `POSTGRES_PASSWORD` и `POSTGRES_DB` задают параметры базы промокодов. При запуске контейнера `promo-service` Alembic применяет миграции, затем Uvicorn запускает приложение.

Сгенерировать значения для `JWT_SECRET` и `INTERNAL_SECRET` можно командой `openssl rand -hex 32`.

### 2. Сборка и запуск

#### Обновление настроенного сервера

Скрипт [deploy.sh](deploy.sh) использует текущие файлы на сервере. Сначала размести нужную версию проекта в `/opt/market_app`. Нужны Bash, curl, Docker Compose с поддержкой `--wait` и действующий сертификат для `coffee-market-app.duckdns.org` в томе Certbot. Перед обновлением сделай резервную копию данных.

```bash
cd /opt/market_app
bash deploy.sh --check
bash deploy.sh
```

Режим `--check` проверяет доступ к Docker, конфигурацию Compose и наличие обязательных переменных. Обычный запуск собирает образы, ждёт готовности баз и применяет начальные схемы каталога и заказов. Для новых миграций этих сервисов обнови список в скрипте. Промосервис запускает Alembic при старте контейнера.

Скрипт запускает стек, перечитывает настройки Nginx и проверяет ответы HTTP 200 для `/` и `/api/menu` через HTTPS. Он не загружает код из Git, не удаляет тома и не добавляет тестовые данные. При ошибке автоматического отката нет. Проверь состояние командой `sudo docker compose ps` и логи командой `sudo docker compose logs --tail=80`.

#### Ручной запуск

Выполнить из корня репозитория:

```bash
docker compose config --quiet
docker compose up -d --build
docker compose ps
```

Просмотр логов и остановка стека (без удаления volumes с данными БД):

```bash
docker compose logs -f
docker compose down
```

### 3. Локальная проверка сервисов

Проверка Java-сервисов
```bash
(cd auth_service && mvn test)
(cd user_service && mvn test)
(cd api_gateway && mvn test)
```

```bash
(cd catalog_service && go vet ./... && go test -v ./... && go build -o /tmp/catalog_service ./cmd/app)
(cd order_service && go vet ./... && go test -v ./... && go build -o /tmp/order_service ./cmd/app)
```

Проверка фронтенда с Node.js 22 и npm из корня проекта:

```bash
(cd frontend && npm ci && npm run lint && npm run build)
```

Юнит-тесты промосервиса проверяют расчёт скидок и права доступа без подключения к PostgreSQL. Для запуска в Bash с Python 3.12 выполни команды из корня проекта.

```bash
(
  cd promo_service &&
  python3 -m venv .venv &&
  .venv/bin/python -m pip install -r requirements-test.txt &&
  .venv/bin/python -m pytest -q
)
```

## CI

В версиях проекта с файлом `.github/workflows/ci.yml` GitHub Actions запускается на `push` и `pull_request` в ветку `main`

## Документация

* [docs/api.md](docs/api.md) — описание HTTP API, заголовков, форматов JSON и кодов ответов микросервисов.
* [docs/architecture.md](docs/architecture.md) — архитектура проекта, слои сервисов, описание и основные пользовательские пути.
