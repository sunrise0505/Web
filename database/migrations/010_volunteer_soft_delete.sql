-- 仅在对应志愿表尚无 deleted 字段时执行。原岗位、班次、报名和时长保留。
ALTER TABLE volunteer_position ADD COLUMN deleted BIT NOT NULL DEFAULT b'0';
ALTER TABLE volunteer_shift ADD COLUMN deleted BIT NOT NULL DEFAULT b'0';
