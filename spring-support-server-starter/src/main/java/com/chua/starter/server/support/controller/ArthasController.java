package com.chua.starter.server.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.server.support.service.ArthasService;
import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.common.support.oauth.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Arthas 诊断工具管理控制器。
 *
 * <p>提供 Arthas 运行时 attach / detach / 命令执行 / 终端输出等管理接口。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Tag(name = "Arthas 管理")
@RestController
@RequestMapping("/ms/server/arthas")
@RequiredArgsConstructor
public class ArthasController {

    private final ArthasService arthasService;
    private final ObjectProvider<AuthService> authServices;

    /** 覆盖所有终端管理入口；缺少鉴权实现、身份解析异常时一律拒绝。 */
    @ModelAttribute
    public void requireAdmin() {
        boolean admin;
        try {
            AuthService auth = authServices.getIfUnique();
            CurrentUser user = auth == null ? null : auth.getCurrentUser();
            admin = user != null && user.isAdmin();
        } catch (Exception | LinkageError e) {
            admin = false;
        }
        if (!admin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Arthas 管理仅允许已认证管理员访问");
        }
    }

    @Operation(summary = "列出发布下所有 Java 项目的 Arthas 状态")
    @GetMapping("/projects")
    /**
     * list Arthas Projects
     * @param releaseId 长整数
     * @return 返回值
    */
    public ReturnResult<List<Map<String, Object>>> listArthasProjects(@RequestParam Long releaseId) {
        return arthasService.listArthasProjects(releaseId);
    }

    @Operation(summary = "查询单个项目的 Arthas 状态")
    @GetMapping("/project/{id}/status")
    /**
     * get Arthas Status
     * @param id 长整数
     * @return 返回值
    */
    public ReturnResult<Map<String, Object>> getArthasStatus(@org.springframework.web.bind.annotation.PathVariable Long id) {
        return arthasService.getArthasStatus(id);
    }

    /**
     * 运行时挂载 Arthas 到目标 JVM。
     *
     * @param id           项目标识
     * @param arthasJarPath Arthas jar 路径（可空，使用默认路径）
     * @param telnetPort   telnet 端口（可空，使用默认端口）
     * @return 挂载结果信息
     */
    @Operation(summary = "运行时挂载 Arthas 到目标 JVM")
    @PostMapping("/project/{id}/attach")
    public ReturnResult<String> attachArthas(
            @org.springframework.web.bind.annotation.PathVariable Long id,
            @RequestParam(required = false) String arthasJarPath,
            @RequestParam(required = false) Integer telnetPort) {
        return arthasService.attachArthas(id, arthasJarPath, telnetPort);
    }

    @Operation(summary = "从 JVM 卸载 Arthas")
    @PostMapping("/project/{id}/detach")
    /**
     * detach Arthas
     * @param id 长整数
     * @return 返回值
    */
    public ReturnResult<String> detachArthas(@org.springframework.web.bind.annotation.PathVariable Long id) {
        return arthasService.detachArthas(id);
    }

    /**
     * 在 Arthas 终端执行命令。
     *
     * @param id      项目标识
     * @param command 要执行的命令
     * @return 命令执行结果
     */
    @Operation(summary = "在 Arthas 终端执行命令")
    @PostMapping("/project/{id}/exec")
    public ReturnResult<String> execArthasCommand(
            @org.springframework.web.bind.annotation.PathVariable Long id,
            @RequestParam String command) {
        return arthasService.execArthasCommand(id, command);
    }

    /**
     * 获取 Arthas 终端输出。
     *
     * @param id    项目标识
     * @param lines 读取行数（默认 50）
     * @return 终端输出内容
     */
    @Operation(summary = "获取 Arthas 终端输出")
    @GetMapping("/project/{id}/console")
    public ReturnResult<String> getArthasConsole(
            @org.springframework.web.bind.annotation.PathVariable Long id,
            @RequestParam(defaultValue = "50") int lines) {
        return arthasService.getArthasConsole(id, lines);
    }
}
