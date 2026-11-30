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

import java.util.List;

/** 可选诊断 SPI 适配；只消费公共契约，不触达 server 的实现或表。 */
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
        return ReturnResult.list(isAdmin() ? providers.orderedStream().map(MethodDiagnosticProvider::name).distinct().sorted().toList() : List.of());
    }

    @PostMapping
    public ReturnResult<MethodDiagnosticProvider.Result> diagnose(@RequestParam("provider") String name,
                                                                 @RequestBody MethodDiagnosticProvider.Request request) {
        if (!isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "方法诊断仅允许已认证管理员执行");
        }
        List<MethodDiagnosticProvider> matches = providers.orderedStream()
                .filter(provider -> name.equalsIgnoreCase(provider.name())).toList();
        if (matches.size() != 1) {
            return ReturnResult.ok(new MethodDiagnosticProvider.Result(false, "诊断 SPI 未安装、已卸载或名称不唯一", ""));
        }
        return ReturnResult.ok(matches.getFirst().diagnose(request));
    }

    private boolean isAdmin() {
        LoggerIdentityProvider.Identity identity = identities.currentIdentity();
        return identity != null && identity.userId() != null && !identity.userId().isBlank() && identity.admin();
    }
}
