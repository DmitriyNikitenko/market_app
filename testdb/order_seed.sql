INSERT INTO cart_items (user_id, product_id, quantity) VALUES
  (1, 3, 2),
  (1, 2, 1)
ON CONFLICT (user_id, product_id) DO NOTHING;

INSERT INTO favourites (user_id, product_id) VALUES
  (1, 4),
  (1, 1)
ON CONFLICT (user_id, product_id) DO NOTHING;