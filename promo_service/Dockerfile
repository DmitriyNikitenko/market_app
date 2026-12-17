FROM python:3.12-slim

# Отключаем буферизацию вывода, чтобы print() и логи FastAPI сразу появлялись в терминале
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /app

# Сначала копируем только зависимости и ставим их (этот слой кэшируется при правках кода)
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# Копируем весь остальной код сервиса и миграции
COPY . .

EXPOSE 8000

# Накатываем миграции Alembic и запускаем сервер на 0.0.0.0
CMD ["sh", "-c", "alembic upgrade head && uvicorn app.main:app --host 0.0.0.0 --port 8000"]