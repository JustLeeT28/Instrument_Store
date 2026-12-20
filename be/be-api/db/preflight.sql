-- Read-only checks for an existing PostgreSQL database before adopting V1.
BEGIN READ ONLY;
SELECT current_database(), current_schema(), current_user,
       to_regclass('flyway_schema_history') AS flyway_history,
       to_regclass('order_status_history') AS existing_history;

SELECT required.name AS missing_table
FROM (VALUES ('users'),('addresses'),('brands'),('categories'),('products'),('product_images'),
             ('reviews'),('favorites'),('carts'),('cart_items'),('coupons'),('orders'),
             ('order_items'),('payment_sessions')) AS required(name)
WHERE to_regclass(required.name) IS NULL;

SELECT table_name, column_name, data_type, udt_name, is_nullable
FROM information_schema.columns
WHERE table_schema = current_schema() AND table_name IN ('orders','payment_sessions','products')
ORDER BY table_name, ordinal_position;

SELECT status, payment_method, count(*) FROM orders GROUP BY status, payment_method;
SELECT id, status FROM orders WHERE status IS NULL OR lower(trim(status)) NOT IN
 ('pending','pending_payment','pending-payment','waiting_payment','waiting-payment',
  'preparing','confirmed','shipping','delivered','cancelled','canceled');
SELECT cart_id, product_id, count(*) FROM cart_items GROUP BY cart_id, product_id HAVING count(*) > 1;
SELECT id FROM products WHERE stock_qty < 0;
SELECT id FROM coupons WHERE quantity < 0;
SELECT id FROM cart_items WHERE quantity <= 0;
SELECT id FROM order_items WHERE quantity <= 0;
SELECT completed_order_id, count(*) FROM payment_sessions WHERE completed_order_id IS NOT NULL
GROUP BY completed_order_id HAVING count(*) > 1;
SELECT p.id FROM payment_sessions p LEFT JOIN orders o ON p.completed_order_id = o.id
WHERE p.status NOT IN ('COMPLETED','CANCELLED','PENDING')
   OR (p.status = 'COMPLETED' AND o.id IS NULL)
   OR (p.status <> 'COMPLETED' AND p.completed_order_id IS NOT NULL);
ROLLBACK;
