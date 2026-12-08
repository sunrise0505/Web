-- 已有课程库升级：为演示学生账号补齐邮箱，使「忘记密码 → 获取验证码」可以演示。
-- 执行前备份数据库；选择已有项目数据库后执行一次。
-- 只在邮箱为空时写入，不覆盖学生自己在个人资料里填写的地址；
-- 账号不存在时本脚本不产生任何变更，可重复执行。
INSERT INTO user_profile (user_id, email)
SELECT u.id,
       CASE u.username WHEN 'student' THEN 'lin@sdu.edu.cn' ELSE 'chen@sdu.edu.cn' END
FROM app_user u
WHERE u.username IN ('student', 'student2')
  AND NOT EXISTS (SELECT 1 FROM user_profile p WHERE p.user_id = u.id);

UPDATE user_profile p
JOIN app_user u ON u.id = p.user_id
SET p.email = CASE u.username WHEN 'student' THEN 'lin@sdu.edu.cn' ELSE 'chen@sdu.edu.cn' END
WHERE u.username IN ('student', 'student2')
  AND (p.email IS NULL OR p.email = '');
