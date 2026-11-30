package com.chua.starter.logger.server;

import com.chua.common.support.apm.MethodDiagnosticProvider;
import com.chua.common.support.lang.code.ReturnResult;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

/** 可选诊断 SPI 适配；只消费公共契约，不触达 server 的实现或表。 */
@Slf4j
@RestController
@RequestMapping("/v2/logger/trace/diagnostics")
public class LoggerDiagnosticController {
    private final ObjectProvider<MethodDiagnosticProvider> providers;
    private final LoggerIdentityProvider identities;

    public LoggerDiagnosticController(ObjectProvider<MethodDiagnosticProvider> providers, LoggerIdentityProvider identities) {
        this.providers = providers;
        this.identities = identities;
    }

    /** 缺少鉴权或未安装实现均不影响 Logger 装配。 */
    @GetMapping
    public ReturnResult<List<String>> providers() {
        if (!isAdmin()) {
            return ReturnResult.list(List.of());
        }
        try {
            return ReturnResult.list(providers.orderedStream()
                    .map(MethodDiagnosticProvider::name)
                    .filter(name -> name != null && !name.isBlank())
                    .distinct().sorted().toList());
        } catch (Exception | LinkageError e) {
            log.debug("[Logger] 诊断 SPI 目录不可用: {}", e.getMessage());
            return ReturnResult.list(List.of());
        }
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
        List<MethodDiagnosticProvider> matches;
        try {
            matches = providers.orderedStream()
                    .filter(provider -> name.equalsIgnoreCase(provider.name())).toList();
        } catch (Exception | LinkageError e) {
            log.debug("[Logger] 诊断 SPI 不可用: {}", e.getMessage());
            return ReturnResult.ok(new MethodDiagnosticProvider.Result(false, "诊断 SPI 不可用或已卸载", ""));
        }
        if (matches.size() != 1) {
            return ReturnResult.ok(new MethodDiagnosticProvider.Result(false, "诊断 SPI 未安装、已卸载或名称不唯一", ""));
        }
        try {
            return ReturnResult.ok(matches.getFirst().diagnose(request));
        } catch (ResponseStatusException e) {
            // 权限/参数错误保持真实 HTTP 语义，不伪装成成功。
            throw e;
        } catch (Exception | LinkageError e) {
            log.warn("[Logger] 诊断执行异常 provider={}: {}", name, e.getMessage());
            return ReturnResult.ok(new MethodDiagnosticProvider.Result(false, "诊断执行异常，请检查目标主机与服务日志", ""));
        }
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
