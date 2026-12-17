package com.chua.starter.travel.controller;

import com.chua.starter.travel.service.CaptureRequest;
import com.chua.starter.travel.service.TravelCaptureService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 变更捕获端点：{@code /v2/travel/captures/**}（列表、启动、停止、状态）。
 *
 * <p>启动/停止是特权操作，当前未加 {@code @Permission}，由宿主网关鉴权或后续补注解；
 * 未装配捕获实现时列表为空，启动请求以「未找到捕获实现」明确失败。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@RestController
@RequestMapping("/v2/travel/captures")
public class TravelCaptureController {

    private final TravelCaptureService service;

    /**
     * 构造。
     *
     * @param service 捕获编排
     */
    public TravelCaptureController(TravelCaptureService service) {
        this.service = service;
    }

    /**
     * 可用捕获实现（含运行状态）。
     *
     * @return 清单
     */
    @GetMapping
    public List<Map<String, Object>> available() {
        return service.available();
    }

    /**
     * 运行中实例的状态。
     *
     * @return 状态列表
     */
    @GetMapping("/status")
    public List<Map<String, Object>> status() {
        return service.status();
    }

    /**
     * 启动捕获。
     *
     * @param name    捕获实现名
     * @param request 配置
     * @return 状态
     */
    @PostMapping("/{name}/start")
    public Map<String, Object> start(@PathVariable("name") String name,
                                     @RequestBody CaptureRequest request) {
        return service.start(name, request);
    }

    /**
     * 停止捕获（幂等）。
     *
     * @param name 捕获实现名
     * @return 状态
     */
    @PostMapping("/{name}/stop")
    public Map<String, Object> stop(@PathVariable("name") String name) {
        return service.stop(name);
    }
}
