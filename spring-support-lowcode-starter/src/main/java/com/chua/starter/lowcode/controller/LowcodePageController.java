package com.chua.starter.lowcode.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.starter.lowcode.entity.LowcodePage;
import com.chua.starter.lowcode.entity.LowcodePageVersion;
import com.chua.starter.lowcode.model.LowcodePageQuery;
import com.chua.starter.lowcode.model.LowcodePageRequest;
import com.chua.starter.lowcode.service.LowcodeException;
import com.chua.starter.lowcode.service.LowcodePageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 低代码页面管理接口。
 *
 * <p>路径固定 {@code /v2/lowcode/**}；业务校验错误以 {@code success=false} 返回可读原因，
 * 不抛 500。渲染端只读取已发布快照。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Tag(name = "低代码页面搭建")
@RestController
@RequestMapping("/v2/lowcode")
@RequiredArgsConstructor
public class LowcodePageController {

    /**
     * 页面业务。
     */
    private final LowcodePageService pageService;

    /**
     * 分页查询页面。
     *
     * @param query 查询条件
     * @return 分页结果
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "分页查询页面")
    @GetMapping("/pages")
    public ReturnResult<Map<String, Object>> list(@ModelAttribute LowcodePageQuery query) {
        return ReturnResult.ok(pageService.list(query));
    }

    /**
     * 读取页面详情（含草稿 schema）。
     *
     * @param id 主键
     * @return 页面
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "页面详情")
    @GetMapping("/pages/{id}")
    public ReturnResult<LowcodePage> detail(@PathVariable String id) {
        try {
            return ReturnResult.ok(pageService.get(id));
        } catch (LowcodeException e) {
            return ReturnResult.error(e.getMessage());
        }
    }

    /**
     * 新建页面。
     *
     * @param request 请求
     * @return 新建的页面
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "新建页面")
    @PostMapping("/pages")
    public ReturnResult<LowcodePage> create(@RequestBody LowcodePageRequest request) {
        try {
            return ReturnResult.ok(pageService.create(request));
        } catch (LowcodeException e) {
            return ReturnResult.error(e.getMessage());
        }
    }

    /**
     * 保存页面草稿。
     *
     * @param id      主键
     * @param request 请求
     * @return 更新后的页面
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "保存页面草稿")
    @PutMapping("/pages/{id}")
    public ReturnResult<LowcodePage> update(@PathVariable String id, @RequestBody LowcodePageRequest request) {
        try {
            return ReturnResult.ok(pageService.update(id, request));
        } catch (LowcodeException e) {
            return ReturnResult.error(e.getMessage());
        }
    }

    /**
     * 删除页面。
     *
     * @param id 主键
     * @return 是否删除成功
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "删除页面")
    @DeleteMapping("/pages/{id}")
    public ReturnResult<Boolean> delete(@PathVariable String id) {
        try {
            return ReturnResult.ok(pageService.delete(id));
        } catch (LowcodeException e) {
            return ReturnResult.error(e.getMessage());
        }
    }

    /**
     * 发布页面。
     *
     * @param id 主键
     * @return 发布后的页面
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "发布页面")
    @PostMapping("/pages/{id}/publish")
    public ReturnResult<LowcodePage> publish(@PathVariable String id) {
        try {
            return ReturnResult.ok(pageService.publish(id));
        } catch (LowcodeException e) {
            return ReturnResult.error(e.getMessage());
        }
    }

    /**
     * 下线页面。
     *
     * @param id 主键
     * @return 下线后的页面
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "下线页面")
    @PostMapping("/pages/{id}/unpublish")
    public ReturnResult<LowcodePage> unpublish(@PathVariable String id) {
        try {
            return ReturnResult.ok(pageService.unpublish(id));
        } catch (LowcodeException e) {
            return ReturnResult.error(e.getMessage());
        }
    }

    /**
     * 发布历史。
     *
     * @param id 主键
     * @return 按版本号倒序的快照
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "发布历史")
    @GetMapping("/pages/{id}/versions")
    public ReturnResult<List<LowcodePageVersion>> versions(@PathVariable String id) {
        try {
            return ReturnResult.ok(pageService.versions(id));
        } catch (LowcodeException e) {
            return ReturnResult.error(e.getMessage());
        }
    }

    /**
     * 回滚到指定发布版本（只改草稿，需再发布生效）。
     *
     * @param id        主键
     * @param versionNo 版本号
     * @return 回滚后的页面
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "回滚到发布版本")
    @PostMapping("/pages/{id}/versions/{versionNo}/rollback")
    public ReturnResult<LowcodePage> rollback(@PathVariable String id, @PathVariable int versionNo) {
        try {
            return ReturnResult.ok(pageService.rollback(id, versionNo));
        } catch (LowcodeException e) {
            return ReturnResult.error(e.getMessage());
        }
    }

    /**
     * 当前快照保留策略。
     *
     * @return 保留条数与天数
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "快照保留策略")
    @GetMapping("/retention")
    public ReturnResult<Map<String, Object>> retention() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("maxVersionsPerPage", pageService.retention().maxVersionsPerPage());
        result.put("maxAgeDays", pageService.retention().maxAgeDays());
        return ReturnResult.ok(result);
    }

    /**
     * 读取渲染数据（已发布快照）。
     *
     * @param id 主键
     * @return 渲染数据
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "读取渲染数据")
    @GetMapping("/pages/{id}/render")
    public ReturnResult<Map<String, Object>> render(@PathVariable String id) {
        try {
            return ReturnResult.ok(pageService.render(id));
        } catch (LowcodeException e) {
            return ReturnResult.error(e.getMessage());
        }
    }

    /**
     * 按编码读取渲染数据，供页面访问入口使用。
     *
     * @param code 页面编码
     * @return 渲染数据
     */
    @Permission(role = {"ADMIN", "SUPER_ADMIN"})
    @Operation(summary = "按编码读取渲染数据")
    @GetMapping("/render/{code}")
    public ReturnResult<Map<String, Object>> renderByCode(@PathVariable String code) {
        try {
            return pageService.renderByCode(code)
                    .map(ReturnResult::ok)
                    .orElseGet(() -> ReturnResult.error("页面不存在或尚未发布: " + code));
        } catch (LowcodeException e) {
            return ReturnResult.error(e.getMessage());
        }
    }
}
