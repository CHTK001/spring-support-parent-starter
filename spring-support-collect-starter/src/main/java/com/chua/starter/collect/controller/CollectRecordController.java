package com.chua.starter.collect.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.collect.entity.CollectRecord;
import com.chua.starter.collect.service.CollectRecordService;
import com.chua.starter.collect.vo.CollectRecordVO;
import com.chua.starter.common.support.lang.ReturnPageResult;
import com.chua.starter.mybatis.entity.Query;
import com.chua.starter.mybatis.utils.PageResultUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * 采集结果接口。
 *
 * <p>记录内容以有序字段列表返回，前端按字段定义渲染表格。</p>
 *
 * @author CH
 * @since 4.0.0.42
 */
@Tag(name = "数据采集-结果")
@RestController
@RequestMapping("/v2/collect/record")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "plugin.collect", name = "enable", havingValue = "true", matchIfMissing = true)
public class CollectRecordController {

    /**
     * 结果服务。
     */
    private final CollectRecordService recordService;

    /**
     * 结果分页列表。
     *
     * @param query     分页参数
     * @param condition 查询条件
     * @param flowId    原始流程ID，空表示不限流程
     * @param taskId    原始任务ID，空表示不限任务
     * @return 结果分页
     */
    @Operation(summary = "结果分页列表")
    @GetMapping("/page")
    public ReturnPageResult<CollectRecordVO> page(@ParameterObject Query<CollectRecord> query,
                                                  @ParameterObject CollectRecord condition,
                                                  @RequestParam(name = "collectRecordFlowId", required = false) String flowId,
                                                  @RequestParam(name = "collectRecordTaskId", required = false) String taskId) {
        condition.setCollectRecordFlowId(parseFlowId(flowId));
        condition.setCollectRecordTaskId(parseTaskId(taskId));
        return PageResultUtils.ok(recordService.pageRecords(query.createPage(), condition));
    }

    /**
     * 结果详情。
     *
     * @param recordId 记录ID
     * @return 记录详情
     */
    @Operation(summary = "结果详情")
    @GetMapping("/detail")
    public ReturnResult<CollectRecordVO> detail(@RequestParam Long recordId) {
        return ReturnResult.ok(recordService.detail(recordId));
    }

    /**
     * 删除单条结果。
     *
     * @param recordId 记录ID
     * @return 是否成功
     */
    @Operation(summary = "删除结果")
    @DeleteMapping("/delete")
    public ReturnResult<Boolean> delete(@RequestParam Long recordId) {
        return ReturnResult.ok(recordService.deleteRecord(recordId));
    }

    /**
     * 批量删除结果。
     *
     * @param recordIds 记录ID列表
     * @return 删除条数
     */
    @Operation(summary = "批量删除结果")
    @PostMapping("/deletes")
    public ReturnResult<Integer> deletes(@RequestBody List<Long> recordIds) {
        return ReturnResult.ok(recordService.deleteRecords(recordIds));
    }

    /**
     * 清空结果，流程与任务至少指定一个。
     *
     * @param flowId 流程ID
     * @param taskId 任务ID
     * @return 删除条数
     */
    @Operation(summary = "清空结果")
    @DeleteMapping("/clear")
    public ReturnResult<Integer> clear(@RequestParam(required = false) String flowId,
                                       @RequestParam(required = false) String taskId) {
        return ReturnResult.ok(recordService.clearRecords(parseFlowId(flowId), parseTaskId(taskId)));
    }

    /**
     * 结果总数。
     *
     * @param flowId 流程ID，空表示全库
     * @return 记录数
     */
    @Operation(summary = "结果总数")
    @GetMapping("/count")
    public ReturnResult<Long> count(@RequestParam(required = false) String flowId) {
        return ReturnResult.ok(recordService.countRecords(parseFlowId(flowId)));
    }

    /**
     * 结果全文检索。
     *
     * <p>默认走内嵌 Lucene 索引（匹配业务主键、抓取地址与 payload 全部单元格文本），
     * 索引未启用时降级为数据库模糊查询。</p>
     *
     * @param keyword   检索关键词，必填
     * @param flowId    流程过滤，可空
     * @param taskId    任务过滤，可空
     * @param query     分页参数
     * @return 结果分页
     */
    @Operation(summary = "结果全文检索")
    @GetMapping("/search")
    public ReturnPageResult<CollectRecordVO> search(@RequestParam String keyword,
                                                    @RequestParam(required = false) String flowId,
                                                    @RequestParam(required = false) String taskId,
                                                    @ParameterObject Query<CollectRecord> query) {
        CollectRecord condition = new CollectRecord();
        condition.setCollectRecordFlowId(parseFlowId(flowId));
        condition.setCollectRecordTaskId(parseTaskId(taskId));
        return PageResultUtils.ok(recordService.searchRecords(keyword, condition, query.createPage()));
    }

    /**
     * 解析可选流程范围，避免宽松全局转换器把非法ID转成无筛选条件。
     *
     * @param value 原始流程ID
     * @return 正整数流程ID，未传或空串返回空
     */
    private static Integer parseFlowId(String value) {
        Long parsed = parseScopeId(value, "流程ID", Integer.MAX_VALUE);
        return parsed == null ? null : parsed.intValue();
    }

    /**
     * 解析可选任务范围。
     *
     * @param value 原始任务ID
     * @return 正长整数任务ID，未传或空串返回空
     */
    private static Long parseTaskId(String value) {
        return parseScopeId(value, "运行ID", Long.MAX_VALUE);
    }

    /**
     * 只接受范围内的十进制正整数；非空非法条件必须拒绝，不能扩大查询或删除范围。
     *
     * @param value 原始参数，只有未传或空串表示不筛选
     * @param label 面向用户的范围名称
     * @param max   该范围允许的最大值
     * @return 校验后的范围ID
     * @throws ResponseStatusException 非空参数不是范围内的十进制正整数
     */
    private static Long parseScopeId(String value, String label, long max) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        boolean decimal = value.chars().allMatch(character -> character >= '0' && character <= '9');
        if (decimal) {
            try {
                long parsed = Long.parseLong(value);
                if (parsed > 0 && parsed <= max) {
                    return parsed;
                }
            } catch (NumberFormatException ignored) {
                // 溢出与其它非法范围使用相同的明确拒绝口径。
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + "必须为有效的十进制正整数");
    }

    /**
     * 全量重建结果全文索引。
     *
     * @return 重建条数
     */
    @Operation(summary = "重建结果全文索引")
    @PostMapping("/search/rebuild")
    public ReturnResult<Integer> rebuildSearchIndex() {
        return ReturnResult.ok(recordService.rebuildSearchIndex());
    }
}
