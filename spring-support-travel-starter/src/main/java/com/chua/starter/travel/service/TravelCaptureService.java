package com.chua.starter.travel.service;

import com.chua.common.support.spi.ServiceProvider;
import com.chua.travel.spi.CaptureConfig;
import com.chua.travel.spi.ChangeCapture;
import com.chua.travel.spi.DataSourceAwareCapture;
import com.chua.travel.spi.TimeRawEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 变更捕获编排：按 SPI 名启动/停止捕获，并把记录写入时间回溯引擎。
 *
 * <p>捕获实例是**有状态**的，一律 `getNewExtension` 新建；同一名字同时只允许一个运行实例。
 * 本服务只做启停与状态汇总，不做权限判定（端点由宿主网关或后续注解治理）。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
public class TravelCaptureService {

    /**
     * 日志。
     */
    private static final Logger log = LoggerFactory.getLogger(TravelCaptureService.class);

    private final TimeRawEngine engine;

    private final DataSource dataSource;

    private final Map<String, Running> running = new ConcurrentHashMap<>();

    /**
     * 构造。
     *
     * @param engine     时间回溯引擎（非空）
     * @param dataSource 宿主数据源（可为 null，jdbc-diff 将要求显式连接串）
     */
    public TravelCaptureService(TimeRawEngine engine, DataSource dataSource) {
        this.engine = engine;
        this.dataSource = dataSource;
    }

    /**
     * 可用捕获实现清单（含运行状态）。
     *
     * @return 清单
     */
    public List<Map<String, Object>> available() {
        List<Map<String, Object>> out = new ArrayList<>();
        try {
            for (String alias : ServiceProvider.of(ChangeCapture.class).getExtensions()) {
                ChangeCapture capture;
                try {
                    capture = ServiceProvider.of(ChangeCapture.class).getNewExtension(alias);
                } catch (Throwable t) {
                    continue;
                }
                if (capture == null) {
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("name", capture.name());
                row.put("available", capture.available());
                row.put("running", running.containsKey(capture.name()));
                out.add(row);
            }
        } catch (Throwable t) {
            log.warn("[travel] 扫描 ChangeCapture 扩展失败: {}", t.getMessage());
        }
        return out;
    }

    /**
     * 启动捕获。
     *
     * @param name    捕获实现名（cdc / jdbc-diff）
     * @param request 捕获配置
     * @return 运行状态
     */
    public Map<String, Object> start(String name, CaptureRequest request) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("捕获实现名不能为空");
        }
        if (request == null) {
            throw new IllegalArgumentException("捕获配置不能为空");
        }
        if (running.containsKey(name)) {
            throw new IllegalStateException("捕获已在运行: " + name);
        }
        ChangeCapture capture = ServiceProvider.of(ChangeCapture.class).getNewExtension(name);
        if (capture == null) {
            throw new IllegalArgumentException("未找到捕获实现: " + name
                    + "（travel-starter 已内置 cdc / jdbc-diff）");
        }
        if (capture instanceof DataSourceAwareCapture aware && dataSource != null) {
            aware.withDataSource(dataSource);
        }
        CaptureConfig config = request.toConfig();
        try {
            capture.start(config, record -> engine.append(record));
        } catch (Exception e) {
            capture.stop();
            throw new IllegalStateException("捕获启动失败: " + e.getMessage(), e);
        }
        running.put(name, new Running(capture, System.currentTimeMillis()));
        log.info("[travel] 捕获已启动: {}（表 {}，连接 {}）", name, config.tables().size(), config.jdbcUrl());
        return statusOf(name);
    }

    /**
     * 停止捕获（幂等）。
     *
     * @param name 捕获实现名
     * @return 停止后的状态
     */
    public Map<String, Object> stop(String name) {
        Running current = name == null ? null : running.remove(name);
        if (current != null) {
            current.capture().stop();
            log.info("[travel] 捕获已停止: {}", name);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", name);
        out.put("running", false);
        out.put("position", current == null ? "" : current.capture().position());
        return out;
    }

    /**
     * 全部运行实例状态。
     *
     * @return 状态列表
     */
    public List<Map<String, Object>> status() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String name : running.keySet()) {
            out.add(statusOf(name));
        }
        return out;
    }

    /**
     * 停止全部捕获（宿主关闭时调用）。
     */
    public void stopAll() {
        for (String name : List.copyOf(running.keySet())) {
            stop(name);
        }
    }

    /**
     * 单个运行实例状态。
     *
     * @param name 捕获名
     * @return 状态
     */
    private Map<String, Object> statusOf(String name) {
        Running current = running.get(name);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", name);
        out.put("running", current != null);
        out.put("position", current == null ? "" : current.capture().position());
        out.put("startedAt", current == null ? 0L : current.startedAt());
        return out;
    }

    /**
     * 运行实例。
     *
     * @param capture   捕获实现
     * @param startedAt 启动时刻
     */
    private record Running(ChangeCapture capture, long startedAt) {
    }
}
