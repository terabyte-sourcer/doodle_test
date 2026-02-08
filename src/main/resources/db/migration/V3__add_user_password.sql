-- =============================================
-- V3: Add password column to users table for JWT authentication
-- =============================================

ALTER TABLE users ADD COLUMN password VARCHAR(255);

-- Set a default bcrypt hash for existing users (password: "changeme")
-- In production, you would force a password reset instead.
UPDATE users SET password = '$2a$10$dummyhashforexistingusersplaceholder' WHERE password IS NULL;

ALTER TABLE users ALTER COLUMN password SET NOT NULL;

