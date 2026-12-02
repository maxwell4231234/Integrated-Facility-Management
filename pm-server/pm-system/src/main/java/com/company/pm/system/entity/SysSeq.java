package com.company.pm.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

/**
 * 通用序号表：同一业务键 + 同一天内递增，跨日重置。
 */
@Data
@TableName("sys_seq")
public class SysSeq {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String seqKey;
    private LocalDate seqDate;
    private Long curVal;
}
