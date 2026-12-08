package com.company.pm.supplier.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 仓库旧供应商表 inv_supplier → 供应商主档 sup_supplier 的迁移（启动时执行，幂等）。
 *
 * <p><b>为什么代码里还要做一遍</b>：{@code sql/13-supplier.sql} 里的迁移只对 MySQL/MariaDB 生效，
 * 本地 H2 开发库启动时不会执行那个脚本。没有这一步，开发库上「供应商模块上线前建的出入库单」
 * 会查不到供应商名，而生产是正常的 —— 这种「只有开发环境不对」的差异最难排查。
 *
 * <p><b>与 SQL 脚本并存是安全的</b>：id 原值保留 + {@code NOT EXISTS} 双重去重，
 * 生产上脚本已经迁过的行不会重复插入。编码撞车（老库手工建过 SUP-0003）时跳过该行，
 * 留给人工处理，不让启动失败。
 *
 * <p><b>id 原值保留</b>是这条迁移的核心约束：{@code inv_order.supplier_id} /
 * {@code inv_material.supplier_id} 一行都不用改写。
 *
 * <p><b>失败不阻塞启动</b>：inv_supplier 不存在（已清理的环境）或迁移异常只记日志。
 */
@Component
public class InvSupplierMigrator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(InvSupplierMigrator.class);

    /** active=1 的存量迁成 QUALIFIED：它们已在被单据使用，标成 PENDING 会让单据丢名字 */
    private static final String COPY_SQL = """
            INSERT INTO sup_supplier
                (id, code, name, contact, phone, address, tax_no, remark, active,
                 status, supplier_type, enter_date,
                 created_by, created_at, updated_by, updated_at, deleted, version)
            SELECT s.id, s.code, s.name, s.contact, s.phone, s.address, s.tax_no, s.remark,
                   COALESCE(s.active, 1),
                   CASE WHEN COALESCE(s.active, 1) = 1 THEN 'QUALIFIED' ELSE 'SUSPENDED' END,
                   'OTHER',
                   CAST(s.created_at AS DATE),
                   s.created_by, s.created_at, s.updated_by, s.updated_at, COALESCE(s.deleted, 0), 0
              FROM inv_supplier s
             WHERE NOT EXISTS (SELECT 1 FROM sup_supplier t WHERE t.id = s.id)
               AND NOT EXISTS (SELECT 1 FROM sup_supplier t WHERE t.code = s.code)
            """;

    private final JdbcTemplate jdbcTemplate;

    public InvSupplierMigrator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            migrate();
        } catch (Exception e) {
            // 迁移失败不能让服务起不来：先保证可用，问题下次启动再试
            log.warn("inv_supplier → sup_supplier 迁移中断（不影响启动）：{}", e.getMessage(), e);
        }
    }

    private void migrate() {
        Integer oldCount;
        try {
            oldCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM inv_supplier", Integer.class);
        } catch (Exception e) {
            // 全新环境可能没有这张表（或被清理过），属正常情况
            log.debug("inv_supplier 不可读，跳过迁移：{}", e.getMessage());
            return;
        }
        if (oldCount == null || oldCount == 0) {
            return;
        }

        long t0 = System.currentTimeMillis();
        int inserted = jdbcTemplate.update(COPY_SQL);
        Integer newCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sup_supplier", Integer.class);

        if (inserted > 0) {
            log.info("供应商迁移完成：inv_supplier {} 条 → 新增 sup_supplier {} 条（主档共 {} 条），耗时 {} ms",
                    oldCount, inserted, newCount, System.currentTimeMillis() - t0);
        }
        if (newCount != null && oldCount > newCount) {
            // 不中断启动，但必须留痕：编码撞车被跳过的行需要人工核对
            log.warn("供应商迁移后有 {} 条旧数据未进入主档（编码与主档重复或 id 冲突），请人工核对",
                    oldCount - newCount);
        }
    }
}
