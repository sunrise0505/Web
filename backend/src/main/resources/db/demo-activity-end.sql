-- 仅为缺少结束时间的旧 H2 活动补两小时。新库由 Hibernate 建表。
ALTER TABLE IF EXISTS campus_activity ADD COLUMN IF NOT EXISTS ends_at TIMESTAMP(6)
  NOT NULL USING DATEADD('HOUR', 2, starts_at);
