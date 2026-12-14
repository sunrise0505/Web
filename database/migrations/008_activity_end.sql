-- 仅在 MySQL 旧表 campus_activity 缺少 ends_at 时执行一次。
-- 已有活动暂按两小时补齐，管理员可按实际安排调整。
ALTER TABLE campus_activity ADD COLUMN ends_at DATETIME(6) NULL AFTER starts_at;
UPDATE campus_activity SET ends_at = DATE_ADD(starts_at, INTERVAL 2 HOUR) WHERE ends_at IS NULL;
ALTER TABLE campus_activity MODIFY COLUMN ends_at DATETIME(6) NOT NULL;
