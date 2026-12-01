package com.chua.starter.logger.server;

import com.chua.common.support.apm.MethodDiagnosticProvider;
import com.chua.common.support.lang.code.ReturnResult;
import org.springframework.beans.factory.BeanFactoryUtils;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** 可选诊断 SPI 适配；只消费公共契约，不触达 server 的实现或表。 */
@Slf4j
@RestController
@RequestMapping("/v2/logger/trace/diagnostics")
public class LoggerDiagnosticController {
    private final ListableBeanFactory beanFactory;
    private final LoggerIdentityProvider identities;

    public LoggerDiagnosticController(ListableBeanFactory beanFactory, LoggerIdentityProvider identities) {
        this.beanFactory = beanFactory;
        this.identities = identities;
    }

    /** 缺少鉴权或未安装实现均不影响 Logger 装配。 */
    @GetMapping
    public ReturnResult<List<String>> providers() {
        if (!isAdmin()) {
            return ReturnResult.list(List.of());
        }
        var names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        resolveProviders().forEach(provider -> names.add(provider.name()));
        return ReturnResult.list(List.copyOf(names));
    }

    @PostMapping
    public ReturnResult<MethodDiagnosticProvider.Result> diagnose(@RequestParam("provider") String name,
                                                                 @RequestBody MethodDiagnosticProvider.Request request) {
        if (!isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "方法诊断仅允许已认证管理员执行");
        }
        if (name == null || name.isBlank() || name.length() > 128) {
            return ReturnResult.ok(new MethodDiagnosticProvider.Result(false, "请指定有效的诊断实现名", ""));
        }
        List<NamedProvider> matches = resolveProviders().stream()
                .filter(provider -> name.equalsIgnoreCase(provider.name())).toList();
        if (matches.size() != 1) {
            return ReturnResult.ok(new MethodDiagnosticProvider.Result(false, "诊断 SPI 未安装、已卸载或名称不唯一", ""));
        }
        try {
            var result = matches.getFirst().provider().diagnose(request);
            return ReturnResult.ok(result != null ? result
                    : new MethodDiagnosticProvider.Result(false, "诊断实现返回空结果，请检查服务日志", ""));
        } catch (ResponseStatusException e) {
            // 权限/参数错误保持真实 HTTP 语义，不伪装成成功。
            throw e;
        } catch (Exception | LinkageError e) {
            log.warn("[Logger] 诊断执行异常 provider={}: {}", name, e.getMessage());
            return ReturnResult.ok(new MethodDiagnosticProvider.Result(false, "诊断执行异常，请检查目标主机与服务日志", ""));
        }
    }

    /** 先枚举名称再逐个解析，避免排序流提前实例化全部 Bean，放大单个实现的故障。 */
    private List<NamedProvider> resolveProviders() {
        String[] beanNames;
        try {
            beanNames = BeanFactoryUtils.beanNamesForTypeIncludingAncestors(
                    beanFactory, MethodDiagnosticProvider.class, true, false);
        } catch (Exception | LinkageError e) {
            log.debug("[Logger] 诊断 SPI 目录不可用: {}", e.getMessage());
            return List.of();
        }
        var result = new ArrayList<NamedProvider>();
        for (String beanName : beanNames) {
            try {
                MethodDiagnosticProvider provider = beanFactory.getBean(beanName, MethodDiagnosticProvider.class);
                String name = provider.name();
                if (name != null && !name.isBlank()) result.add(new NamedProvider(name, provider));
            } catch (Exception | LinkageError e) {
                log.debug("[Logger] 跳过不可用诊断 SPI bean={}: {}", beanName, e.getMessage());
            }
        }
        return result;
    }

    private record NamedProvider(String name, MethodDiagnosticProvider provider) {
    }

    private boolean isAdmin() {
        try {
            LoggerIdentityProvider.Identity identity = identities.currentIdentity();
            return identity != null && identity.userId() != null && !identity.userId().isBlank() && identity.admin();
        } catch (Exception | LinkageError e) {
            log.debug("[Logger] 管理员身份解析失败: {}", e.getMessage());
            return false;
        }
    }
}
