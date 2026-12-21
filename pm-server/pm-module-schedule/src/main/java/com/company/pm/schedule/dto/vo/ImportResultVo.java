package com.company.pm.schedule.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** Excel 导入结果：逐行处理，失败行不影响其它行。 */
@Data
public class ImportResultVo {
    private Integer total = 0;
    private Integer created = 0;
    private Integer updated = 0;
    private Integer skipped = 0;
    private Integer failed = 0;
    private List<String> errors = new ArrayList<>();
    private String summary;
}
