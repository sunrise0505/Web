CREATE TABLE IF NOT EXISTS repair_ticket (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  venue_id BIGINT NOT NULL,
  reporter_id BIGINT NOT NULL,
  handler_id BIGINT,
  title VARCHAR(80) NOT NULL,
  category VARCHAR(24) NOT NULL,
  description VARCHAR(600) NOT NULL,
  result VARCHAR(500),
  status VARCHAR(20) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_repair_venue FOREIGN KEY (venue_id) REFERENCES venue(id),
  CONSTRAINT fk_repair_reporter FOREIGN KEY (reporter_id) REFERENCES app_user(id),
  CONSTRAINT fk_repair_handler FOREIGN KEY (handler_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS equipment (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  venue_id BIGINT NOT NULL,
  name VARCHAR(60) NOT NULL,
  description VARCHAR(240) NOT NULL,
  stock INT NOT NULL,
  available INT NOT NULL,
  enabled BIT NOT NULL,
  deleted BIT NOT NULL DEFAULT b'0',
  CONSTRAINT fk_equipment_venue FOREIGN KEY (venue_id) REFERENCES venue(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS equipment_loan (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  borrower_id BIGINT NOT NULL,
  venue_id BIGINT NOT NULL,
  purpose VARCHAR(200) NOT NULL,
  status VARCHAR(20) NOT NULL,
  due_date DATE NOT NULL,
  created_at DATETIME(6) NOT NULL,
  issued_at DATETIME(6),
  returned_at DATETIME(6),
  CONSTRAINT fk_loan_borrower FOREIGN KEY (borrower_id) REFERENCES app_user(id),
  CONSTRAINT fk_loan_venue FOREIGN KEY (venue_id) REFERENCES venue(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS equipment_loan_item (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  loan_id BIGINT NOT NULL,
  equipment_id BIGINT NOT NULL,
  quantity INT NOT NULL,
  UNIQUE KEY uq_loan_equipment (loan_id, equipment_id),
  CONSTRAINT fk_item_loan FOREIGN KEY (loan_id) REFERENCES equipment_loan(id),
  CONSTRAINT fk_item_equipment FOREIGN KEY (equipment_id) REFERENCES equipment(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS campus_activity (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  venue_id BIGINT NOT NULL,
  organizer_id BIGINT NOT NULL,
  name VARCHAR(80) NOT NULL,
  description VARCHAR(800) NOT NULL,
  capacity INT NOT NULL,
  starts_at DATETIME(6) NOT NULL,
  ends_at DATETIME(6) NOT NULL,
  signup_deadline DATETIME(6) NOT NULL,
  published BIT NOT NULL,
  deleted BIT NOT NULL DEFAULT b'0',
  CONSTRAINT fk_activity_venue FOREIGN KEY (venue_id) REFERENCES venue(id),
  CONSTRAINT fk_activity_organizer FOREIGN KEY (organizer_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS activity_enrollment (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  activity_id BIGINT NOT NULL,
  student_id BIGINT NOT NULL,
  active BIT NOT NULL,
  registered_at DATETIME(6) NOT NULL,
  cancelled_at DATETIME(6),
  UNIQUE KEY uq_activity_student (activity_id, student_id),
  CONSTRAINT fk_enrollment_activity FOREIGN KEY (activity_id) REFERENCES campus_activity(id),
  CONSTRAINT fk_enrollment_student FOREIGN KEY (student_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
