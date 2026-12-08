-- 对已有课程库执行一次；执行前请备份并确认列尚不存在。
ALTER TABLE venue ADD COLUMN deleted BIT NOT NULL DEFAULT b'0';
ALTER TABLE court ADD COLUMN deleted BIT NOT NULL DEFAULT b'0';
ALTER TABLE equipment ADD COLUMN deleted BIT NOT NULL DEFAULT b'0';
ALTER TABLE campus_activity ADD COLUMN deleted BIT NOT NULL DEFAULT b'0';
