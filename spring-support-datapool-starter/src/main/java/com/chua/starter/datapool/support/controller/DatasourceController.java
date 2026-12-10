package com.chua.starter.datapool.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.common.support.annotations.SysLog;
import com.chua.starter.datapool.support.constants.DatapoolConstants;
import com.chua.starter.datapool.support.model.DataSourceTestVO;
import com.chua.starter.datapool.support.model.DataSourceVO;
import com.chua.starter.datapool.support.model.dto.DataSourceDTO;
import com.chua.starter.datapool.support.model.dto.DataSourceMergeDTO;
import com.chua.starter.datapool.support.service.DatasourceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 数据源中心接口：数据源台账 CRUD、类型枚举与连通性测试。
 *
 * @author CH
 * @since 4.0.0.42
 */
@Tag(name = "数据源中心", description = "数据源台账与连通性")
@RestController
@RequestMapping(DatapoolConstants.API_PREFIX)
@RequiredArgsConstructor
public class DatasourceController {

    /**
     * 数据源服务
     */
    private final DatasourceService datasourceService;

    /**
     * 数据源列表。
     *
     * @param sharedCollect 可选：{@code true} 只列已共享给采集平台的，{@code false} 只列未共享的，缺省不过滤
     * @return 数据源列表
     */
    @Operation(summary = "获取所有数据源")
    @GetMapping({"", "/list"})
    public ReturnResult<List<DataSourceVO>> list(
            @RequestParam(required = false) Boolean sharedCollect) {
        return maskedList(datasourceService.list(sharedCollect));
    }

    /**
     * 数据源详情。
     *
     * @param id 数据源 ID
     * @return 数据源详情
     */
    @Operation(summary = "获取数据源详情")
    @GetMapping("/{id}")
    public ReturnResult<DataSourceVO> get(@PathVariable Long id) {
        return masked(datasourceService.get(id));
    }

    /**
     * 新增数据源。
     *
     * @param data 数据源配置
     * @return 新增后的数据源
     */
    @Operation(summary = "新增数据源")
    @PostMapping
    public ReturnResult<DataSourceVO> create(@RequestBody DataSourceDTO data) {
        return masked(datasourceService.create(data));
    }

    /**
     * 新建 Calcite 合并数据源（跨库联合查询）。
     *
     * <p>与 {@link #create(DataSourceDTO)} 分开：合并记录没有单一主机/端口/凭证，
     * 成员 id 列表由本接口落成 JSON，不能走普通新增表单。</p>
     *
     * @param request 合并数据源名称与成员 id 列表
     * @return 合并后的数据源
     */
    @SysLog(name = "新建合并数据源")
    @Operation(summary = "新建合并数据源")
    @PostMapping("/merge")
    public ReturnResult<DataSourceVO> merge(@RequestBody DataSourceMergeDTO request) {
        return masked(datasourceService.merge(request.name(), request.memberIds()));
    }

    /**
     * 更新数据源。
     *
     * @param id   数据源 ID
     * @param data 数据源配置
     * @return 更新后的数据源
     */
    @SysLog(name = "更新数据源")
    @Operation(summary = "更新数据源")
    @PutMapping("/{id}")
    public ReturnResult<DataSourceVO> update(@PathVariable Long id, @RequestBody DataSourceDTO data) {
        return masked(datasourceService.update(id, data));
    }

    /**
     * 删除数据源。
     *
     * @param id 数据源 ID
     * @return 删除结果
     */
    @SysLog(name = "删除数据源")
    @Operation(summary = "删除数据源")
    @DeleteMapping("/{id}")
    public ReturnResult<Boolean> delete(@PathVariable Long id) {
        return datasourceService.delete(id);
    }

    /**
     * 置顶 / 取消置顶数据源。
     *
     * <p>置顶是台账上的用户偏好：置顶项在左栏列表与全量接口里排在前面，
     * 不影响连通性判定与监控指标。幂等操作，重复置顶同一数据源不报错。</p>
     *
     * @param id  数据源 ID
     * @param top true 置顶、false 取消置顶
     * @return 更新后的数据源
     */
    @SysLog(name = "置顶/取消置顶数据源")
    @Operation(summary = "置顶/取消置顶数据源")
    @PostMapping("/{id}/top")
    public ReturnResult<DataSourceVO> toggleTop(@PathVariable Long id, @RequestParam(defaultValue = "true") boolean top) {
        return datasourceService.toggleTop(id, top);
    }

    /**
     * 切换数据源的「共享给采集平台」标记。
     *
     * @param id     数据源 ID
     * @param shared true 注册共享、false 取消共享
     * @return 更新后的数据源
     */
    @SysLog(name = "共享/取消共享数据源给采集平台")
    @Operation(summary = "共享/取消共享数据源给采集平台")
    @PostMapping("/{id}/shared-collect")
    public ReturnResult<DataSourceVO> toggleSharedCollect(
            @PathVariable Long id, @RequestParam(defaultValue = "true") boolean shared) {
        return datasourceService.toggleSharedCollect(id, shared);
    }

    /**
     * 切换数据源的「支持 CDC 变更捕获」标记。
     *
     * @param id      数据源 ID
     * @param enabled true 开启、false 关闭
     * @return 更新后的数据源
     */
    @SysLog(name = "开启/关闭数据源 CDC 变更捕获")
    @Operation(summary = "开启/关闭数据源 CDC 变更捕获")
    @PostMapping("/{id}/cdc-supported")
    public ReturnResult<DataSourceVO> toggleCdcSupported(
            @PathVariable Long id, @RequestParam(defaultValue = "true") boolean enabled) {
        return datasourceService.toggleCdcSupported(id, enabled);
    }

    /**
     * 测试数据源连通性。
     *
     * @param id 数据源 ID
     * @return 测试结果
     */
    @SysLog(name = "测试数据源连接")
    @Operation(summary = "测试数据源连接")
    @PostMapping("/{id}/test")
    public ReturnResult<DataSourceTestVO> test(@PathVariable Long id) {
        return datasourceService.test(id);
    }

    /**
     * 支持的数据源类型。
     *
     * @return 类型列表
     */
    @Operation(summary = "获取支持的数据源类型")
    @GetMapping("/types")
    public ReturnResult<List<String>> types() {
        return ReturnResult.ok(datasourceService.supportedTypes());
    }

    /**
     * 单条出参去掉口令明文。
     *
     * <p>口令明文只该在服务端内部流转（中间件客户端要靠它建连），浏览器不需要。
     * 详情/新建/更新三个接口都会把整条数据源回给页面，统一在这里过一道。</p>
     *
     * @param result 服务层结果
     * @return 口令已清空的结果；失败结果原样返回
     */
    private static ReturnResult<DataSourceVO> masked(ReturnResult<DataSourceVO> result) {
        DataSourceVO data = result == null ? null : result.getData();
        return data == null ? result : ReturnResult.ok(data.masked());
    }

    /**
     * 列表出参去掉口令明文。
     *
     * @param result 服务层结果
     * @return 口令已清空的结果；失败结果原样返回
     */
    private static ReturnResult<List<DataSourceVO>> maskedList(ReturnResult<List<DataSourceVO>> result) {
        List<DataSourceVO> data = result == null ? null : result.getData();
        if (data == null) {
            return result;
        }
        return ReturnResult.ok(data.stream().map(DataSourceVO::masked).toList());
    }
}