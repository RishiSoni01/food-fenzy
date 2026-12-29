ALTER TABLE restaurants DROP CONSTRAINT restaurants_status_check;
ALTER TABLE restaurants ADD CONSTRAINT restaurants_status_check CHECK(status IN ('DRAFT','PENDING','APPROVED','REJECTED','SUSPENDED'));
ALTER TABLE restaurants ALTER COLUMN status SET DEFAULT 'DRAFT';
ALTER TABLE restaurants ADD COLUMN is_demo BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE restaurants ADD COLUMN fssai_number VARCHAR(14);
ALTER TABLE restaurants ADD COLUMN current_document_id UUID;
UPDATE restaurants SET is_demo=true WHERE owner_id IS NULL;
UPDATE restaurants SET status='PENDING',review_note='Please upload your FSSAI document and submit it for platform review. Existing orders are preserved.' WHERE owner_id IS NOT NULL AND status='APPROVED';
CREATE TABLE restaurant_documents (
 id UUID PRIMARY KEY, restaurant_id BIGINT NOT NULL REFERENCES restaurants,
 uploaded_by BIGINT NOT NULL REFERENCES users, fssai_number VARCHAR(14) NOT NULL,
 original_name VARCHAR(160) NOT NULL, storage_name VARCHAR(80) UNIQUE NOT NULL,
 media_type VARCHAR(40) NOT NULL, byte_size BIGINT NOT NULL CHECK(byte_size BETWEEN 1 AND 10485760),
 sha256 VARCHAR(64) NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE restaurants ADD CONSTRAINT restaurant_current_document FOREIGN KEY(current_document_id) REFERENCES restaurant_documents;
CREATE INDEX restaurant_document_versions ON restaurant_documents(restaurant_id,created_at);
CREATE TABLE restaurant_reviews (
 id BIGSERIAL PRIMARY KEY, restaurant_id BIGINT NOT NULL REFERENCES restaurants,
 document_id UUID REFERENCES restaurant_documents, actor_id BIGINT REFERENCES users,
 action VARCHAR(40) NOT NULL, note VARCHAR(500) NOT NULL DEFAULT '',created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE document_views(document_id UUID REFERENCES restaurant_documents,actor_id BIGINT REFERENCES users,viewed_at TIMESTAMPTZ NOT NULL DEFAULT now(),PRIMARY KEY(document_id,actor_id));
INSERT INTO restaurant_reviews(restaurant_id,action,note) SELECT id,'DOCUMENT_MIGRATION',CASE WHEN is_demo THEN 'Demo kitchen: no FSSAI document, read-only sample catalog.' ELSE 'Existing restaurant preserved. FSSAI document required before approval.' END FROM restaurants;
ALTER TABLE email_tokens ADD COLUMN signup_role VARCHAR(20) NOT NULL DEFAULT 'CUSTOMER' CHECK(signup_role IN ('CUSTOMER','RESTAURANT_OWNER'));
