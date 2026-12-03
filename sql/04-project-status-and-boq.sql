-- ============================================================
-- 工程施工：状态口径调整 + 新增「工程清单」资料类别
-- 适用：已按 01-schema-{mysql,mariadb}.sql 建过库的环境（增量执行，幂等）
-- 日期：2026-12-03
-- ============================================================

-- 1) 状态口径：PLANNING 规划中 / BIDDING 招标中 / PREPARING 准备中 /
--              DOING 施工中 / DONE 已完工 / ACCEPTED 已验收
--    旧的 PAUSED（暂停）取消，存量并入「施工中」，避免列表出现未知状态码。
UPDATE prj_project SET status = 'DOING' WHERE status = 'PAUSED';

-- 2) 「工程清单」作为 prj_archive 的一个新类别（BOQ），不参与资料完整性判定。
--    表结构无需变更（category 是 VARCHAR，类别字典在代码里），这里只做说明与校验索引。
--    如需按类别快速筛选，可保留既有索引 idx_prj_archive_project_category。
