package com.chua.starter.logger.server;

import com.chua.common.support.apm.OtnlEngine;
import com.chua.common.support.apm.model.OtnlTrace;
import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.spi.ServiceProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Logger 的可选 Span 查询入口；只消费底层引擎 SPI，不装任何实现也能检索日志。 */
@Slf4j
@RestController
@RequestMapping("/v2/logger/trace")
public class LoggerSpanController {

    /** 只枚举已安装实现与声明的能力，不探活后端、不选择默认引擎。 */
    @GetMapping("/providers")
    public ReturnResult<List<String>> providers() {
        return ReturnResult.list(engines().stream().map(OtnlEngine::name).distinct().sorted().toList());
    }

    /** traceId 必须是所选引擎签发的 ID，不将 Logger 的关联 ID 当成后端 traceId。 */
    @GetMapping("/spans")
    public ReturnResult<SpanResult> spans(@RequestParam("provider") String provider,
                                         @RequestParam("traceId") String traceId) {
        if (provider.isBlank() || provider.length() > 128 || traceId.isBlank() || traceId.length() > 1024) {
            return ReturnResult.ok(new SpanResult(false, "请选择引擎并填写有效的后端 Trace ID", null));
        }
        List<OtnlEngine> matches = engines().stream()
                .filter(engine -> provider.equalsIgnoreCase(engine.name())).toList();
        if (matches.size() > 1) {
            return ReturnResult.ok(new SpanResult(false, "链路 SPI 名称不唯一，请先卸载重复实现；日志视图仍可使用", null));
        }
        for (OtnlEngine engine : matches) {
            try {
                var status = engine.status();
                if (status == null || !status.available()) {
                    return ReturnResult.ok(new SpanResult(false, "链路实现未启用或后端不可用；日志视图仍可使用", null));
                }
                OtnlTrace trace = engine.trace(traceId.trim());
                return ReturnResult.ok(new SpanResult(true,
                        trace == null ? "未查到 Span：链路未采样、已过保留期或后端不可用；日志视图仍可使用" : "", trace));
            } catch (Exception | LinkageError e) {
                log.debug("[Logger] Span 查询失败 provider={}: {}", provider, e.getMessage());
                return ReturnResult.ok(new SpanResult(false, "链路后端暂不可用；日志视图仍可使用", null));
            }
        }
        return ReturnResult.ok(new SpanResult(false, "所选链路 SPI 未安装或已卸载；日志视图仍可使用", null));
    }

    private List<OtnlEngine> engines() {
        List<OtnlEngine> result = new ArrayList<>();
        try {
            ServiceProvider<OtnlEngine> providers = ServiceProvider.of(OtnlEngine.class);
            for (String name : providers.getExtensions()) {
                try {
                    OtnlEngine engine = providers.getExtension(name);
                    // 按名查询未命中可能回落默认实现，必须核对真实名称。
                    String engineName = engine == null ? null : engine.name();
                    if (engineName != null && name != null && name.equalsIgnoreCase(engineName)
                            && engine.supports(OtnlEngine.CAP_TRACES)) {
                        result.add(engine);
                    }
                } catch (Exception | LinkageError e) {
                    log.debug("[Logger] 忽略不可加载的链路 SPI {}: {}", name, e.getMessage());
                }
            }
        } catch (Exception | LinkageError e) {
            log.debug("[Logger] 链路 SPI 不可用: {}", e.getMessage());
        }
        result.sort(Comparator.comparing(OtnlEngine::name, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    /** available 表示实现可调用，不代表后端探活或采样链路必定存在。 */
    public record SpanResult(boolean available, String message, OtnlTrace trace) {
    }
}
