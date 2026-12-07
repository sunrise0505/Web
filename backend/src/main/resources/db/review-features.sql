CREATE TABLE IF NOT EXISTS user_avatar (
  user_id BIGINT NOT NULL PRIMARY KEY,
  image LONGBLOB NOT NULL,
  CONSTRAINT fk_user_avatar_user FOREIGN KEY (user_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS user_profile (
  user_id BIGINT NOT NULL PRIMARY KEY,
  email VARCHAR(254),
  recovery_hash VARCHAR(100),
  CONSTRAINT fk_user_profile_user FOREIGN KEY (user_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS password_reset_request (
  user_id BIGINT NOT NULL PRIMARY KEY,
  status VARCHAR(16) NOT NULL,
  requested_at DATETIME NOT NULL,
  resolved_at DATETIME,
  CONSTRAINT fk_password_reset_user FOREIGN KEY (user_id) REFERENCES app_user(id)
);
