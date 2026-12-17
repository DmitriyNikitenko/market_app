-- Тестовые данные для catalog_db (таблица products)
INSERT INTO products (name, price, category, is_available, image)
SELECT * FROM (VALUES
  ('Миндальный круассан', 240.00, 'Выпечка', true, 'https://i.pinimg.com/736x/cd/a1/36/cda13665693b5c58507c5712863d601e.jpg'),
  ('Чизкейк', 320.00, 'Десерты', true, 'https://i.pinimg.com/1200x/7f/3a/ee/7f3aeec31d7cc4925b408829da5d9e60.jpg'),
  ('Капучино', 260.00, 'Кофе', true, 'https://i.pinimg.com/1200x/13/50/2b/13502b84409f0ae3fd909ada7c60f108.jpg'),
  ('Эспрессо', 180.00, 'Кофе', true, 'https://i.pinimg.com/736x/bd/a2/b2/bda2b23ab63aab6fd3198e4d5b530d2e.jpg'),
  ('Латте', 290.00, 'Кофе', true, 'https://i.pinimg.com/736x/bd/69/e5/bd69e581993097ccbf05f544597673ed.jpg')
) AS v(name, price, category, is_available, image)
WHERE NOT EXISTS (SELECT 1 FROM products LIMIT 1);

-- Тестовые данные для order_db (корзина и избранное для user_id = 1)
INSERT INTO cart_items (user_id, product_id, quantity) VALUES
  (1, 3, 2),
  (1, 2, 1);

INSERT INTO favourites (user_id, product_id) VALUES
  (1, 4),
  (1, 1);