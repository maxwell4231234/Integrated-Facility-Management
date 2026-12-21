package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.entity.SchConfig;
import com.company.pm.schedule.mapper.SchConfigMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 排班参数：软约束权重、求解时限、随机种子。 */
@Service
public class SchConfigService {

    private final SchConfigMapper mapper;

    public SchConfigService(SchConfigMapper mapper) {
        this.mapper = mapper;
    }

    public Map<String, String> all() {
        Map<String, String> map = new LinkedHashMap<>();
        for (SchConfig c : mapper.selectList(null)) {
            map.put(c.getCfgKey(), c.getCfgValue());
        }
        return map;
    }

    public int getInt(String key, int def) {
        SchConfig c = find(key);
        if (c == null || c.getCfgValue() == null || c.getCfgValue().isBlank()) {
            return def;
        }
        try {
            return Integer.parseInt(c.getCfgValue().trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public long getLong(String key, long def) {
        SchConfig c = find(key);
        if (c == null || c.getCfgValue() == null || c.getCfgValue().isBlank()) {
            return def;
        }
        try {
            return Long.parseLong(c.getCfgValue().trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public SchConfig find(String key) {
        return mapper.selectOne(new LambdaQueryWrapper<SchConfig>().eq(SchConfig::getCfgKey, key));
    }

    /** 权重配置：fairness/preference/continuity/overtime/nightRest/timeLimitSeconds/seed */
    public Map<String, Object> weights() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fairness", getInt(SchConstants.CFG_SOFT_FAIRNESS, SchConstants.DEFAULT_SOFT_FAIRNESS));
        m.put("preference", getInt(SchConstants.CFG_SOFT_PREFERENCE, SchConstants.DEFAULT_SOFT_PREFERENCE));
        m.put("continuity", getInt(SchConstants.CFG_SOFT_CONTINUITY, SchConstants.DEFAULT_SOFT_CONTINUITY));
        m.put("overtime", getInt(SchConstants.CFG_SOFT_OVERTIME, SchConstants.DEFAULT_SOFT_OVERTIME));
        m.put("nightRest", getInt(SchConstants.CFG_SOFT_NIGHT_REST, SchConstants.DEFAULT_SOFT_NIGHT_REST));
        m.put("timeLimitSeconds", getInt(SchConstants.CFG_TIME_LIMIT, SchConstants.DEFAULT_TIME_LIMIT_SECONDS));
        m.put("seed", getLong(SchConstants.CFG_SEED, SchConstants.DEFAULT_SEED));
        return m;
    }

    @Transactional
    public void saveWeights(Map<String, Object> body) {
        if (body == null) {
            throw BizException.param("参数不能为空");
        }
        saveOne(SchConstants.CFG_SOFT_FAIRNESS, num(body.get("fairness"), 0, 100, "公平权重"), "公平权重");
        saveOne(SchConstants.CFG_SOFT_PREFERENCE, num(body.get("preference"), 0, 100, "偏好权重"), "偏好权重");
        saveOne(SchConstants.CFG_SOFT_CONTINUITY, num(body.get("continuity"), 0, 100, "连续性权重"), "连续性权重");
        saveOne(SchConstants.CFG_SOFT_OVERTIME, num(body.get("overtime"), 0, 100, "工时权重"), "工时权重");
        saveOne(SchConstants.CFG_SOFT_NIGHT_REST, num(body.get("nightRest"), 0, 100, "夜班休息权重"), "夜班休息权重");
        Integer limit = num(body.get("timeLimitSeconds"), 1, 300, "求解时限");
        if (limit != null) {
            saveOne(SchConstants.CFG_TIME_LIMIT, limit, "求解时限（秒）");
        }
        if (body.get("seed") != null) {
            try {
                long seed = Long.parseLong(String.valueOf(body.get("seed")).trim());
                saveOne(SchConstants.CFG_SEED, seed, "随机种子");
            } catch (NumberFormatException e) {
                throw BizException.param("随机种子必须是整数");
            }
        }
    }

    private Integer num(Object v, int min, int max, String label) {
        if (v == null || String.valueOf(v).isBlank()) {
            return null;
        }
        try {
            int n = Integer.parseInt(String.valueOf(v).trim());
            if (n < min || n > max) {
                throw BizException.param(label + "应在 " + min + "-" + max + " 之间");
            }
            return n;
        } catch (NumberFormatException e) {
            throw BizException.param(label + "必须是整数");
        }
    }

    private void saveOne(String key, Object value, String remark) {
        if (value == null) {
            return;
        }
        SchConfig c = find(key);
        if (c == null) {
            c = new SchConfig();
            c.setCfgKey(key);
            c.setCfgValue(String.valueOf(value));
            c.setRemark(remark);
            mapper.insert(c);
        } else {
            c.setCfgValue(String.valueOf(value));
            RowGuard.updated(mapper.updateById(c), "参数已被他人修改，请刷新后重试");
        }
    }

    /** 启动时补齐默认参数（只补缺，不覆盖现场配置） */
    @Transactional
    public void ensureDefaults() {
        ensure(SchConstants.CFG_SOFT_FAIRNESS, String.valueOf(SchConstants.DEFAULT_SOFT_FAIRNESS), "公平权重");
        ensure(SchConstants.CFG_SOFT_PREFERENCE, String.valueOf(SchConstants.DEFAULT_SOFT_PREFERENCE), "偏好权重");
        ensure(SchConstants.CFG_SOFT_CONTINUITY, String.valueOf(SchConstants.DEFAULT_SOFT_CONTINUITY), "连续性权重");
        ensure(SchConstants.CFG_SOFT_OVERTIME, String.valueOf(SchConstants.DEFAULT_SOFT_OVERTIME), "工时权重");
        ensure(SchConstants.CFG_SOFT_NIGHT_REST, String.valueOf(SchConstants.DEFAULT_SOFT_NIGHT_REST), "夜班休息权重");
        ensure(SchConstants.CFG_TIME_LIMIT, String.valueOf(SchConstants.DEFAULT_TIME_LIMIT_SECONDS), "求解时限（秒）");
        ensure(SchConstants.CFG_SEED, String.valueOf(SchConstants.DEFAULT_SEED), "随机种子（可复现）");
    }

    private void ensure(String key, String value, String remark) {
        if (find(key) != null) {
            return;
        }
        SchConfig c = new SchConfig();
        c.setCfgKey(key);
        c.setCfgValue(value);
        c.setRemark(remark);
        mapper.insert(c);
    }

    public List<SchConfig> list() {
        return mapper.selectList(new LambdaQueryWrapper<SchConfig>().orderByAsc(SchConfig::getId));
    }
}
