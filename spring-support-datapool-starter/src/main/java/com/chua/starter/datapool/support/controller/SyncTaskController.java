package com.chua.starter.datapool.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.datapool.support.datasync.SyncWriteMode;
import com.chua.starter.datapool.support.entity.MsSyncTask;
import com.chua.starter.datapool.support.model.SyncColumnVO;
import com.chua.starter.datapool.support.model.SyncPreviewVO;
import com.chua.starter.datapool.support.model.SyncRunLogStatsVO;
import com.chua.starter.datapool.support.model.SyncRunLogTrendVO;
import com.chua.starter.datapool.support.model.SyncTaskRunLogDetailVO;
import com.chua.starter.datapool.support.model.SyncTaskRunLogItemVO;
import com.chua.starter.datapool.support.model.SyncTaskRunLogVO;
import com.chua.starter.datapool.support.model.SyncTaskRunVO;
import com.chua.starter.datapool.support.model.dto.SyncPreviewDTO;
import com.chua.starter.datapool.support.model.dto.SyncTaskDTO;
import com.chua.starter.datapool.support.entity.MsDatasource;
import com.chua.starter.datapool.support.mapper.MsDatasourceMapper;
import com.chua.starter.datapool.support.service.DatasourceService;
import com.chua.starter.datapool.support.service.SyncTaskService;
import com.chua.starter.datapool.support.spi.cdc.CdcCapability;
import com.chua.starter.datapool.support.spi.cdc.CdcCapabilityRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据同步任务 REST 接口。
 *
 * <p>任务描述「从哪个 jdbc 数据源按什么 SQL 读、怎么写进哪个 jdbc 数据源的哪张表」，
 * 数据面复用本仓 datasync 引擎。执行类操作返回的是**执行结果**而不是抛异常：
 * 「同步失败」是业务结果，界面需要看到读了几行、失败在哪一步。</p>
 *
 * @author CH
 * @since 4.0.0.43
 */
@Slf4j
@Tag(name = "监控管理", description = "数据同步任务")
@RestController
@RequestMapping("/ms/monitor/datasync")
@RequiredArgsConstructor
public class SyncTaskController {

    /**
     * 数据同步任务服务
     */
    private final SyncTaskService syncTaskService;

    /**
     * CDC 能力探测路由：按数据源类型选第一个接管的探测实现
     */
    private final CdcCapabilityRegistry cdcCapabilityRegistry;

    /**
     * 数据源台账 Mapper：读取待探测的数据源记录
     */
    private final MsDatasourceMapper datasourceMapper;

    /**
     * 数据源服务：复用其连接能力，不自行拼装 JDBC URL
     */
    private final DatasourceService datasourceService;

    /**
     * 列出全部同步任务。
     *
     * @return 任务列表
     */
    @Operation(summary = "同步任务列表")
    @GetMapping("/tasks")
    public ReturnResult<List<MsSyncTask>> list() {
        return syncTaskService.list();
    }

    /**
     * 查询单个同步任务。
     *
     * @param id 任务 ID
     * @return 任务详情
     */
    @Operation(summary = "同步任务详情")
    @GetMapping("/tasks/{id}")
    public ReturnResult<MsSyncTask> get(@PathVariable Long id) {
        return syncTaskService.get(id);
    }

    /**
     * 新建同步任务。
     *
     * @param request 任务入参
     * @return 新建后的任务
     */
    @Operation(summary = "新建同步任务")
    @PostMapping("/tasks")
    public ReturnResult<MsSyncTask> create(@RequestBody SyncTaskDTO request) {
        return syncTaskService.create(request);
    }

    /**
     * 修改同步任务。
     *
     * @param id      任务 ID
     * @param request 任务入参
     * @return 修改后的任务
     */
    @Operation(summary = "修改同步任务")
    @PutMapping("/tasks/{id}")
    public ReturnResult<MsSyncTask> update(@PathVariable Long id, @RequestBody SyncTaskDTO request) {
        return syncTaskService.update(id, request);
    }

