-- 已有课程库升级：只新增两张表，不修改账号、场馆或预约。
-- 执行前备份数据库；选择已有项目数据库后执行。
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

-- recipient_id 等是后端生成的历史事件标识，不设置外键，避免与预约的用户/场馆锁反向等待。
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
