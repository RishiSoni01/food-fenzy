-- Baseline current profiles without inventing the values reviewed before this migration.
ALTER TABLE restaurants ADD COLUMN profile_version BIGINT NOT NULL DEFAULT 1;
ALTER TABLE restaurant_reviews ADD COLUMN profile_version BIGINT;
ALTER TABLE restaurant_reviews ADD COLUMN profile_snapshot JSONB;
ALTER TABLE document_views ADD COLUMN profile_version BIGINT NOT NULL DEFAULT 0;
INSERT INTO restaurant_reviews(restaurant_id,action,note,profile_version,profile_snapshot)
SELECT id,'PROFILE_BASELINE','Current profile recorded at migration; earlier reviewed values are unknown.',profile_version,
  jsonb_build_object('name',name,'address',address,'city',city,'phone',phone)
FROM restaurants;

ALTER TABLE group_items ADD COLUMN snapshot_name TEXT;
ALTER TABLE group_items ADD COLUMN snapshot_price NUMERIC(12,2);
ALTER TABLE group_items ADD COLUMN snapshot_image_url TEXT;
-- Recover historical name/price from the actual order, never from today's catalog.
UPDATE group_items i SET snapshot_name=o.name,snapshot_price=o.unit_price
FROM group_orders g,order_items o
WHERE g.id=i.group_id AND g.order_id=o.order_id AND o.product_id=i.product_id;
CREATE INDEX order_item_order ON order_items(order_id);
CREATE INDEX order_history_order ON order_history(order_id,id);
CREATE INDEX restaurant_review_history ON restaurant_reviews(restaurant_id,id);
