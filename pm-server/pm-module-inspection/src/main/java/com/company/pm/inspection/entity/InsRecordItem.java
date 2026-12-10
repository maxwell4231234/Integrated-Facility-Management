package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 记录明细（ins_record_item）。一行对应模板里的一个项目。
 * judge 是服务端判定的结果，客户端传上来的判定只作参考、不落库。
 */
@Data
@TableName("ins_record_item")
public class InsRecordItem {

    @TableId(type = IdType.AUTO)
    private Long id;
    /** ins_record.id */
    private Long recordId;
    /** ins_tpl_item.id */
    private Long tplItemId;
    /** 名称快照 */
    private String itemName;
    private String itemType;
    /** CHECK / TEXT 的值；CHECK 存 OK / ABNORMAL */
    private String valueText;
    /** NUMBER 的值 */
    private BigDecimal valueNum;
    /** SINGLE / MULTI 的值：["A","B"] */
    private String valueJson;
    /** OK / NG / NA */
    private String judge;
    /** NG 必须说明 */
    private String remark;
    private Integer sortNo;
    private LocalDateTime createdAt;
}
