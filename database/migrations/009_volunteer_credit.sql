-- 仅对缺少 credit_minutes 的 MySQL 旧版 volunteer_shift 表执行一次。
ALTER TABLE volunteer_shift ADD COLUMN credit_minutes INT NULL AFTER ends_at;
UPDATE volunteer_shift SET credit_minutes = TIMESTAMPDIFF(MINUTE, starts_at, ends_at)
WHERE credit_minutes IS NULL;
ALTER TABLE volunteer_shift MODIFY COLUMN credit_minutes INT NOT NULL;
