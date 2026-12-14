package com.company.pm.boot.config;

import com.company.pm.common.annotation.PublicApi;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.security.PermissionCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 权限目录自检：**启动时把每个接口都过一遍**，不通过就不让服务起来。
 *
 * <p>要解决的问题很具体：以前接口漏标 {@code @RequirePermission} 是**静默**的 ——
 * 代码跑得好好的，只是任何人登录后都能调。2026-12 盘出 18 个这种接口，
 * 其中 5 个是模块字典、2 个是选人下拉，还有几个是历史遗留。
 * 靠人 review 记不住，靠文档也守不住，只能让机器在启动时拦住。
 *
 * <p>三条规则：
 * <ol>
 *   <li>每个接口必须有 {@code @RequirePermission}，或显式 {@code @PublicApi(reason="...")}；</li>
 *   <li>注解里的 {@code module} 必须在 {@link PermissionCatalog} 里登记过（防手写错别字、防没登记的模块）；</li>
 *   <li>{@code action} 必须是该模块/子模块允许的动作（防 {@code action="create"} 这种把业务动作当权限用的写法）。</li>
 * </ol>
 *
 * <p>{@code app.security.strict-permission=false} 可降级为只打 ERROR 不拦启动，
 * 仅在紧急排障时用；默认必须严格。
 */
@Component
public class PermissionCatalogCheck implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PermissionCatalogCheck.class);

    private final RequestMappingHandlerMapping handlerMapping;

    /** 严格模式：不通过就启动失败。关掉只记日志，用来临时排障 */
    @Value("${app.security.strict-permission:true}")
    private boolean strict;

    public PermissionCatalogCheck(RequestMappingHandlerMapping handlerMapping) {
        this.handlerMapping = handlerMapping;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<String> missing = new ArrayList<>();
        List<String> unknownCode = new ArrayList<>();
        List<String> unknownAction = new ArrayList<>();
        List<String> exempt = new ArrayList<>();
        int checked = 0;

        for (Map.Entry<org.springframework.web.servlet.mvc.method.RequestMappingInfo, HandlerMethod> e
                : handlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod hm = e.getValue();
            Class<?> bean = hm.getBeanType();
            if (!AnnotatedElementUtils.hasAnnotation(bean, RestController.class)
                    && !AnnotatedElementUtils.hasAnnotation(bean, Controller.class)) {
                continue;
            }
            // 只管本项目自己的接口：Spring Boot 自带的 BasicErrorController 等
            // 不该被要求声明业务权限（第一次跑就误报了 4 个 /error 处理器）。
            if (!bean.getPackageName().startsWith("com.company.pm")) {
                continue;
            }
            checked++;
            String where = bean.getSimpleName() + "#" + hm.getMethod().getName();

            RequirePermission rp = AnnotatedElementUtils.findMergedAnnotation(hm.getMethod(), RequirePermission.class);
            if (rp == null) {
                rp = AnnotatedElementUtils.findMergedAnnotation(bean, RequirePermission.class);
            }
            PublicApi pub = AnnotatedElementUtils.findMergedAnnotation(hm.getMethod(), PublicApi.class);
            if (pub == null) {
                pub = AnnotatedElementUtils.findMergedAnnotation(bean, PublicApi.class);
            }

            if (rp == null) {
                if (pub != null) {
                    exempt.add(where + " — " + pub.reason());
                } else {
                    missing.add(where + "  " + e.getKey());
                }
                continue;
            }
            if (!PermissionCatalog.isValidCode(rp.module())) {
                unknownCode.add(where + " → module=\"" + rp.module() + "\" 未在 PermissionCatalog 登记");
            } else if (!PermissionCatalog.allows(rp.module(), rp.action())) {
                unknownAction.add(where + " → " + rp.module() + ":" + rp.action() + " 动作未登记");
            }
        }

        exempt.forEach(x -> log.info("[权限豁免] {}", x));

        if (missing.isEmpty() && unknownCode.isEmpty() && unknownAction.isEmpty()) {
            log.info("权限目录自检通过：{} 个接口，{} 个显式豁免，{} 个模块 / {} 个权限码",
                    checked, exempt.size(), PermissionCatalog.modules().size(), PermissionCatalog.codes().size());
            return;
        }

        StringBuilder sb = new StringBuilder("权限目录自检未通过：\n");
        report(sb, "没有声明权限也没有 @PublicApi（任何人登录即可调用）", missing);
        report(sb, "权限码没在 PermissionCatalog 登记", unknownCode);
        report(sb, "动作没在 PermissionCatalog 登记", unknownAction);
        sb.append("  修法：业务接口加 @RequirePermission(module = \"<模块>.<子模块>\", action = ...)；")
          .append("确实不需要权限的加 @PublicApi(reason = \"...\")。\n");

        if (strict) {
            throw new IllegalStateException(sb.toString());
        }
        log.error(sb.toString());
    }

    private void report(StringBuilder sb, String title, List<String> items) {
        if (items.isEmpty()) {
            return;
        }
        sb.append("  · ").append(title).append("（").append(items.size()).append("）\n");
        for (String it : items) {
            sb.append("      ").append(it).append('\n');
        }
    }
}
