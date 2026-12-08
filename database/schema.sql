-- 在课程分配的 java_1_11 数据库执行。只创建项目表，不创建或删除数据库。
-- 不包含示例账号；首次初始化账号见 README 的 APP_SEED_ENABLED 说明。
-- 头像、个人资料、预约操作和校园服务表由后端课程模式启动时应用 backend/src/main/resources/db/ 下的增量 SQL 创建。
CREATE TABLE IF NOT EXISTS app_user (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(40) NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  display_name VARCHAR(40) NOT NULL,
  role VARCHAR(16) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS campus (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(20) NOT NULL UNIQUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO campus (name) VALUES
  ('中心校区'), ('洪家楼校区'), ('趵突泉校区'), ('千佛山校区'),
  ('兴隆山校区'), ('软件园校区'), ('威海校区'), ('青岛校区');

CREATE TABLE IF NOT EXISTS venue (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(60) NOT NULL,
  category VARCHAR(20) NOT NULL,
  campus VARCHAR(20) NOT NULL DEFAULT '中心校区',
  campus_id BIGINT NULL,
  location VARCHAR(100) NOT NULL,
  description VARCHAR(500) NOT NULL,
  capacity INT NOT NULL,
  open_hour INT NOT NULL,
  close_hour INT NOT NULL,
  enabled BIT NOT NULL,
  deleted BIT NOT NULL DEFAULT b'0',
  theme VARCHAR(20) NOT NULL,
  CONSTRAINT fk_venue_campus FOREIGN KEY (campus_id) REFERENCES campus(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS court (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  venue_id BIGINT NOT NULL,
  name VARCHAR(40) NOT NULL,
  enabled BIT NOT NULL,
  deleted BIT NOT NULL DEFAULT b'0',
  CONSTRAINT uk_court_venue_name UNIQUE (venue_id, name),
  CONSTRAINT fk_court_venue FOREIGN KEY (venue_id) REFERENCES venue(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS booking (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  venue_id BIGINT NOT NULL,
  court_id BIGINT NULL,
  booking_date DATE NOT NULL,
  start_hour INT NOT NULL,
  duration_hours INT NOT NULL DEFAULT 1,
  participants INT NOT NULL,
  purpose VARCHAR(200) NOT NULL,
  status VARCHAR(20) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  checked_in_at DATETIME(6) NULL,
  CONSTRAINT fk_booking_user FOREIGN KEY (user_id) REFERENCES app_user(id),
  CONSTRAINT fk_booking_venue FOREIGN KEY (venue_id) REFERENCES venue(id),
  CONSTRAINT fk_booking_court FOREIGN KEY (court_id) REFERENCES court(id),
  INDEX idx_booking_slot (venue_id, booking_date, start_hour)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS slot_occupancy (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  booking_id BIGINT NOT NULL,
  court_id BIGINT NOT NULL,
  slot_date DATE NOT NULL,
  slot_hour INT NOT NULL,
  CONSTRAINT uk_court_slot UNIQUE (court_id, slot_date, slot_hour),
  CONSTRAINT fk_occupancy_booking FOREIGN KEY (booking_id) REFERENCES booking(id),
  CONSTRAINT fk_occupancy_court FOREIGN KEY (court_id) REFERENCES court(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS booking_event (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  booking_id BIGINT NOT NULL,
  actor_id BIGINT NOT NULL,
  action VARCHAR(16) NOT NULL,
  from_status VARCHAR(20) NULL,
  to_status VARCHAR(20) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_event_booking FOREIGN KEY (booking_id) REFERENCES booking(id),
  CONSTRAINT fk_event_actor FOREIGN KEY (actor_id) REFERENCES app_user(id),
  INDEX idx_booking_event_history (booking_id, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 消息保留接收者及关联业务标识，避免与预约业务的锁顺序发生冲突。
CREATE TABLE IF NOT EXISTS user_notification (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  recipient_id BIGINT NOT NULL,
  event_key VARCHAR(120) NOT NULL,
  type VARCHAR(40) NOT NULL,
  title VARCHAR(120) NOT NULL,
  message VARCHAR(1000) NOT NULL,
  booking_id BIGINT NULL,
  review_id BIGINT NULL,
  created_at DATETIME(6) NOT NULL,
  read_at DATETIME(6) NULL,
  CONSTRAINT uk_notification_recipient_event UNIQUE (recipient_id, event_key),
  INDEX idx_notification_recipient_created (recipient_id, created_at, id),
  INDEX idx_notification_recipient_read (recipient_id, read_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS venue_review (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  booking_id BIGINT NOT NULL,
  rating INT NOT NULL,
  comment VARCHAR(1000) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  reply VARCHAR(1000) NULL,
  replied_at DATETIME(6) NULL,
  CONSTRAINT uk_venue_review_booking UNIQUE (booking_id),
  CONSTRAINT fk_venue_review_booking FOREIGN KEY (booking_id) REFERENCES booking(id),
  CONSTRAINT ck_venue_review_rating CHECK (rating BETWEEN 1 AND 5),
  INDEX idx_venue_review_created (created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 自助重置密码的一次性验证码。只保存 BCrypt 摘要，不保存明文。
CREATE TABLE IF NOT EXISTS password_recovery_code (
  user_id BIGINT NOT NULL PRIMARY KEY,
  code_hash VARCHAR(100) NOT NULL,
  expires_at DATETIME(6) NOT NULL,
  attempts INT NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_recovery_code_user FOREIGN KEY (user_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
