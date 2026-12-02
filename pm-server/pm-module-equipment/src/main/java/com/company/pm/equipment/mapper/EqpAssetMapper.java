package com.company.pm.equipment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.equipment.entity.EqpAsset;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface EqpAssetMapper extends BaseMapper<EqpAsset> {

    /**
     * 取某前缀下已用过的编号（含逻辑删除的行）。
     * 编号不回收：删过的设备编号也要占位，否则历史记录会对不上。
     */
    @Select("SELECT eqp_no FROM eqp_asset WHERE eqp_no LIKE CONCAT(#{prefix}, '%')")
    List<String> selectNosWithPrefix(@Param("prefix") String prefix);

    /** 编号是否被占用（含逻辑删除），excludeId 用于编辑时排除自己 */
    @Select("SELECT COUNT(*) FROM eqp_asset WHERE eqp_no = #{eqpNo} AND id <> #{excludeId}")
    long countByNo(@Param("eqpNo") String eqpNo, @Param("excludeId") long excludeId);

    /**
     * 按设备聚合维保情况：一个设备的全部维保项目合并成一行。
     * 注意别名必须下划线（H2 开了 DATABASE_TO_LOWER，驼峰别名会对不上实体字段）。
     */
    @Select("""
            SELECT i.eqp_id            AS eqp_id,
                   COUNT(DISTINCT i.id) AS mnt_count,
                   MAX(w.done_date)     AS last_date,
                   MIN(CASE WHEN w.status = 'PENDING' AND w.plan_date >= #{today} THEN w.plan_date END) AS next_date,
                   SUM(CASE WHEN w.status = 'DONE' THEN 1 ELSE 0 END)  AS done_count,
                   SUM(CASE WHEN w.status = 'PENDING' AND w.plan_date < #{today} THEN 1 ELSE 0 END) AS overdue_count
            FROM mnt_item i
            LEFT JOIN mnt_work w ON w.item_id = i.id AND w.deleted = 0
            WHERE i.deleted = 0 AND i.eqp_id IS NOT NULL
            GROUP BY i.eqp_id
            """)
    List<EqpMntStat> selectMntStatByEquipment(@Param("today") LocalDate today);

    /** 按维保项目聚合：最近实施 / 下次计划 / 完成次数 / 是否超期（设备详情用） */
    @Select("""
            SELECT w.item_id          AS item_id,
                   MAX(w.done_date)   AS last_date,
                   MIN(CASE WHEN w.status = 'PENDING' AND w.plan_date >= #{today} THEN w.plan_date END) AS next_date,
                   SUM(CASE WHEN w.status = 'DONE' THEN 1 ELSE 0 END) AS done_count,
                   SUM(CASE WHEN w.status = 'PENDING' AND w.plan_date < #{today} THEN 1 ELSE 0 END) AS overdue_count
            FROM mnt_work w
            WHERE w.deleted = 0
            GROUP BY w.item_id
            """)
    List<ItemStat> selectWorkStatByItem(@Param("today") LocalDate today);

    @Data
    class EqpMntStat {
        private Long eqpId;
        private Integer mntCount;
        private LocalDate lastDate;
        private LocalDate nextDate;
        private Integer doneCount;
        private Integer overdueCount;
    }

    @Data
    class ItemStat {
        private Long itemId;
        private LocalDate lastDate;
        private LocalDate nextDate;
        private Integer doneCount;
        private Integer overdueCount;
    }
}
