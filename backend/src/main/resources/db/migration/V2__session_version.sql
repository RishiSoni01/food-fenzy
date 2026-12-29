-- Defense against a login racing a password reset or an in-flight session save.
ALTER TABLE users ADD COLUMN auth_version INTEGER NOT NULL DEFAULT 0;
