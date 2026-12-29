ALTER TABLE orders DROP CONSTRAINT orders_status_check;
ALTER TABLE orders ADD CONSTRAINT orders_status_check CHECK(status IN ('AWAITING_PAYMENT','PLACED','CONFIRMED','PREPARING','OUT_FOR_DELIVERY','DELIVERED','CANCELLED'));
ALTER TABLE orders ADD COLUMN payment_method VARCHAR(10) NOT NULL DEFAULT 'COD' CHECK(payment_method IN ('COD','ONLINE'));
ALTER TABLE orders ADD COLUMN group_id UUID REFERENCES group_orders;
CREATE UNIQUE INDEX pending_personal_checkout ON orders(user_id) WHERE status='AWAITING_PAYMENT' AND group_id IS NULL;
CREATE UNIQUE INDEX pending_group_checkout ON orders(group_id) WHERE status='AWAITING_PAYMENT';
ALTER TABLE group_orders ALTER COLUMN status TYPE VARCHAR(24);
ALTER TABLE group_orders DROP CONSTRAINT group_orders_status_check;
ALTER TABLE group_orders ADD CONSTRAINT group_orders_status_check CHECK(status IN ('OPEN','LOCKED','PAYMENT_PENDING','ORDERED','CANCELLED'));
ALTER TABLE group_orders ADD COLUMN pending_order_id UUID REFERENCES orders;
CREATE TABLE payments (
 order_id UUID PRIMARY KEY REFERENCES orders,
 gateway_order_id TEXT UNIQUE,
 state TEXT NOT NULL DEFAULT 'NEW' CHECK(state IN ('NEW','CREATING','READY','PENDING','FAILED','CAPTURED','EXPIRED','CANCELLED','REVIEW')),
 amount BIGINT NOT NULL CHECK(amount>0), currency TEXT NOT NULL DEFAULT 'INR' CHECK(currency='INR'),
 expires_at TIMESTAMPTZ NOT NULL DEFAULT now()+interval '15 minutes',
 creation_started BOOLEAN NOT NULL DEFAULT false,
 lease_until TIMESTAMPTZ, next_attempt TIMESTAMPTZ NOT NULL DEFAULT now(), failures INT NOT NULL DEFAULT 0,
 last_manual_check TIMESTAMPTZ, last_error TEXT, created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE payment_attempts (
 gateway_payment_id TEXT PRIMARY KEY,
 order_id UUID NOT NULL REFERENCES payments,
 status TEXT NOT NULL, amount BIGINT NOT NULL, currency TEXT NOT NULL,
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX payment_attempt_order ON payment_attempts(order_id);
CREATE TABLE refunds (
 order_id UUID PRIMARY KEY REFERENCES payments,
 gateway_payment_id TEXT NOT NULL UNIQUE,
 gateway_refund_id TEXT UNIQUE,
 idempotency_key UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
 state TEXT NOT NULL DEFAULT 'REQUESTED' CHECK(state IN ('REQUESTED','PROCESSING','COMPLETED','FAILED')),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE payment_webhooks (
 event_id TEXT PRIMARY KEY,
 body_hash TEXT NOT NULL,
 gateway_order_id TEXT,
 gateway_payment_id TEXT,
 received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 processed_at TIMESTAMPTZ
);
CREATE INDEX payment_work_due ON payments(next_attempt);
CREATE INDEX pending_payment_expiry ON payments(expires_at) WHERE state NOT IN ('CAPTURED','EXPIRED','CANCELLED');
