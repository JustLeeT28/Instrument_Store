-- Schema before introducing payment status and order history.
CREATE TABLE users (
    id uuid PRIMARY KEY, email varchar(255) NOT NULL UNIQUE, password_hash varchar(255) NOT NULL,
    full_name varchar(255), phone varchar(255), role varchar(255) NOT NULL, status boolean NOT NULL,
    created_at timestamp with time zone NOT NULL, updated_at timestamp with time zone NOT NULL
);
CREATE TABLE addresses (
    id uuid PRIMARY KEY, user_id uuid NOT NULL REFERENCES users(id),
    line1 varchar(255) NOT NULL, city varchar(255) NOT NULL, ward varchar(255), is_default boolean NOT NULL,
    created_at timestamp with time zone NOT NULL, updated_at timestamp with time zone NOT NULL
);
CREATE TABLE brands (
    id uuid PRIMARY KEY, name varchar(255) NOT NULL UNIQUE, slug varchar(255) NOT NULL UNIQUE,
    created_at timestamp with time zone NOT NULL, updated_at timestamp with time zone NOT NULL
);
CREATE TABLE categories (
    id uuid PRIMARY KEY, name varchar(255) NOT NULL UNIQUE, slug varchar(255) NOT NULL UNIQUE,
    position integer, created_at timestamp with time zone NOT NULL, updated_at timestamp with time zone NOT NULL
);
CREATE TABLE products (
    id uuid PRIMARY KEY, name varchar(255) NOT NULL, slug varchar(255) NOT NULL UNIQUE,
    brand_id uuid REFERENCES brands(id), category_id uuid REFERENCES categories(id),
    description text, base_price numeric(12,2) NOT NULL, rating_avg numeric(2,1) NOT NULL,
    review_count integer NOT NULL, badge varchar(255), stock_qty integer NOT NULL, specs jsonb,
    created_at timestamp with time zone NOT NULL, updated_at timestamp with time zone NOT NULL
);
CREATE TABLE product_images (
    id uuid PRIMARY KEY, product_id uuid NOT NULL REFERENCES products(id),
    image_url text NOT NULL, is_primary boolean NOT NULL
);
CREATE TABLE reviews (
    id uuid PRIMARY KEY, product_id uuid NOT NULL REFERENCES products(id), user_id uuid REFERENCES users(id),
    rating integer NOT NULL, title varchar(255), content text, created_at timestamp with time zone NOT NULL
);
CREATE TABLE favorites (
    id uuid PRIMARY KEY, product_id uuid NOT NULL REFERENCES products(id), user_id uuid NOT NULL REFERENCES users(id),
    UNIQUE (product_id, user_id)
);
CREATE TABLE carts (
    id uuid PRIMARY KEY, user_id uuid NOT NULL UNIQUE REFERENCES users(id),
    created_at timestamp with time zone NOT NULL, updated_at timestamp with time zone NOT NULL
);
CREATE TABLE cart_items (
    id uuid PRIMARY KEY, cart_id uuid NOT NULL REFERENCES carts(id),
    product_id uuid NOT NULL REFERENCES products(id), quantity integer NOT NULL
);
CREATE TABLE coupons (
    id uuid PRIMARY KEY, code varchar(255) NOT NULL UNIQUE, discount_type varchar(255) NOT NULL,
    discount_value numeric(12,2) NOT NULL, quantity integer NOT NULL,
    min_order_value numeric(12,2), max_discount_value numeric(12,2),
    start_date timestamp with time zone, end_date timestamp with time zone, is_active boolean NOT NULL
);
CREATE TABLE orders (
    id uuid PRIMARY KEY, user_id uuid REFERENCES users(id), status varchar(255) NOT NULL,
    subtotal numeric(12,2) NOT NULL, coupon_id uuid, discount_amount numeric(12,2) NOT NULL,
    shipping_fee numeric(12,2) NOT NULL, total numeric(12,2) NOT NULL, payment_method varchar(50),
    shipping_address_id uuid, billing_address_id uuid, shipping_carrier varchar(100), tracking_number varchar(100),
    created_at timestamp with time zone NOT NULL, updated_at timestamp with time zone NOT NULL,
    order_code varchar(20), payos_order_code bigint UNIQUE
);
CREATE TABLE order_items (
    id uuid PRIMARY KEY, order_id uuid NOT NULL REFERENCES orders(id), variant_id uuid,
    product_name varchar(255) NOT NULL, variant_name varchar(255), unit_price numeric(12,2) NOT NULL,
    quantity integer NOT NULL, line_total numeric(12,2) NOT NULL
);
CREATE TABLE payment_sessions (
    id uuid PRIMARY KEY, user_id uuid NOT NULL REFERENCES users(id), payos_order_code bigint NOT NULL UNIQUE,
    checkout_url varchar(255), status varchar(20) NOT NULL, payment_method varchar(50),
    coupon_id uuid, coupon_code varchar(100), subtotal numeric(12,2) NOT NULL,
    discount_amount numeric(12,2) NOT NULL, shipping_fee numeric(12,2) NOT NULL, total numeric(12,2) NOT NULL,
    product_ids_json ${snapshotType} NOT NULL, items_json ${snapshotType} NOT NULL,
    completed_order_id uuid, created_at timestamp with time zone NOT NULL, updated_at timestamp with time zone NOT NULL
);