    /**
     * 删除同步任务。
     *
     * @param id 任务 ID
     * @return 是否删除成功
     */
    @Operation(summary = "删除同步任务")
    @DeleteMapping("/tasks/{id}")
    public ReturnResult<Boolean> delete(@PathVariable Long id) {
        return syncTaskService.delete(id);
    }

    /**
     * 立即执行一次同步。
     *
     * @param id 任务 ID
     * @return 本次执行结果
     */
    @Operation(summary = "立即执行一次同步")
    @PostMapping("/tasks/{id}/run")
    public ReturnResult<SyncTaskRunVO> runOnce(@PathVariable Long id) {
        return syncTaskService.runOnce(id);
    }

    /**
     * 查询任务的执行调试日志。
     *
     * @param id 任务 ID
     * @return 日志列表（进行中执行在最前，其后已完成执行新在前）
     */
    @Operation(summary = "查询同步执行调试日志")
    @GetMapping("/tasks/{id}/logs")
    public ReturnResult<List<SyncTaskRunLogVO>> runLogs(@PathVariable Long id) {
        return syncTaskService.runLogs(id);
    }

    /**
     * 分页查询全部任务的执行日志记录（「同步日志」菜单页的全局列表）。
     *
     * @param page    页码（从 1 开始）
     * @param size    每页条数
     * @param taskId  任务 ID 过滤（可选）
     * @param status  执行状态过滤 SUCCESS/FAILED（可选）
     * @param trigger 触发方式过滤 MANUAL/SCHEDULED/REALTIME（可选）
     * @param keyword 过程日志正文关键词过滤（可选，LIKE 匹配）
     * @return 分页记录（新在前，不带过程行；点开单条取详情）
     */
    @Operation(summary = "分页查询全部同步执行日志记录")
    @GetMapping("/logs")
    public ReturnResult<com.baomidou.mybatisplus.core.metadata.IPage<SyncTaskRunLogItemVO>> runLogPage(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) Long taskId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String trigger,
            @RequestParam(required = false) String keyword) {
        return syncTaskService.runLogPage(page, size, taskId, status, trigger, keyword);
    }

    /**
     * 查询单条执行日志的详情（记录 + 完整过程行）。
     *
     * @param logId 日志主键
     * @return 详情
     */
    @Operation(summary = "查询单条同步执行日志详情")
    @GetMapping("/logs/{logId}")
    public ReturnResult<SyncTaskRunLogDetailVO> runLogDetail(@PathVariable Long logId) {
        return syncTaskService.runLogDetail(logId);
    }

    /**
     * 查询同步执行日志的健康度总览（「同步日志」页顶部统计卡 + 24h 趋势 + 失败归类）。
     *
     * @return 统计总览
     */
    @Operation(summary = "查询同步执行日志健康度总览")
    @GetMapping("/logs/stats")
    public ReturnResult<SyncRunLogStatsVO> runLogStats() {
        return syncTaskService.runLogStats();
    }

    /**
     * 查询单个任务的执行耗时趋势（最近 {@code limit} 次落盘执行，升序）。
     *
     * @param taskId 任务 ID
     * @param limit  最多返回点数（1~100，默认 30）
     * @return 耗时序列
     */
    @Operation(summary = "查询任务执行耗时趋势")
    @GetMapping("/logs/trend")
    public ReturnResult<SyncRunLogTrendVO> runLogTrend(
            @RequestParam Long taskId,
            @RequestParam(required = false) Integer limit) {
        return syncTaskService.runLogTrend(taskId, limit);
    }

    /**
     * 从某条执行日志重跑对应任务（「失败一键重跑」）。
     *
     * @param logId 日志主键
     * @return 本次执行结果
     */
    @Operation(summary = "从执行日志重跑任务")
    @PostMapping("/logs/{logId}/rerun")
    public ReturnResult<SyncTaskRunVO> rerunFromLog(@PathVariable Long logId) {
        return syncTaskService.rerunFromLog(logId);
    }

    /**
     * 启用任务的定时调度。
     *
     * @param id 任务 ID
     * @return 是否更新成功
     */
    @Operation(summary = "启用同步任务定时")
    @PostMapping("/tasks/{id}/enable")
    public ReturnResult<Boolean> enable(@PathVariable Long id) {
        return syncTaskService.setEnabled(id, true);
    }

    /**
     * 停用任务的定时调度。
     *
     * @param id 任务 ID
     * @return 是否更新成功
     */
    @Operation(summary = "停用同步任务定时")
    @PostMapping("/tasks/{id}/disable")
    public ReturnResult<Boolean> disable(@PathVariable Long id) {
        return syncTaskService.setEnabled(id, false);
    }

    /**
     * 预览字段映射。
     *
     * @param request 预览入参
     * @return 预览结果
     */
    @Operation(summary = "预览字段映射")
    @PostMapping("/preview")
    public ReturnResult<SyncPreviewVO> preview(@RequestBody SyncPreviewDTO request) {
        return syncTaskService.preview(request);
    }

    /**
     * 校验源 SQL / 源文件能否真正读出列。
     *
     * <p>向导第①步「下一步」前调用：目标表还没填也能判定源侧是否可用，
     * 不让用户在源表不存在时一路配到第②步才被一句「预览失败」打回。</p>
     *
     * @param request 源侧入参
     * @return 源列；不可用时返回错误文案
     */
    @Operation(summary = "校验源可读性")
    @PostMapping("/validate-source")
    public ReturnResult<List<SyncColumnVO>> validateSource(@RequestBody SyncPreviewDTO request) {
        return syncTaskService.validateSource(request);
    }

    /**
     * 列出可用的写入模式。
     *
     * @return 写入模式列表（编码 + 中文说明）
     */
    @Operation(summary = "写入模式字典")
    @GetMapping("/write-modes")
    public ReturnResult<List<Map<String, String>>> writeModes() {
        List<Map<String, String>> modes = new ArrayList<>();
        for (SyncWriteMode mode : SyncWriteMode.values()) {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("code", mode.code());
            item.put("label", mode.label());
            modes.add(item);
        }
        return ReturnResult.ok(modes);
    }

    /**
     * 探测指定数据源当前是否支持 CDC（变更数据捕获）。
     *
     * <p>向导选择「CDC」模式前先调本接口：通过则允许切换，不通过则把缺口与修复建议
     * 直接展示给用户，避免选了模式到最后一步才失败。探测本身只读，不建立复制连接。</p>
     *
     * @param datasourceId 数据源 ID
     * @return 探测结果（是否可用、原因、修复建议与逐项检查明细）
     */
    @Operation(summary = "探测 CDC 可用性")
    @GetMapping("/cdc-capability")
    public ReturnResult<CdcCapability> cdcCapability(@RequestParam("datasourceId") Long datasourceId) {
        MsDatasource row = datasourceMapper.selectById(datasourceId);
        if (row == null) {
            return ReturnResult.error("数据源不存在: " + datasourceId);
        }
        Connection connection = null;
        try {
            connection = datasourceService.connection(datasourceId);
        } catch (Exception e) {
            // 建连失败不抛 500：让探测实现把「不可连接」作为可读原因返回
            log.debug("[datasync] CDC 探测建连失败, datasourceId={}: {}", datasourceId, e.getMessage());
        }
        try {
            return ReturnResult.ok(cdcCapabilityRegistry.probe(row, connection));
        } finally {
            if (connection != null) {
                try {
                    connection.close();
                } catch (Exception e) {
                    log.debug("[datasync] CDC 探测关闭连接失败: {}", e.getMessage());
                }
            }
        }
    }
}