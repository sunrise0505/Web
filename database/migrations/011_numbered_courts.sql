-- 课程演示配置。保留默认场地作为 1 号场，旧预约、暂停和软删除状态不变。
-- 仅补齐缺少的编号，已存在的「2号场」和「2 号场」视为同一编号。
INSERT INTO court (venue_id, name, enabled, deleted)
SELECT v.id, CONCAT(n.num, ' 号场'), TRUE, FALSE
FROM venue v
JOIN (SELECT 2 AS num UNION ALL SELECT 3 UNION ALL SELECT 4) n
  ON v.category = '羽毛球' OR (v.category = '篮球' AND n.num = 2)
JOIN court base ON base.venue_id = v.id AND base.name = '默认场地' AND base.deleted = FALSE
LEFT JOIN court present ON present.venue_id = v.id
  AND REPLACE(present.name, ' ', '') IN (CONCAT(n.num, '号场'), CONCAT(n.num, '号场地'))
WHERE v.deleted = FALSE AND present.id IS NULL
ORDER BY v.id, n.num;
