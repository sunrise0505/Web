-- 自助重置密码的一次性验证码。课程模式每次启动都会执行，必须保持幂等。
-- 只保存验证码的 BCrypt 摘要，不保存明文；主键复用用户 ID，账号同时只有一个有效验证码。
CREATE TABLE IF NOT EXISTS password_recovery_code (
  user_id BIGINT NOT NULL PRIMARY KEY,
  code_hash VARCHAR(100) NOT NULL,
  expires_at DATETIME(6) NOT NULL,
  attempts INT NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_recovery_code_user FOREIGN KEY (user_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
