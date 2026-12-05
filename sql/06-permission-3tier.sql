-- =============================================================================
-- 06-permission-3tier.sql   三档权限模型迁移（系统管理员 / 日常操作 / 仅查看）
-- =============================================================================
-- 适用形态：MariaDB / MySQL（H2 的 MySQL 兼容模式同样可跑）
-- 执行时机：升级到带 write/delete 动作的版本后，服务启动之前执行一次
-- 幂等性  ：可重复执行，第二次起无副作用
--
-- 背景：老库里 manage 一个动作同时管「新增/修改/删除」，导致「能录单不能删」
--       这一档无法表达。新版把 manage 拆成 write + delete，本脚本负责把老库
--       里三个内置角色的超配授权收回到三档边界内。
--
-- 脚本只做「删超配 + 系统动作改名」，不补授权：
--   缺失的 write / export / system:archive / system:job 由服务启动时的
--   DataSeeder 补齐（只增不删，不会覆盖现场手工开的授权）。
--
-- 执行前请先备份：
--   mysqldump -u root -p pm_portal > pm_portal-before-3tier.sql
-- 或在部署机上执行：
--   sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. 日常操作档（ENGINEER）：收回「删除」「批量导入」「报告模板配置」
--    manage 蕴含 delete，不收回等于日常操作档仍能删数据；
--    import 会一次性覆盖大量数据，只留给系统管理员；
--    template 是规则设定（改模板会影响所有人的填报口径），也只给管理员。
--    如现场确需让主管改模板，执行本脚本后单独补一行即可：
--      INSERT INTO sys_permission(role_id, module_code, action)
--      SELECT id, 'maintenance', 'template' FROM sys_role WHERE code = 'ENGINEER';
-- -----------------------------------------------------------------------------
DELETE FROM sys_permission
 WHERE action IN ('manage', 'import', 'template')
   AND role_id IN (SELECT id FROM sys_role WHERE code = 'ENGINEER');

-- -----------------------------------------------------------------------------
-- 2. 仅查看档（OPERATOR）：收回导出
--    导出等于数据外带，C 档默认不给；需要时再单独授 X:export。
-- -----------------------------------------------------------------------------
DELETE FROM sys_permission
 WHERE action <> 'view'
   AND role_id IN (SELECT id FROM sys_role WHERE code = 'OPERATOR');

-- -----------------------------------------------------------------------------
-- 3. 系统模块动作细分：system:view 拆成 system:archive + system:job
--    原来一个 system:view 同时盖住「版本归档 / 任务日志 / 用户与权限」三个页面，
--    想让日常操作查归档就必须连用户管理一起给。
--    用户与权限改为 system:user，审计日志保持 system:audit。
-- -----------------------------------------------------------------------------
UPDATE sys_permission SET action = 'archive'
 WHERE module_code = 'system' AND action = 'view';

-- 已有归档查看权的角色，同步补上任务日志（原 system:view 同时管这两个页面）
INSERT INTO sys_permission (role_id, module_code, action)
SELECT p.role_id, 'system', 'job'
  FROM sys_permission p
 WHERE p.module_code = 'system'
   AND p.action = 'archive'
   AND NOT EXISTS (
       SELECT 1 FROM sys_permission q
        WHERE q.role_id = p.role_id
          AND q.module_code = 'system'
          AND q.action = 'job'
   );

-- -----------------------------------------------------------------------------
-- 4. 校验：执行后应看到三档边界
--    ADMIN    -> *:*
--    ENGINEER -> 7 模块 × (view/write/export) + system:archive/system:job
--    OPERATOR -> 7 模块 × view
-- -----------------------------------------------------------------------------
SELECT r.code AS role_code,
       r.name AS role_name,
       p.module_code,
       GROUP_CONCAT(p.action ORDER BY p.action) AS actions
  FROM sys_role r
  LEFT JOIN sys_permission p ON p.role_id = r.id
 GROUP BY r.code, r.name, p.module_code
 ORDER BY r.code, p.module_code;
