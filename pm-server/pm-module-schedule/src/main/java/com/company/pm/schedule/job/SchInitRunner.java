package com.company.pm.schedule.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.entity.SchRestRule;
import com.company.pm.schedule.mapper.SchRestRuleMapper;
import com.company.pm.schedule.service.SchConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 排班模块启动初始化：补齐全局默认休息规则与求解参数（只补缺，不覆盖现场配置）。
 */
@Component
@Order(2)
public class SchInitRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SchInitRunner.class);

    private final SchRestRuleMapper ruleMapper;
    private final SchConfigService configService;

    public SchInitRunner(SchRestRuleMapper ruleMapper, SchConfigService configService) {
        this.ruleMapper = ruleMapper;
        this.configService = configService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        try {
            configService.ensureDefaults();
            Long cnt = ruleMapper.selectCount(new LambdaQueryWrapper<SchRestRule>()
                    .eq(SchRestRule::getScope, "GLOBAL").eq(SchRestRule::getScopeId, 0L));
            if (cnt == null || cnt == 0) {
                SchRestRule r = new SchRestRule();
                r.setScope("GLOBAL");
                r.setScopeId(0L);
                r.setMaxShiftsPerDay(1);
                r.setMaxWeeklyHours(40);
                r.setMaxWeeklyDays(6);
                r.setMaxContinuousDays(6);
                r.setMinRestHours(11);
                r.setNightRest(1);
                r.setMaxNightStreak(3);
                r.setHolidayWorkAllowed(1);
                r.setFixedRestWeekdays("");
                r.setAllowSwap(1);
                r.setAllowConsecutive(1);
                r.setHardCodes(SchConstants.DEFAULT_HARD_CODES);
                r.setRemark("系统默认全局规则，可按需修改");
                ruleMapper.insert(r);
                log.info("排班模块：已初始化默认全局休息规则");
            }
        } catch (Exception e) {
            log.warn("排班模块初始化默认规则/参数失败（不影响启动，稍后可手工配置）：{}", e.getMessage());
        }
    }
}
