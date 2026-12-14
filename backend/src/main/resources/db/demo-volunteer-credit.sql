-- 旧演示库按原班次时长补齐可获分钟数，不改学生已确认的时长。
ALTER TABLE IF EXISTS volunteer_shift ADD COLUMN IF NOT EXISTS credit_minutes INT
  NOT NULL USING DATEDIFF('SECOND', starts_at, ends_at) / 60;
