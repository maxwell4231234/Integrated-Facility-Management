package com.company.pm.system.service.impl;

import com.company.pm.common.api.ErrorCode;
import com.company.pm.common.config.AppProperties;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.manage.ManageAuthService;
import com.company.pm.common.security.LoginUser;
import com.company.pm.system.entity.SysManagePwd;
import com.company.pm.system.mapper.SysManagePwdMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 全局管理密码校验：
 * - 管理态按登录会话（JWT token）隔离，30 分钟有效；单实例部署用内存态即可，后续可换 Redis
 * - 连续错误 5 次锁定 10 分钟（计数与锁定时间落库，重启不丢失，且为全局锁定）
 */
@Service
public class ManageAuthServiceImpl implements ManageAuthService {

    private static final Logger log = LoggerFactory.getLogger(ManageAuthServiceImpl.class);
    private static final long ROW_ID = 1L;

    private final SysManagePwdMapper mapper;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties props;

    /** 会话键 -> 管理态到期时间 */
    private final Map<String, LocalDateTime> sessions = new ConcurrentHashMap<>();

    public ManageAuthServiceImpl(SysManagePwdMapper mapper, PasswordEncoder passwordEncoder, AppProperties props) {
        this.mapper = mapper;
        this.passwordEncoder = passwordEncoder;
        this.props = props;
    }

    private String key(LoginUser user) {
        if (user == null) {
            return null;
        }
        return user.getToken() != null ? user.getToken() : "u:" + user.getId();
    }

    @Override
    public boolean isVerified(LoginUser user) {
        String k = key(user);
        if (k == null) {
            return false;
        }
        LocalDateTime exp = sessions.get(k);
        if (exp == null) {
            return false;
        }
        if (exp.isBefore(LocalDateTime.now())) {
            sessions.remove(k);
            return false;
        }
        return true;
    }

    @Override
    public LocalDateTime expireAt(LoginUser user) {
        String k = key(user);
        LocalDateTime exp = k == null ? null : sessions.get(k);
        return exp != null && exp.isAfter(LocalDateTime.now()) ? exp : null;
    }

    @Override
    public LocalDateTime verify(LoginUser user, String password) {
        SysManagePwd row = mapper.selectById(ROW_ID);
        if (row == null) {
            throw new BizException(ErrorCode.MANAGE_PWD_WRONG, "管理密码尚未初始化");
        }
        LocalDateTime now = LocalDateTime.now();
        if (row.getLockUntil() != null && row.getLockUntil().isAfter(now)) {
            throw new BizException(ErrorCode.MANAGE_PWD_LOCKED, "管理密码已锁定，请稍后再试")
                    .with("lockUntil", row.getLockUntil().toString());
        }
        if (password == null || password.isEmpty()) {
            throw new BizException(ErrorCode.MANAGE_PWD_WRONG, "请输入管理密码");
        }
        if (!passwordEncoder.matches(password, row.getPasswordHash())) {
            int fail = (row.getFailCount() == null ? 0 : row.getFailCount()) + 1;
            int maxFail = props.getManagePassword().getMaxFail();
            if (fail >= maxFail) {
                row.setFailCount(0);
                row.setLockUntil(now.plusMinutes(props.getManagePassword().getLockMinutes()));
            } else {
                row.setFailCount(fail);
            }
            row.setUpdatedAt(now);
            mapper.updateById(row);
            if (row.getLockUntil() != null) {
                log.warn("管理密码连续错误 {} 次，锁定至 {}", maxFail, row.getLockUntil());
                throw new BizException(ErrorCode.MANAGE_PWD_LOCKED, "密码错误次数过多，已锁定 "
                        + props.getManagePassword().getLockMinutes() + " 分钟")
                        .with("lockUntil", row.getLockUntil().toString());
            }
            throw new BizException(ErrorCode.MANAGE_PWD_WRONG,
                    "管理密码错误，还可尝试 " + (maxFail - fail) + " 次");
        }
        row.setFailCount(0);
        row.setLockUntil(null);
        row.setUpdatedAt(now);
        mapper.updateById(row);
        LocalDateTime exp = now.plusMinutes(props.getManagePassword().getSessionMinutes());
        String k = key(user);
        if (k != null) {
            sessions.put(k, exp);
        }
        return exp;
    }

    @Override
    public void clear(LoginUser user) {
        String k = key(user);
        if (k != null) {
            sessions.remove(k);
        }
    }
}
