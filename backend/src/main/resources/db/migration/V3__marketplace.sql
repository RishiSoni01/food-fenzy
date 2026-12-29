-- Keep every existing dish, cart and order attached to the original kitchen.
ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_check CHECK(role IN ('CUSTOMER','RESTAURANT_OWNER','ADMIN'));
CREATE TABLE restaurants (
  id BIGSERIAL PRIMARY KEY,
  owner_id BIGINT UNIQUE REFERENCES users,
  name VARCHAR(120) NOT NULL,
  description VARCHAR(2000) NOT NULL,
  cuisine VARCHAR(100) NOT NULL,
  city VARCHAR(100) NOT NULL,
  address VARCHAR(250) NOT NULL,
  phone VARCHAR(10) NOT NULL CHECK(phone ~ '^[6-9][0-9]{9}$'),
  image_url TEXT NOT NULL,
  status VARCHAR(12) NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','APPROVED','REJECTED','SUSPENDED')),
  review_note VARCHAR(500) NOT NULL DEFAULT '',
  opening_time TIME NOT NULL DEFAULT '10:00',
  closing_time TIME NOT NULL DEFAULT '23:00',
  all_day BOOLEAN NOT NULL DEFAULT false,
  open_days VARCHAR(13) NOT NULL DEFAULT '1,2,3,4,5,6,7',
  accepting_orders BOOLEAN NOT NULL DEFAULT true,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO restaurants(name,description,cuisine,city,address,phone,image_url,status,all_day)
VALUES('Food Fenzy Kitchen','The original Food Fenzy favourites. Comforting curries, fragrant biryani and food to share.','Indian · Biryani · Tandoor','Pune','Food Fenzy demo kitchen, Pune','9876543210','/images/biryani.jpg','APPROVED',true);
ALTER TABLE products ADD COLUMN restaurant_id BIGINT NOT NULL DEFAULT 1 REFERENCES restaurants;
ALTER TABLE orders ADD COLUMN restaurant_id BIGINT NOT NULL DEFAULT 1 REFERENCES restaurants;
ALTER TABLE orders ADD COLUMN restaurant_name VARCHAR(120) NOT NULL DEFAULT 'Food Fenzy Kitchen';
CREATE INDEX product_restaurant ON products(restaurant_id);
CREATE INDEX restaurant_orders ON orders(restaurant_id,created_at);
CREATE INDEX restaurant_status ON restaurants(status);

CREATE TABLE group_orders (
  id UUID PRIMARY KEY,
  host_id BIGINT NOT NULL REFERENCES users,
  restaurant_id BIGINT NOT NULL REFERENCES restaurants,
  name VARCHAR(100) NOT NULL,
  deadline TIMESTAMPTZ NOT NULL,
  status VARCHAR(12) NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','LOCKED','ORDERED','CANCELLED')),
  invite_hash VARCHAR(64) UNIQUE,
  order_id UUID UNIQUE REFERENCES orders,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE group_members (
  group_id UUID NOT NULL REFERENCES group_orders ON DELETE CASCADE,
  user_id BIGINT NOT NULL REFERENCES users,
  joined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY(group_id,user_id)
);
CREATE TABLE group_items (
  group_id UUID NOT NULL,
  user_id BIGINT NOT NULL,
  product_id BIGINT NOT NULL REFERENCES products,
  quantity INT NOT NULL CHECK(quantity BETWEEN 1 AND 99),
  PRIMARY KEY(group_id,user_id,product_id),
  FOREIGN KEY(group_id,user_id) REFERENCES group_members ON DELETE CASCADE
);
CREATE INDEX group_members_user ON group_members(user_id);
