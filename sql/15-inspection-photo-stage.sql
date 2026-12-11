-- =====================================================================
-- 点检照片「先传后提交」：ins_record_photo.record_id 允许为空
-- =====================================================================
-- 背景：移动端流程是「拍照 → 先上传 → 填完所有项 → 提交时带 photoId」。
--       上传那一刻记录还不存在（记录要等提交才落库），所以 record_id 必须允许暂时为空，
--       提交时再由服务端绑定（同时校验「必须是我本次上传、且尚未绑定」）。
--
-- 为什么不用 ALTER ... MODIFY 直接跑：MariaDB / MySQL 都没有 MODIFY COLUMN IF NULLABLE
-- 这种写法，重复执行虽然不报错但会每次重建表（大表代价高），所以查 information_schema
-- 后动态执行（同 13-supplier.sql / 14-inspection.sql 的做法）。
--
-- 幂等：已经是 NULL 可空就跳过。
-- =====================================================================

DROP PROCEDURE IF EXISTS pm_fix_ins_photo_stage;
DELIMITER $$
CREATE PROCEDURE pm_fix_ins_photo_stage()
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE()
               AND TABLE_NAME = 'ins_record_photo'
               AND COLUMN_NAME = 'record_id'
               AND IS_NULLABLE = 'NO') THEN
    ALTER TABLE ins_record_photo
      MODIFY COLUMN record_id BIGINT DEFAULT NULL
        COMMENT 'ins_record.id；NULL = 已上传、尚未绑定记录的暂存照片';
  END IF;
END$$
DELIMITER ;
CALL pm_fix_ins_photo_stage();
DROP PROCEDURE IF EXISTS pm_fix_ins_photo_stage;
