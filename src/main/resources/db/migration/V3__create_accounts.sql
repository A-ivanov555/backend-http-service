CREATE TABLE accounts (
    username VARCHAR(40) PRIMARY KEY,
    password_hash VARCHAR(255),
    role VARCHAR(10) NOT NULL CHECK (role IN ('USER', 'ADMIN')),
    enabled BOOLEAN NOT NULL,
    CONSTRAINT chk_account_password CHECK (NOT enabled OR password_hash IS NOT NULL)
);

-- Зарезервированный владелец старых записей. Вход закрыт до настройки пароля.
INSERT INTO accounts (username, role, enabled) VALUES ('admin', 'ADMIN', FALSE);
