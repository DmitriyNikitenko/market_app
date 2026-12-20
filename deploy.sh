#!/usr/bin/env bash
set -Eeuo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
trap 'echo "Ошибка на строке $LINENO. Развёртывание остановлено." >&2' ERR

case "${1:-}" in
  -h|--help) echo "bash deploy.sh [--check]   # --check проверяет настройки без запуска"; exit 0 ;;
  ""|--check) ;;
  *) echo "Использование: bash deploy.sh [--check]" >&2; exit 2 ;;
esac
(( $# <= 1 )) || exit 2
[[ -s .env ]] || { echo "Нет непустого файла .env в корне проекта" >&2; exit 1; }

engine=(docker)
if ! docker info >/dev/null 2>&1; then
  engine=(sudo docker)
  "${engine[@]}" info >/dev/null
fi
compose() {
  "${engine[@]}" compose --env-file .env -f docker-compose.yml "$@"
}

echo "Проверка настроек Compose"
compose config --quiet
# Проверяем значения после подстановки Compose, не выполняя .env как скрипт.
compose config --environment | awk -F= '
  length($0) > length($1)+1 { present[$1]=1 }
  END {
    count=split("POSTGRES_USER POSTGRES_PASSWORD POSTGRES_DB AUTH_DB_NAME AUTH_DB_USER AUTH_DB_PASSWORD USER_DB_NAME USER_DB_USER USER_DB_PASSWORD CATALOG_DB_NAME CATALOG_DB_USER CATALOG_DB_PASSWORD ORDER_DB_NAME ORDER_DB_USER ORDER_DB_PASSWORD JWT_SECRET INTERNAL_SECRET NEXT_PUBLIC_GATEWAY_URL", keys, " ")
    for (i=1; i<=count; i++) if (!(keys[i] in present)) {
      print "Не задано значение " keys[i] > "/dev/stderr"
      missing=1
    }
    exit missing
  }'
if [[ ${1:-} == --check ]]; then
  echo "Настройки проверены. Контейнеры не изменены."
  exit 0
fi

command -v curl >/dev/null || { echo "Для проверки HTTPS требуется curl" >&2; exit 1; }
echo "Сборка образов"
compose build
echo "Ожидание готовности PostgreSQL"
compose up -d --wait --wait-timeout 120 postgres user-postgres catalog-postgres order-postgres promo-db

# Только проверенные повторяемые миграции. Не запускать произвольные *.sql или сиды.
apply_schema() {
  echo "Проверка схемы $1"
  compose exec -T "$1" sh -c 'exec psql -X -v ON_ERROR_STOP=1 -1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f -' < "$2"
}
apply_schema catalog-postgres catalog_service/migrations/000001_init_schema.up.sql
apply_schema order-postgres order_service/migrations/000001_init_cart.up.sql
apply_schema order-postgres order_service/migrations/000002_add_favourites.up.sql

echo "Запуск приложений"
compose up -d --no-build --wait --wait-timeout 180
# После пересоздания контейнеров адреса upstream могут измениться.
compose exec -T nginx nginx -t
compose exec -T nginx nginx -s reload
compose ps

host=coffee-market-app.duckdns.org
echo "Проверка главной страницы и каталога через HTTPS"
check_url() {
  local status
  status=$(curl -s --max-time 5 --resolve "$host:443:127.0.0.1" \
    -o /dev/null -w '%{http_code}' "https://$host$1") || return 1
  [[ $status == 200 ]]
}
for attempt in {1..30}; do
  if check_url / && check_url /api/menu; then
    echo "Развёртывание завершено. Главная страница и каталог доступны."
    exit 0
  fi
  sleep 2
done
echo "Проверка HTTPS не прошла. Проверь сертификат и логи nginx, frontend, api-gateway и catalog-service." >&2
exit 1
