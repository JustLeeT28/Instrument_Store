CREATE INDEX idx_product_images_cover ON product_images (product_id, is_primary DESC, id);
CREATE INDEX idx_products_recent ON products (created_at DESC, id);
