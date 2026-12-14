CREATE TABLE IF NOT EXISTS lost_item (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  venue_id BIGINT NOT NULL,
  publisher_id BIGINT NOT NULL,
  kind VARCHAR(12) NOT NULL,
  state VARCHAR(12) NOT NULL,
  title VARCHAR(80) NOT NULL,
  description VARCHAR(600) NOT NULL,
  occurrence_date DATE NOT NULL,
  created_at DATETIME(6) NOT NULL,
  FOREIGN KEY (venue_id) REFERENCES venue(id),
  FOREIGN KEY (publisher_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS lost_claim (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  item_id BIGINT NOT NULL,
  student_id BIGINT NOT NULL,
  proof VARCHAR(600) NOT NULL,
  state VARCHAR(12) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT uq_lost_claim_user UNIQUE (item_id, student_id),
  FOREIGN KEY (item_id) REFERENCES lost_item(id),
  FOREIGN KEY (student_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS volunteer_position (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  venue_id BIGINT NOT NULL,
  organizer_id BIGINT NOT NULL,
  title VARCHAR(80) NOT NULL,
  description VARCHAR(600) NOT NULL,
  FOREIGN KEY (venue_id) REFERENCES venue(id),
  deleted BIT NOT NULL DEFAULT b'0',
  FOREIGN KEY (organizer_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS volunteer_shift (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  position_id BIGINT NOT NULL,
  starts_at DATETIME(6) NOT NULL,
  ends_at DATETIME(6) NOT NULL,
  credit_minutes INT NOT NULL,
  capacity INT NOT NULL,
  deleted BIT NOT NULL DEFAULT b'0',
  FOREIGN KEY (position_id) REFERENCES volunteer_position(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS volunteer_signup (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  shift_id BIGINT NOT NULL,
  student_id BIGINT NOT NULL,
  confirmed_by_id BIGINT NULL,
  state VARCHAR(12) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  service_minutes INT NOT NULL,
  confirmed_at DATETIME(6) NULL,
  CONSTRAINT uq_volunteer_shift_student UNIQUE (shift_id, student_id),
  INDEX idx_volunteer_signup_student (student_id, state),
  FOREIGN KEY (shift_id) REFERENCES volunteer_shift(id),
  FOREIGN KEY (student_id) REFERENCES app_user(id),
  FOREIGN KEY (confirmed_by_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
