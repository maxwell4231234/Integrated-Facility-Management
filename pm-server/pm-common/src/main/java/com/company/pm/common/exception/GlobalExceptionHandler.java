package com.company.pm.common.exception;

import com.company.pm.common.api.ErrorCode;
import com.company.pm.common.api.R;
import com.company.pm.common.base.RowGuard;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLException;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BizException.class)
    public R<Object> handleBiz(BizException e, HttpServletRequest req) {
        log.warn("业务异常 {} {} -> [{}] {}", req.getMethod(), req.getRequestURI(), e.getCode(), e.getMessage());
        R<Object> r = R.fail(e.getCode(), e.getMessage());
        if (!e.getExtra().isEmpty()) {
            r.setData(e.getExtra());
        }
        return r;
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public R<Object> handleValid(BindException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining("；"));
        return R.fail(ErrorCode.PARAM_INVALID, msg.isEmpty() ? "参数校验失败" : msg);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public R<Object> handleMissing(MissingServletRequestParameterException e) {
        return R.fail(ErrorCode.PARAM_INVALID, "缺少参数：" + e.getParameterName());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public R<Object> handleUnreadable(HttpMessageNotReadableException e) {
        return R.fail(ErrorCode.PARAM_INVALID, "请求体格式错误");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public R<Object> handleUploadSize(MaxUploadSizeExceededException e) {
        return R.fail(ErrorCode.PARAM_INVALID, "上传文件超过大小限制");
    }

    /**
     * 静态资源/接口地址不存在：返回业务码 1008，同时把 HTTP 状态置 404。
     * 之前落到兜底分支会变成 1999「服务器内部错误」，监控里全是假告警，前端也分不清是缺文件还是服务崩了。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<R<Object>> handleNoResource(NoResourceFoundException e, HttpServletRequest req) {
        log.debug("资源不存在 {} {}", req.getMethod(), req.getRequestURI());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(R.fail(ErrorCode.NOT_FOUND, "资源不存在"));
    }

    /** 唯一键冲突（含并发撞键）：统一 1009 友好提示，不回显 SQL/表名 */
    @ExceptionHandler(DuplicateKeyException.class)
    public R<Object> handleDuplicate(DuplicateKeyException e, HttpServletRequest req) {
        log.warn("唯一键冲突 {} {} -> {}", req.getMethod(), req.getRequestURI(),
                e.getMostSpecificCause() == null ? e.getMessage() : e.getMostSpecificCause().getMessage());
        return R.fail(ErrorCode.CONFLICT, "数据已存在或正在被修改，请刷新后重试");
    }

    /**
     * 乐观锁并发冲突：H2 在 {@code UPDATE ... WHERE version=?} 更新 0 行时由 RowGuard 抛 1009；
     * 但 MariaDB/InnoDB 在同一行被另一事务先改过时，会对后写事务直接抛 1020
     * （Record has changed since last read in table ...），MyBatis 包装成 UncategorizedSQLException。
     * 这类冲突（含死锁 1213、序列化失败 40001）属于「刷一下重试」而非服务故障，统一转 1009。
     */
    static boolean isConcurrencyConflict(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException se) {
                int code = se.getErrorCode();
                if (code == 1020 || code == 1213) {
                    return true;
                }
                if ("40001".equals(se.getSQLState())) {
                    return true;
                }
                String msg = se.getMessage();
                if (msg != null) {
                    String low = msg.toLowerCase();
                    if (low.contains("record has changed since last read") || low.contains("deadlock found")) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @ExceptionHandler(Exception.class)
    public R<Object> handleOther(Exception e, HttpServletRequest req) {
        if (isConcurrencyConflict(e)) {
            Throwable root = e;
            while (root.getCause() != null && root.getCause() != root) {
                root = root.getCause();
            }
            log.warn("并发写冲突 {} {} -> {}", req.getMethod(), req.getRequestURI(), root.getMessage());
            return R.fail(ErrorCode.CONFLICT, RowGuard.DEFAULT_MSG);
        }
        log.error("未捕获异常 {} {}", req.getMethod(), req.getRequestURI(), e);
        return R.fail(ErrorCode.INTERNAL_ERROR, "服务器内部错误：" + e.getMessage());
    }
}
