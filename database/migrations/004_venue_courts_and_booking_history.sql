-- 停止应用并备份旧库后执行一次。保留已有账号、场馆和预约。
CREATE TABLE IF NOT EXISTS campus (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(20) NOT NULL UNIQUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO campus (name) VALUES
  ('中心校区'), ('洪家楼校区'), ('趵突泉校区'), ('千佛山校区'),
  ('兴隆山校区'), ('软件园校区'), ('威海校区'), ('青岛校区');
INSERT IGNORE INTO campus (name) SELECT DISTINCT campus FROM venue;
ALTER TABLE venue ADD COLUMN campus_id BIGINT NULL,
  ADD CONSTRAINT fk_venue_campus FOREIGN KEY (campus_id) REFERENCES campus(id);
UPDATE venue v JOIN campus c ON c.name = v.campus SET v.campus_id = c.id;

CREATE TABLE IF NOT EXISTS court (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  venue_id BIGINT NOT NULL,
  name VARCHAR(40) NOT NULL,
  enabled BIT NOT NULL,
  CONSTRAINT uk_court_venue_name UNIQUE (venue_id, name),
  CONSTRAINT fk_court_venue FOREIGN KEY (venue_id) REFERENCES venue(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO court (venue_id, name, enabled)
SELECT id, '默认场地', 1 FROM venue;
ALTER TABLE booking ADD COLUMN court_id BIGINT NULL,
  ADD CONSTRAINT fk_booking_court FOREIGN KEY (court_id) REFERENCES court(id);
UPDATE booking b JOIN court c ON c.venue_id = b.venue_id AND c.name = '默认场地'
SET b.court_id = c.id;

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

-- 回填仍可预约范围内的占用。若旧活跃订单存在违规重叠，唯一约束会报错，需先核对数据。
SET @migration_now = UTC_TIMESTAMP() + INTERVAL 8 HOUR;
INSERT INTO slot_occupancy (booking_id, court_id, slot_date, slot_hour)
SELECT b.id, b.court_id, b.booking_date, b.start_hour + n.offset_hour
FROM booking b JOIN (SELECT 0 AS offset_hour UNION ALL SELECT 1) n ON n.offset_hour < b.duration_hours
WHERE b.status IN ('PENDING', 'APPROVED', 'CHECKED_IN')
  AND TIMESTAMP(b.booking_date, MAKETIME(b.start_hour + n.offset_hour, 0, 0)) > @migration_now
  AND (b.status <> 'PENDING' OR TIMESTAMP(b.booking_date, MAKETIME(b.start_hour, 0, 0)) > @migration_now);
