package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.exception.BizException;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.entity.SchHoliday;
import com.company.pm.schedule.mapper.SchHolidayMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;

/** 节假日 / 调休上班日维护（供覆盖需求周期模板与求解器判断「工作日/周末/节假日」）。 */
@Service
public class SchHolidayService {

    private final SchHolidayMapper mapper;

    public SchHolidayService(SchHolidayMapper mapper) {
        this.mapper = mapper;
    }

    public List<SchHoliday> list(Integer year) {
        LambdaQueryWrapper<SchHoliday> w = new LambdaQueryWrapper<>();
        if (year != null) {
            LocalDate from = LocalDate.of(year, 1, 1);
            w.ge(SchHoliday::getHolidayDate, from).le(SchHoliday::getHolidayDate, from.plusYears(1).minusDays(1));
        }
        w.orderByAsc(SchHoliday::getHolidayDate);
        return mapper.selectList(w);
    }

    @Transactional
    public Long create(SchHoliday req) {
        if (req == null || req.getHolidayDate() == null) {
            throw BizException.param("请选择日期");
        }
        String type = StringUtils.hasText(req.getHolidayType()) ? req.getHolidayType() : "HOLIDAY";
        if (!SchConstants.HOLIDAY_TYPES.containsKey(type)) {
            throw BizException.param("日期类型不合法（HOLIDAY/WORKDAY）");
        }
        Long dup = mapper.selectCount(new LambdaQueryWrapper<SchHoliday>()
                .eq(SchHoliday::getHolidayDate, req.getHolidayDate()));
        if (dup != null && dup > 0) {
            throw BizException.conflict("该日期已维护：" + req.getHolidayDate());
        }
        SchHoliday h = new SchHoliday();
        h.setHolidayDate(req.getHolidayDate());
        h.setName(StringUtils.hasText(req.getName()) ? req.getName().trim() : "节假日");
        h.setHolidayType(type);
        h.setRemark(req.getRemark());
        mapper.insert(h);
        return h.getId();
    }

    @Transactional
    public void delete(Long id) {
        if (mapper.selectById(id) == null) {
            throw BizException.notFound("节假日记录不存在");
        }
        mapper.deletePhysical(id);
    }
}
