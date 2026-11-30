package com.chua.starter.filesystem.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.common.support.logger.ModuleLog;
import com.chua.starter.filesystem.support.collab.FileCollabHub;
import com.chua.starter.filesystem.support.collab.FileCollabStore;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import com.chua.common.support.utils.StringUtils;

/**
 * 协同文档接口（{@code /v2/file/collab}）。
 *
 * <p>文件资产右键「创建协同」落库的入口：把表格文件（Univer 支持）升级为
 * 多人实时协同文档。协同语义：快照 + 版本乐观锁 + SSE 广播——客户端保存
 * 快照时携带期望版本，版本不匹配拒绝写入（防并发覆盖）；SSE 推送
 * {@code changed} 事件，其他客户端拉最新快照。</p>
 *
 * <p>用户身份由前端显式传入 {@code userId}（内部登录态功能，前端从用户
 * store 取当前用户标识）：创建者记录 {@code userId}；私有文档仅创建者与
 * 被授权用户可见可编辑。</p>
 *
 * @author CH
 * @since 4.0.0.42
 */
@RestController
@RequestMapping("/v2/file/collab")
@Tag(name = "协同文档接口")
public class FileCollabController {

    /**
     * 日志记录器
     */
    private static final ModuleLog MODULE_LOG = ModuleLog.of("FileSystem", FileCollabController.class);

    /**
     * 协同文档存储器（全局单例）
     */
    private final FileCollabStore collabStore;

    /**
     * 上传任务管理器（复用其时间轮驱动 SSE 心跳）
     */
    private final com.chua.starter.filesystem.support.task.UploadTaskManager uploadTaskManager;

    /**
     * 实时协同 hub（操作定序 + 日志 + presence）
     */
    private final FileCollabHub collabHub;

    /**
     * 已建立的 hub 下行流：{@code <docId>\u0000<clientId>} → 连接
     *
     * <p>为什么一个编辑器要占两路请求（GET 收 / POST 发）：浏览器原生
     * {@code EventSource} 不能带自定义鉴权头，而 downlink 必须长连；所以下行用
     * {@code fetch} 读 SSE，上行用普通 POST，两条请求靠 {@code clientId} 关联。</p>
     */
    private final Map<String, HubStream> hubStreams = new ConcurrentHashMap<>();

    /**
     * hub 心跳间隔（秒）
     */
    private static final int HUB_PING_INTERVAL_SECONDS = 25;

    /**
     * 心跳间隔（秒）
     */
    private static final int PING_INTERVAL_SECONDS = 30;

    /**
     * 新格式快照前缀（office-engine 产出的真实 xlsx/docx 字节经 Base64 编码）
     */
    private static final String OOXML_SNAPSHOT_PREFIX = "ooxml1:";

    /**
     * 创建控制器。
     *
     * @param collabStore       协同文档存储器
     * @param uploadTaskManager 上传任务管理器（时间轮，供 SSE 心跳复用）
     */
    public FileCollabController(FileCollabStore collabStore,
                                com.chua.starter.filesystem.support.task.UploadTaskManager uploadTaskManager) {
        this(collabStore, uploadTaskManager, new FileCollabHub(null, false, true));
    }

    /**
     * 创建控制器（带 hub）。
     *
     * @param collabStore       协同文档存储器
     * @param uploadTaskManager 上传任务管理器（时间轮，供 SSE 心跳复用）
     * @param collabHub         实时协同 hub
     */
    public FileCollabController(FileCollabStore collabStore,
                                com.chua.starter.filesystem.support.task.UploadTaskManager uploadTaskManager,
                                FileCollabHub collabHub) {
        this.collabStore = collabStore;
        this.uploadTaskManager = uploadTaskManager;
        this.collabHub = collabHub;
    }

    /**
     * 创建协同文档（文件资产右键入口）。
     *
     * @param userId      当前用户标识（前端从用户 store 传入）
     * @param bucket      源文件所在桶
     * @param objectKey   源文件对象键
     * @param fileName    展示文件名（含扩展名，决定表格类型）
     * @param visibility  可见性：public / private
     * @param userIds     私有时的授权用户（逗号分隔；公开时忽略）
     * @param path        文档目录（可空）
     * @param type        文档类型（可空，缺省按扩展名推导）
     * @return 新创建的协同文档快照
     */
    @Operation(summary = "创建协同文档")
    @PostMapping("/create")
    public ReturnResult<Map<String, Object>> create(
            @RequestParam(value = "userId", required = false, defaultValue = "anonymous") String userId,
            @RequestParam(value = "bucket", required = false, defaultValue = "") String bucket,
            @RequestParam(value = "objectKey", required = false, defaultValue = "") String objectKey,
            @RequestParam(value = "fileName", required = false, defaultValue = "") String fileName,
            @RequestParam(value = "visibility", required = false, defaultValue = "public") String visibility,
            @RequestParam(value = "userIds", required = false, defaultValue = "") String userIds,
            @RequestParam(value = "path", required = false, defaultValue = "") String path,
            @RequestParam(value = "type", required = false, defaultValue = "") String type) {
        if (fileName == null || fileName.isBlank()) {
            return ReturnResult.illegal("fileName 不能为空");
        }
        FileCollabStore.Visibility vis = "private".equalsIgnoreCase(visibility)
                ? FileCollabStore.Visibility.PRIVATE : FileCollabStore.Visibility.PUBLIC;
        Set<String> users = parseUserIds(userIds);
        String owner = userId == null || userId.isBlank() ? "anonymous" : userId;
        FileCollabStore.FileCollab collab = collabStore.create(bucket, objectKey, fileName,
                owner, vis, users, path, type);
        MODULE_LOG.info("创建协同文档: {} owner={} visibility={} users={} path={} type={}",
                collab.id(), owner, vis, users, collab.path(), collab.type());
        return ReturnResult.ok(toSummaryMap(collab, owner));
    }

    /**
     * 列出当前用户可见的协同文档（公开全员可见；私有仅创建者与授权用户）。
     *
     * <p>支持目录过滤（{@code path}）与关键字过滤（{@code keyword}，匹配文件名
     * 或目录路径）。path 为空表示全部目录（跨目录检索）；path 非空表示只列该目录下。</p>
     *
     * @param userId   当前用户标识（前端从用户 store 传入）
     * @param path     目录过滤（空 = 全部目录；"x/y" = 仅该目录下）
     * @param keyword  关键字过滤（空 = 不过滤；匹配文件名/路径）
     * @return 协同文档列表（新→旧）
     */
    @Operation(summary = "列出协同文档")
    @GetMapping("/list")
    public ReturnResult<List<Map<String, Object>>> list(
            @RequestParam(value = "userId", required = false, defaultValue = "anonymous") String userId,
            @RequestParam(value = "path", required = false, defaultValue = "") String path,
            @RequestParam(value = "keyword", required = false, defaultValue = "") String keyword) {
        String uid = userId == null || userId.isBlank() ? "anonymous" : userId;
        // 摘要（不含快照）：见 toSummaryMap 的说明 —— 列表带上内容会让打开页变成
        // 「把库里所有协同文档都下载一遍」
        return ReturnResult.ok(collabStore.list(uid, path, keyword)
                .stream().map(c -> toSummaryMap(c, uid)).toList());
    }

    /**
     * 协同文档版本号（轮询专用，响应只有几十字节）。
     *
     * <p>协同编辑器此前每 15s 调一次详情接口做「版本变了没」的检查，而详情接口
     * 每次都把整份快照传回来 —— 编辑期间等于每 15s 白下载一次全文并解析一遍，
     * 大文档上就是周期性卡顿。这里给一个只回 {@code version/updatedAt} 的轻量接口，
     * 只有版本真的变了才去取全文。</p>
     *
     * @param id 协同文档号
     * @return {@code {id, version, updatedAt}}；文档不存在返回错误
     */
    @Operation(summary = "协同文档版本号（轻量轮询）")
    @GetMapping("/{id}/version")
    public ReturnResult<Map<String, Object>> version(@PathVariable("id") String id) {
        FileCollabStore.FileCollab collab = collabStore.get(id);
        if (collab == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", collab.id());
        m.put("version", collab.version());
        m.put("updatedAt", collab.updatedAt());
        return ReturnResult.ok(m);
    }

    /**
     * 协同文档详情（含当前快照与版本）。
     *
     * @param id     协同文档号
     * @param userId 当前用户标识（用于计算 canWrite / isOwner）
     * @return 文档详情
     */
    @Operation(summary = "协同文档详情")
    @GetMapping("/{id}")
    public ReturnResult<Map<String, Object>> detail(@PathVariable("id") String id,
                                                    @RequestParam(value = "userId", required = false) String userId) {
        FileCollabStore.FileCollab collab = collabStore.get(id);
        if (collab == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        return ReturnResult.ok(toMap(collab, userId));
    }

    /**
     * 保存表格快照（版本乐观锁）。
     *
     * <p>请求体为 Univer 工作簿快照的 JSON 字符串。实现上<b>不使用
     * {@code @RequestBody}</b>（实测框架对 String 型 body 有 Content-Type 强校验，
     * {@code application/json} 会被拦为 C0400S0002），只从
     * {@code request.getInputStream()} 读原始字节。</p>
     *
     * <p><b>调用方必须避免 {@code application/x-www-form-urlencoded}。</b>
     * Servlet 容器在该类型下会先把 body 当表单参数消费掉，
     * 此时 {@code getInputStream()} 读到的是空串 —— 表现为「保存成功、版本 +1，
     * 但快照内容为空」，刷新后表格全丢。实测同一份快照：
     * {@code application/json} / {@code text/plain} / 不带 Content-Type 均正常，
     * 唯独 form-urlencoded 会存成空。前端 {@code saveFileCollabSnapshot}
     * 已显式声明 {@code text/plain} 规避。</p>
     *
     * @param id               协同文档号
     * @param userId           当前用户标识（写权限校验）
     * @param expectedVersion  期望的当前版本
     * @param hubSeq           保存内容对应的协同序列号（>0 时同时登记 hub 快照）
     * @param hubCtx           快照点的上下文批次（JSON 数组，可为空）
     * @param request          HTTP 请求（读原始 body 为快照 JSON）
     * @return 更新后的文档；版本冲突返回错误提示
     */
    @Operation(summary = "保存协同快照（版本乐观锁）")
    @PutMapping("/{id}/snapshot")
    public ReturnResult<Map<String, Object>> saveSnapshot(
            @PathVariable("id") String id,
            @RequestParam(value = "userId", required = false, defaultValue = "") String userId,
            @RequestParam(value = "expectedVersion", required = false, defaultValue = "0") long expectedVersion,
            @RequestParam(value = "hubSeq", required = false, defaultValue = "0") long hubSeq,
            @RequestParam(value = "hubCtx", required = false, defaultValue = "") String hubCtx,
            jakarta.servlet.http.HttpServletRequest request) {
        FileCollabStore.FileCollab exist = collabStore.get(id);
        if (exist == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        // 写权限先于读 body：无权限不该白白消费一次请求体，也避免半途失败留下歧义
        if (!FileCollabStore.canWrite(exist, userId)) {
            return ReturnResult.illegal("没有该协同文档的编辑权限，请联系创建者授权");
        }
        String body;
        try (java.io.InputStream in = request.getInputStream()) {
            body = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            return ReturnResult.illegal("读取快照内容失败");
        }
        FileCollabStore.FileCollab updated = collabStore.saveSnapshot(id, body, expectedVersion);
        if (updated == null) {
            FileCollabStore.FileCollab current = collabStore.get(id);
            if (current == null) {
                return ReturnResult.illegal("协同文档不存在");
            }
            // 冲突也算一次保存尝试（仅 MODULE_LOG 记录，不再写入文件操作日志）
            return ReturnResult.error("版本冲突：本地快照已过期，请刷新后重试（当前版本 " + current.version() + "）");
        }
        // 内容已写进文档文件：同时告诉 hub「文档内容前进了到 hubSeq」，
        // 新加入的客户端才会以它作为 base，而不是从 0 重放整条历史。
        if (hubSeq > 0) {
            collabHub.registerSnapshot(id, hubSeq, collabHub.parseContext(hubCtx));
        }
        return ReturnResult.ok(toSummaryMap(updated, userId));
    }

    /**
     * 保存协同快照（二进制上传）。
     *
     * <p>office-engine 产出的就是真实 xlsx/docx 字节：前端把 {@code arrayBuffer}
     * 直接作为请求体上传，服务端补 {@code ooxml1:<base64>} 前缀后落库。相比前端
     * 先 Base64 再按文本上传，少一次约 33% 的报文膨胀，也避免整份文档在 JS 侧
     * 多驻留一份大字符串。</p>
     *
     * <p>纯文本文档不走这里（{@code ooxml1:} 会被当成 Office 文件解析），仍用
     * {@link #saveSnapshot} 的文本接口。</p>
     *
     * @param id              协同文档号
     * @param userId          当前用户标识（写权限校验）
     * @param expectedVersion 期望的当前版本
     * @param hubSeq          保存内容对应的协同序列号（&gt;0 时同时登记 hub 快照）
     * @param hubCtx          快照点的上下文批次（JSON 数组，可为空）
     * @param request         HTTP 请求（读原始 body 为文件字节）
     * @return 更新后的文档；版本冲突返回错误提示
     */
    @Operation(summary = "保存协同快照（二进制上传）")
    @PutMapping("/{id}/snapshot/raw")
    public ReturnResult<Map<String, Object>> saveSnapshotRaw(
            @PathVariable("id") String id,
            @RequestParam(value = "userId", required = false, defaultValue = "") String userId,
            @RequestParam(value = "expectedVersion", required = false, defaultValue = "0") long expectedVersion,
            @RequestParam(value = "hubSeq", required = false, defaultValue = "0") long hubSeq,
            @RequestParam(value = "hubCtx", required = false, defaultValue = "") String hubCtx,
            jakarta.servlet.http.HttpServletRequest request) {
        FileCollabStore.FileCollab exist = collabStore.get(id);
        if (exist == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        if (!FileCollabStore.canWrite(exist, userId)) {
            return ReturnResult.illegal("没有该协同文档的编辑权限，请联系创建者授权");
        }
        if ("text".equalsIgnoreCase(exist.type())) {
            return ReturnResult.illegal("纯文本文档请使用文本快照接口");
        }
        byte[] bytes;
        try (java.io.InputStream in = request.getInputStream()) {
            bytes = in.readAllBytes();
        } catch (java.io.IOException e) {
            return ReturnResult.illegal("读取快照内容失败");
        }
        if (bytes.length == 0) {
            return ReturnResult.illegal("快照内容为空");
        }
        String body = OOXML_SNAPSHOT_PREFIX + java.util.Base64.getEncoder().encodeToString(bytes);
        FileCollabStore.FileCollab updated = collabStore.saveSnapshot(id, body, expectedVersion);
        if (updated == null) {
            FileCollabStore.FileCollab current = collabStore.get(id);
            if (current == null) {
                return ReturnResult.illegal("协同文档不存在");
            }
            return ReturnResult.error("版本冲突：本地快照已过期，请刷新后重试（当前版本 " + current.version() + "）");
        }
        if (hubSeq > 0) {
            collabHub.registerSnapshot(id, hubSeq, collabHub.parseContext(hubCtx));
        }
        return ReturnResult.ok(toSummaryMap(updated, userId));
    }

    /**
     * 更新可见性与授权用户（仅创建者可改）。
     *
     * <p>与终端共享一致：被授权用户能编辑内容，但不能反向改授权名单，
     * 否则一次授权就能扩散成「自己给自己加人」。</p>
     *
     * @param id         协同文档号
     * @param userId     操作者用户标识
     * @param visibility 可见性：public / private
     * @param userIds    私有时的授权用户（逗号分隔；公开时忽略）
     * @return 更新后的文档
     */
    @Operation(summary = "更新协同可见性与授权用户")
    @PutMapping("/{id}/access")
    public ReturnResult<Map<String, Object>> updateAccess(
            @PathVariable("id") String id,
            @RequestParam(value = "userId", required = false, defaultValue = "") String userId,
            @RequestParam(value = "visibility", required = false, defaultValue = "public") String visibility,
            @RequestParam(value = "userIds", required = false, defaultValue = "") String userIds) {
        FileCollabStore.FileCollab exist = collabStore.get(id);
        if (exist == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        if (!FileCollabStore.isOwner(exist, userId)) {
            return ReturnResult.illegal("只有创建者可以修改协同权限");
        }
        FileCollabStore.Visibility vis = "private".equalsIgnoreCase(visibility)
                ? FileCollabStore.Visibility.PRIVATE : FileCollabStore.Visibility.PUBLIC;
        Set<String> users = parseUserIds(userIds);
        FileCollabStore.FileCollab updated = collabStore.updateAccess(id, vis, users);
        if (updated == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        return ReturnResult.ok(toSummaryMap(updated, userId));
    }

    /**
     * 删除协同文档。
     *
     * <p><b>默认是软删除</b>：文档移入回收桶，可在「回收桶」视图里恢复。
     * 只有显式传 {@code permanent=true}（回收桶里的「彻底删除」）才真正清掉内容和历史。
     * 这是为了把「误删」从不可逆操作降级成可恢复操作。</p>
     *
     * @param id        协同文档号
     * @param userId    操作者用户标识
     * @param permanent 是否彻底删除（默认 false = 移入回收桶）
     * @return 是否生效
     */
    @Operation(summary = "删除协同文档（默认移入回收桶）")
    @DeleteMapping("/{id}")
    public ReturnResult<Boolean> delete(@PathVariable("id") String id,
                                        @RequestParam(value = "userId", required = false, defaultValue = "") String userId,
                                        @RequestParam(value = "permanent", required = false, defaultValue = "false")
                                        boolean permanent) {
        FileCollabStore.FileCollab exist = collabStore.get(id);
        if (exist == null) {
            return ReturnResult.ok(false);
        }
        if (!FileCollabStore.isOwner(exist, userId)) {
            return ReturnResult.illegal("只有创建者可以删除该协同文档");
        }
        if (permanent) {
            // 彻底删除：协同房间与日志一并清掉，避免房间文件成为孤儿
            collabHub.reset(id);
            return ReturnResult.ok(collabStore.purge(id));
        }
        return ReturnResult.ok(collabStore.trash(id));
    }

    /**
     * 归档协同文档（从常规列表收起，内容与权限保留）。
     *
     * @param id     协同文档号
     * @param userId 操作者用户标识
     * @return true = 已归档
     */
    @Operation(summary = "归档协同文档")
    @PostMapping("/{id}/archive")
    public ReturnResult<Boolean> archive(@PathVariable("id") String id,
                                         @RequestParam(value = "userId", required = false, defaultValue = "") String userId) {
        FileCollabStore.FileCollab exist = collabStore.get(id);
        if (exist == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        if (!FileCollabStore.canWrite(exist, userId)) {
            return ReturnResult.illegal("没有该协同文档的编辑权限，请联系创建者授权");
        }
        return ReturnResult.ok(collabStore.archive(id));
    }

    /**
     * 取消归档（回到常规列表）。
     *
     * @param id     协同文档号
     * @param userId 操作者用户标识
     * @return true = 已取消归档
     */
    @Operation(summary = "取消归档")
    @PostMapping("/{id}/unarchive")
    public ReturnResult<Boolean> unarchive(@PathVariable("id") String id,
                                           @RequestParam(value = "userId", required = false, defaultValue = "") String userId) {
        FileCollabStore.FileCollab exist = collabStore.get(id);
        if (exist == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        if (!FileCollabStore.canWrite(exist, userId)) {
            return ReturnResult.illegal("没有该协同文档的编辑权限，请联系创建者授权");
        }
        return ReturnResult.ok(collabStore.unarchive(id));
    }

    /**
     * 从回收桶恢复。
     *
     * @param id     协同文档号
     * @param userId 操作者用户标识
     * @return true = 已恢复
     */
    @Operation(summary = "从回收桶恢复")
    @PostMapping("/{id}/restore")
    public ReturnResult<Boolean> restore(@PathVariable("id") String id,
                                         @RequestParam(value = "userId", required = false, defaultValue = "") String userId) {
        FileCollabStore.FileCollab exist = collabStore.get(id);
        if (exist == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        if (!FileCollabStore.isOwner(exist, userId)) {
            return ReturnResult.illegal("只有创建者可以恢复该协同文档");
        }
        return ReturnResult.ok(collabStore.restore(id));
    }

    /**
     * 归档视图列表。
     *
     * @param userId  当前用户标识
     * @param keyword 关键字过滤（空 = 不过滤）
     * @return 已归档文档
     */
    @Operation(summary = "列出已归档协同文档")
    @GetMapping("/archived")
    public ReturnResult<List<Map<String, Object>>> listArchived(
            @RequestParam(value = "userId", required = false, defaultValue = "anonymous") String userId,
            @RequestParam(value = "keyword", required = false, defaultValue = "") String keyword) {
        String uid = userId == null || userId.isBlank() ? "anonymous" : userId;
        return ReturnResult.ok(collabStore.listArchived(uid, keyword)
                .stream().map(c -> toSummaryMap(c, uid)).toList());
    }

    /**
     * 回收桶视图列表。
     *
     * @param userId  当前用户标识
     * @param keyword 关键字过滤（空 = 不过滤）
     * @return 回收桶文档
     */
    @Operation(summary = "列出回收桶协同文档")
    @GetMapping("/trash")
    public ReturnResult<List<Map<String, Object>>> listTrashed(
            @RequestParam(value = "userId", required = false, defaultValue = "anonymous") String userId,
            @RequestParam(value = "keyword", required = false, defaultValue = "") String keyword) {
        String uid = userId == null || userId.isBlank() ? "anonymous" : userId;
        return ReturnResult.ok(collabStore.listTrashed(uid, keyword)
                .stream().map(c -> toSummaryMap(c, uid)).toList());
    }

    /**
     * 显式创建的目录列表（空目录也返回）。
     *
     * @return 目录路径列表（升序）
     */
    @Operation(summary = "列出协同目录")
    @GetMapping("/dirs")
    public ReturnResult<List<String>> listDirs() {
        return ReturnResult.ok(collabStore.listDirs());
    }

    /**
     * 新建协同目录。
     *
     * @param path 目录路径（如 {@code 项目A/台账}；空/根不可创建）
     * @return true = 新增成功（已存在返回 false）
     */
    @Operation(summary = "新建协同目录")
    @PostMapping("/dirs")
    public ReturnResult<Boolean> createDir(
            @RequestParam(value = "path", required = false, defaultValue = "") String path) {
        if (path == null || path.isBlank()) {
            return ReturnResult.illegal("目录名不能为空");
        }
        return ReturnResult.ok(collabStore.createDir(path));
    }

    /**
     * 删除协同目录（仅空目录可删）。
     *
     * @param path 目录路径
     * @return true = 已删除；非空目录返回错误提示
     */
    @Operation(summary = "删除协同目录")
    @DeleteMapping("/dirs")
    public ReturnResult<Boolean> deleteDir(
            @RequestParam(value = "path", required = false, defaultValue = "") String path) {
        if (path == null || path.isBlank()) {
            return ReturnResult.illegal("目录名不能为空");
        }
        if (!collabStore.deleteDir(path)) {
            return ReturnResult.illegal("目录不存在或不是空目录，无法删除");
        }
        return ReturnResult.ok(true);
    }

    /**
     * 重命名协同文档（可写即可改名）。
     *
     * @param id       协同文档号
     * @param userId   当前用户标识
     * @param fileName 新展示文件名（含扩展名）
     * @return 更新后的文档
     */
    @Operation(summary = "重命名协同文档")
    @PutMapping("/{id}/rename")
    public ReturnResult<Map<String, Object>> rename(
            @PathVariable("id") String id,
            @RequestParam(value = "userId", required = false, defaultValue = "") String userId,
            @RequestParam(value = "fileName", required = false, defaultValue = "") String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return ReturnResult.illegal("fileName 不能为空");
        }
        FileCollabStore.FileCollab exist = collabStore.get(id);
        if (exist == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        if (!FileCollabStore.canWrite(exist, userId)) {
            return ReturnResult.illegal("没有该协同文档的编辑权限，请联系创建者授权");
        }
        FileCollabStore.FileCollab updated = collabStore.rename(id, fileName);
        if (updated == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        return ReturnResult.ok(toSummaryMap(updated, userId));
    }

    /**
     * 复制协同文档（新文档，文件名追加「 副本」）。
     *
     * @param id     源协同文档号
     * @param userId 新文档创建者
     * @return 新文档
     */
    @Operation(summary = "复制协同文档")
    @PostMapping("/{id}/copy")
    public ReturnResult<Map<String, Object>> copy(
            @PathVariable("id") String id,
            @RequestParam(value = "userId", required = false, defaultValue = "anonymous") String userId) {
        FileCollabStore.FileCollab exist = collabStore.get(id);
        if (exist == null) {
            return ReturnResult.illegal("源协同文档不存在");
        }
        String uid = userId == null || userId.isBlank() ? "anonymous" : userId;
        // 复制要读到源内容，按写权限判定（与终端共享 canWrite 同口径）
        if (!FileCollabStore.canWrite(exist, uid)) {
            return ReturnResult.illegal("没有该协同文档的编辑权限，请联系创建者授权");
        }
        FileCollabStore.FileCollab copy = collabStore.duplicate(id, uid);
        if (copy == null) {
            return ReturnResult.illegal("源协同文档不存在");
        }
        return ReturnResult.ok(toSummaryMap(copy, uid));
    }

    /**
     * 协同文档历史记录（版本快照列表，新→旧）。
     *
     * @param id 协同文档号
     * @return 历史条目列表：{version, updatedAt, size, preview}
     */
    @Operation(summary = "协同文档历史记录")
    @GetMapping("/{id}/history")
    public ReturnResult<List<Map<String, Object>>> history(@PathVariable("id") String id) {
        List<FileCollabStore.SnapshotEntry> entries = collabStore.history(id);
        if (entries == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        return ReturnResult.ok(entries.stream()
                .map(FileCollabController::toHistoryMap).toList());
    }

    /**
     * 取指定版本的历史快照（管理员「回退」= 复制该版本出来成为一个新文件）。
     *
     * @param id      协同文档号
     * @param version 版本号
     * @return 该版本快照内容
     */
    @Operation(summary = "取指定版本的历史快照")
    @GetMapping("/{id}/history/{version}")
    public ReturnResult<Map<String, Object>> historyVersion(
            @PathVariable("id") String id,
            @PathVariable("version") long version) {
        FileCollabStore.SnapshotEntry entry = collabStore.versionAt(id, version);
        if (entry == null) {
            // 历史列表只保留最近 MAX_HISTORY 条：更早版本从内容寻址备份回读
            entry = collabStore.readBackup(id, version);
        }
        if (entry == null) {
            return ReturnResult.illegal("版本不存在或已超出保留范围");
        }
        return ReturnResult.ok(toHistoryMap(entry));
    }

    /**
     * 回退协同文档到指定版本（写成新版本，不删除任何历史）。
     *
     * <p>与 {@code POST /{id}/restore}（回收桶恢复）语义不同：这里是版本回退。
     * 源版本先查内存历史，超出 {@code FileCollabStore.MAX_HISTORY} 时回落
     * 内容寻址备份；回退本身也是一次普通保存，会推送 SSE 并进入历史，
     * 因此可以被再次回退。</p>
     *
     * <p><b>回退前必须重置实时协同房间。</b>hub 日志是「基于当前内容」的操作序列，
     * 回退把内容整体换掉后，旧日志里的操作再重放就会把回退后的文档写坏；
     * 重置后新加入者以 {@code snapshotSeq=0} 从回退内容起步。在线客户端会收到
     * reset 错误并被 SSE 的 restore 事件触发整份重拉。</p>
     *
     * @param id      协同文档号
     * @param version 要回退到的版本号
     * @param userId  操作者用户标识（写权限校验）
     * @return 回退后的文档（版本号为当前版本 +1）
     */
    @Operation(summary = "回退协同文档到指定版本")
    @PostMapping("/{id}/versions/{version}/restore")
    public ReturnResult<Map<String, Object>> restoreVersion(
            @PathVariable("id") String id,
            @PathVariable("version") long version,
            @RequestParam(value = "userId", required = false, defaultValue = "") String userId) {
        FileCollabStore.FileCollab exist = collabStore.get(id);
        if (exist == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        if (!FileCollabStore.canWrite(exist, userId)) {
            return ReturnResult.illegal("没有该协同文档的编辑权限，请联系创建者授权");
        }
        FileCollabStore.SnapshotEntry entry = collabStore.versionAt(id, version);
        if (entry == null) {
            entry = collabStore.readBackup(id, version);
        }
        if (entry == null) {
            return ReturnResult.illegal("版本不存在或已超出保留范围");
        }
        // 先重置房间再写内容：旧操作日志基于回退前内容，不能留给新客户端当 base 重放
        collabHub.reset(id);
        FileCollabStore.FileCollab updated = collabStore.restoreVersion(id, entry.snapshot());
        if (updated == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        MODULE_LOG.info("协同文档回退: id={} from=v{} to=v{} user={}",
                id, version, updated.version(), userId);
        return ReturnResult.ok(toSummaryMap(updated, userId));
    }

    /**
     * 历史条目转 Map（含快照内容，供回退复制用）。
     *
     * @param entry 历史条目
     * @return Map 快照
     */
    private static Map<String, Object> toHistoryMap(FileCollabStore.SnapshotEntry entry) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", entry.version());
        m.put("updatedAt", entry.updatedAt());
        m.put("snapshot", entry.snapshot() == null ? "" : entry.snapshot());
        m.put("size", bytesOf(entry.snapshot()));
        return m;
    }

    /**
     * 快照对应的真实文件字节数（文件大小展示用）。
     *
     * <p>office-engine 之后 excel / word 快照是 {@code ooxml1:<base64>}，
     * 直接按字符串长度算会虚高约 33%（Base64 膨胀）；这里识别前缀后按解码长度算，
     * 不真正解码，避免大快照逐个分配内存。历史格式（Univer JSON / HTML / 纯文本）
     * 没有前缀，仍按 UTF-8 字符串长度。</p>
     *
     * @param snapshot 快照
     * @return 字节数
     */
    private static long bytesOf(String snapshot) {
        if (snapshot == null) {
            return 0;
        }
        if (snapshot.startsWith(OOXML_SNAPSHOT_PREFIX)) {
            return base64DecodedLength(snapshot.substring(OOXML_SNAPSHOT_PREFIX.length()));
        }
        return snapshot.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }

    /**
     * Base64 正文的解码后字节数（只算长度，不分配）。
     *
     * @param body Base64 字符串
     * @return 解码后字节数
     */
    private static long base64DecodedLength(String body) {
        if (StringUtils.isEmpty(body)) {
            return 0;
        }
        int padding = 0;
        if (body.endsWith("==")) {
            padding = 2;
        } else if (body.endsWith("=")) {
            padding = 1;
        }
        return Math.max(0L, (long) body.length() * 3L / 4L - padding);
    }

    /**
     * 实时协同下行流（SSE）：接收 hub 定序后的 {@code welcome / batch / presence / join / leave}
     * 以及本连接专属的 {@code error}。
     *
     * <p>为什么下行不用 WebSocket：本服务守住「8082 单端口单实例」，SSE 是一条普通
     * HTTP 长连接，网关 / 反向代理 / 鉴权过滤器都不需要额外开洞；上行用独立 POST，
     * 两条请求通过 {@code clientId} 关联。协议内容仍然是 office-engine 原生的
     * {@code HubMsg}，没有自造格式。</p>
     *
     * @param id       协同文档号
     * @param clientId 前端生成的连接标识（同一编辑器实例内稳定）
     * @return SSE 流
     */
    @Operation(summary = "实时协同下行流（SSE）")
    @GetMapping(value = "/{id}/hub", produces = org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE)
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter hubEvents(
            @PathVariable("id") String id,
            @RequestParam(value = "clientId") String clientId) {
        org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter =
                new org.springframework.web.servlet.mvc.method.annotation.SseEmitter(0L);
        FileCollabStore.FileCollab collab = collabStore.get(id);
        HubStream stream = new HubStream(emitter);
        if (collab == null) {
            stream.sendError("协同文档不存在");
            emitter.complete();
            return emitter;
        }
        String key = hubKey(id, clientId);
        // 同一 clientId 重连：旧连接（如果有）先摘掉，避免房间里的幽灵站点
        HubStream previous = hubStreams.put(key, stream);
        if (previous != null) {
            previous.close();
        }
        // 先提交响应头：客户端 fetch 解析到响应后才发 hello，握手不能等
        stream.sendEvent("open", "{}");
        com.chua.common.support.task.timer.TimerTask pingHandle =
                uploadTaskManager.heartbeat(ignored -> stream.sendEvent("ping", "ok"),
                        HUB_PING_INTERVAL_SECONDS);
        Runnable cleanup = () -> {
            try {
                uploadTaskManager.cancelHeartbeat(pingHandle);
            } catch (Exception ignored) {
                // 取消句柄失败可忽略
            }
            hubStreams.remove(key, stream);
            stream.close();
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(t -> cleanup.run());
        return emitter;
    }

    /**
     * 实时协同上行：客户端消息（{@code hello / ops / presence}）。
     *
     * <p><b>写权限在这里兜底。</b>前端只读用户虽然挂载了协同层（为了看到在线
     * 光标），但服务端不接受它提交的操作：直接回 {@code error}，不写日志、不广播。
     * 只靠前端 {@code editable:false} 是拦不住手工构造的请求的。</p>
     *
     * @param id       协同文档号
     * @param clientId 编辑器实例标识
     * @param userId   当前用户标识（写权限校验）
     * @param body     ClientMsg JSON
     * @return 受理结果
     */
    @Operation(summary = "实时协同上行（ClientMsg）")
    @PostMapping("/{id}/hub")
    public ReturnResult<Map<String, Object>> hubReceive(
            @PathVariable("id") String id,
            @RequestParam(value = "clientId") String clientId,
            @RequestParam(value = "userId", required = false, defaultValue = "") String userId,
            @RequestBody(required = false) com.fasterxml.jackson.databind.JsonNode body) {
        FileCollabStore.FileCollab collab = collabStore.get(id);
        if (collab == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        // 直接接收 JSON 树：客户端发的是 application/json 对象，
        // 若声明成 String，Spring 的消息转换器会因为「对象转字符串」而 500。
        com.fasterxml.jackson.databind.JsonNode msg = body;
        if (msg == null || msg.isNull() || !msg.isObject()) {
            return ReturnResult.illegal("消息体不是合法 JSON");
        }
        HubStream stream = hubStreams.get(hubKey(id, clientId));
        if (stream == null) {
            return ReturnResult.illegal("hub 下行流未建立，请刷新后重试");
        }
        String type = msg.path("t").asText("");
        if ("ops".equals(type) && !FileCollabStore.canWrite(collab, userId)) {
            stream.sendError("没有该协同文档的编辑权限，操作已被拒绝");
            Map<String, Object> rejected = new LinkedHashMap<>();
            rejected.put("accepted", false);
            return ReturnResult.ok(rejected);
        }
        if ("hello".equals(type)) {
            // 重连：替换旧的 hub 连接（旧连接的 leave 会先广播，站点号由 hub 复用）
            stream.replaceConnection(collabHub.connect(id, stream::sendMessage));
        }
        FileCollabHub.HubConnection connection = stream.connection();
        if (connection == null) {
            stream.sendError("尚未完成协同握手");
            return ReturnResult.illegal("尚未完成协同握手");
        }
        connection.receive(msg);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accepted", true);
        return ReturnResult.ok(result);
    }

    /**
     * 房间状态：新客户端用 {@code snapshotSeq} 作为 {@code base}。
     *
     * @param id 协同文档号
     * @return {@code {seq, snapshotSeq, start, logSize, peers, version}}
     */
    @Operation(summary = "实时协同房间状态")
    @GetMapping("/{id}/hub/state")
    public ReturnResult<Map<String, Object>> hubState(@PathVariable("id") String id) {
        FileCollabStore.FileCollab collab = collabStore.get(id);
        if (collab == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        Map<String, Object> state = collabHub.state(id);
        state.put("version", collab.version());
        return ReturnResult.ok(state);
    }

    /**
     * 连接存活探针：判断某个 {@code clientId} 的下行流是否还挂在**当前进程**上。
     *
     * <p><b>为什么需要它。</b>后端重启后，浏览器这一侧的 SSE socket 可能被反向代理
     * 一直挂着不关闭：客户端收不到 {@code close}，页面还显示「协同在线」，但上行
     * POST 已经打到新进程而新进程没有这条流。前端每 5s 探一次，拿到 {@code false}
     * 就立刻重建下行流，不用等用户先敲键盘、也不用等 ping 超时。</p>
     *
     * @param id       协同文档号
     * @param clientId 连接标识
     * @return {@code {alive}}
     */
    @Operation(summary = "实时协同连接存活探针")
    @GetMapping("/{id}/hub/alive")
    public ReturnResult<Map<String, Object>> hubAlive(
            @PathVariable("id") String id,
            @RequestParam(value = "clientId") String clientId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("alive", hubStreams.containsKey(hubKey(id, clientId)));
        return ReturnResult.ok(result);
    }

    /**
     * 单独登记快照（保存链路已经带上 {@code hubSeq}，这里是补登记入口）。
     *
     * @param id   协同文档号
     * @param body {@code {seq, ctx}}
     * @return 登记结果
     */
    @Operation(summary = "登记实时协同快照")
    @PostMapping("/{id}/hub/snapshot")
    public ReturnResult<Map<String, Object>> hubSnapshot(
            @PathVariable("id") String id,
            @RequestBody(required = false) com.fasterxml.jackson.databind.JsonNode body) {
        FileCollabStore.FileCollab collab = collabStore.get(id);
        if (collab == null) {
            return ReturnResult.illegal("协同文档不存在");
        }
        com.fasterxml.jackson.databind.JsonNode msg = body;
        if (msg == null || msg.isNull() || !msg.isObject()) {
            return ReturnResult.illegal("消息体不是合法 JSON");
        }
        long seq = msg.path("seq").asLong(0L);
        com.fasterxml.jackson.databind.JsonNode ctxNode = msg.get("ctx");
        boolean accepted = collabHub.registerSnapshot(id, seq,
                collabHub.parseContext(ctxNode == null ? null : ctxNode.toString()));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accepted", accepted);
        result.put("snapshotSeq", collabHub.state(id).get("snapshotSeq"));
        return ReturnResult.ok(result);
    }

    /**
     * 协同下行流 key。
     *
     * @param id       文档号
     * @param clientId 连接标识
     * @return key
     */
    private static String hubKey(String id, String clientId) {
        return id + '\u0000' + (clientId == null ? "" : clientId);
    }

    /**
     * 单条 hub 下行流：包一层 SseEmitter，保证并发写不会交错。
     */
    private final class HubStream {

        /**
         * SSE 发射器
         */
        private final org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter;

        /**
         * 当前 hub 连接（未握手为 null）
         */
        private volatile FileCollabHub.HubConnection connection;

        /**
         * 写锁
         */
        private final Object sendLock = new Object();

        /**
         * 构造。
         *
         * @param emitter SSE 发射器
         */
        HubStream(org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter) {
            this.emitter = emitter;
        }

        /**
         * 当前连接。
         *
         * @return 连接；未握手为 null
         */
        FileCollabHub.HubConnection connection() {
            return connection;
        }

        /**
         * 替换连接（重连时旧连接先关）。
         *
         * @param next 新连接
         */
        void replaceConnection(FileCollabHub.HubConnection next) {
            FileCollabHub.HubConnection previous = this.connection;
            this.connection = next;
            if (previous != null && previous != next) {
                try {
                    previous.close();
                } catch (Exception ignored) {
                    // 旧连接已断时关闭失败可忽略
                }
            }
        }

        /**
         * 发送 hub 消息（{@code HubMsg} 原样 JSON）。
         *
         * @param msg 消息对象
         */
        void sendMessage(Object msg) {
            sendEvent("msg", collabHub.toJson(msg));
        }

        /**
         * 发送错误消息（只给本连接）。
         *
         * @param message 文案
         */
        void sendError(String message) {
            Map<String, Object> msg = new LinkedHashMap<>();
            msg.put("t", "error");
            msg.put("message", message);
            sendMessage(msg);
        }

        /**
         * 发送命名事件。
         *
         * @param name 事件名
         * @param data 数据
         */
        void sendEvent(String name, String data) {
            synchronized (sendLock) {
                try {
                    // 显式声明 text/plain：否则 String 会交给 JSON 转换器，
                    // 输出成 data:"{...}"（整段被引号包住），前端 JSON.parse 得到字符串而不是对象。
                    emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event()
                            .name(name).data(data, org.springframework.http.MediaType.TEXT_PLAIN));
                } catch (Exception e) {
                    // 连接已断：关闭连接让房间里及时发 leave
                    close();
                    try {
                        emitter.complete();
                    } catch (Exception ignored) {
                        // 已完成
                    }
                }
            }
        }

        /**
         * 关闭连接（幂等）。
         */
        void close() {
            FileCollabHub.HubConnection current = connection;
            connection = null;
            if (current != null) {
                try {
                    current.close();
                } catch (Exception ignored) {
                    // 关闭失败可忽略
                }
            }
        }
    }

    /**
     * SSE 实时推送：协同文档变更（保存快照 / 权限变更）即时下发。
     *
     * <p>事件约定：</p>
     * <ul>
     *   <li>{@code init} —— 连接建立后先发一次文档当前版本；</li>
     *   <li>{@code changed} —— 文档更新（携带最新版本号，客户端据此拉快照）；</li>
     *   <li>{@code ping} —— 30 秒心跳，防止代理层断开空闲连接。</li>
     * </ul>
     *
     * <p>实现说明：本协同为轻量级（快照式），SSE 只做「变更通知」，
     * 不承载编辑操作本身——客户端收到 {@code changed} 后拉最新快照重放。</p>
     *
     * <p><b>变更通知从哪来</b>：{@link FileCollabStore} 在每次写入成功后广播
     * {@link FileCollabStore.CollabChange}，本端点把它转成 SSE 事件推给订阅者。
     * 订阅时按 id 过滤：同一条流只关心自己打开的那个文档。</p>
     *
     * @param id 协同文档号
     * @return SSE 流
     */
    @Operation(summary = "协同变更实时推送（SSE）")
    @GetMapping(value = "/{id}/events", produces = org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE)
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter events(
            @PathVariable("id") String id) {
        org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter =
                new org.springframework.web.servlet.mvc.method.annotation.SseEmitter(0L);
        // 心跳：30 秒一次，复用时间轮（UploadTaskManager 的 heartbeat 通道），
        // 不另建调度线程；连接关闭时取消句柄。
        java.util.function.Consumer<String> pinger = ping -> {
            try {
                emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event()
                        .name("ping").data("ok"));
            } catch (Exception e) {
                emitter.complete();
            }
        };
        com.chua.common.support.task.timer.TimerTask pingHandle =
                uploadTaskManager.heartbeat(pinger, PING_INTERVAL_SECONDS);
        // 变更通知：存储层写入成功后回调这里，转成 changed 事件
        java.util.function.Consumer<FileCollabStore.CollabChange> changeListener = change -> {
            if (change == null || !id.equals(change.id())) {
                return;
            }
            try {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("id", change.id());
                payload.put("version", change.version());
                payload.put("updatedAt", change.updatedAt());
                payload.put("kind", change.kind());
                emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event()
                        .name("changed").data(payload));
            } catch (Exception e) {
                // 连接已断：让 emitter 走完，onCompletion 会清理监听器
                emitter.complete();
            }
        };
        collabStore.addListener(changeListener);
        Runnable cleanup = () -> {
            try {
                uploadTaskManager.cancelHeartbeat(pingHandle);
            } catch (Exception ignored) {
                // 取消句柄失败可忽略
            }
            try {
                collabStore.removeListener(changeListener);
            } catch (Exception ignored) {
                // 移除监听器失败可忽略
            }
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(t -> cleanup.run());
        try {
            FileCollabStore.FileCollab collab = collabStore.get(id);
            Map<String, Object> init = new LinkedHashMap<>();
            init.put("id", id);
            init.put("version", collab == null ? 0 : collab.version());
            init.put("updatedAt", collab == null ? 0 : collab.updatedAt());
            emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event()
                    .name("init").data(init));
        } catch (Exception e) {
            emitter.complete();
            cleanup.run();
        }
        return emitter;
    }

    /**
     * 解析逗号分隔的用户 id 集合。
     *
     * @param userIds 原始字符串（可为空）
     * @return 去空去重的用户 id 集合
     */
    private static Set<String> parseUserIds(String userIds) {
        if (userIds == null || userIds.isBlank()) {
            return new java.util.LinkedHashSet<>();
        }
        Set<String> result = new java.util.LinkedHashSet<>();
        for (String item : userIds.split(",")) {
            String trimmed = item.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    /**
     * 协同文档转 Map（前端统一结构）。
     *
     * <p>额外下发 {@code canWrite} / {@code isOwner}：字段口径与终端共享
     * {@code TerminalShareController#toMap} 完全一致，前端据此决定「权限 /
     * 重命名 / 删除」等入口是否可用，而不是自己再猜一遍规则。</p>
     *
     * @param collab 协同文档
     * @param userId 当前用户标识（用于计算权限位；null/空 = 匿名）
     * @return Map 快照
     */
    private Map<String, Object> toMap(FileCollabStore.FileCollab collab, String userId) {
        Map<String, Object> m = toSummaryMap(collab, userId);
        m.put("snapshot", collab.snapshot() == null ? "" : collab.snapshot());
        return m;
    }

    /**
     * 协同文档转「摘要 Map」（<b>不含快照</b>）。
     *
     * <p><b>为什么列表必须用摘要。</b>此前 {@code /list} 用的是含快照的完整结构，
     * 于是打开协同管理页要把**每一个**协同文档的整份内容都传下来：一个 Univer 工作簿
     * 快照动辄几百 KB，十几个文档就是几 MB 的 JSON —— 打开慢、内存高、Vue 还要接管
     * 这些大字符串。列表本身只需要元信息（名称/时间/版本/大小/权限），
     * 内容由「打开/预览/下载」时按 id 单独取（{@code GET /v1/file-collab/{id}}）。</p>
     *
     * <p>同理，{@code create/save/rename/access/copy} 的响应也走摘要：调用方只用
     * {@code id}/{@code version}，把刚存上去的快照再回传一遍等于把保存流量翻倍。</p>
     *
     * @param collab 协同文档
     * @param userId 当前用户标识（用于计算权限位；null/空 = 匿名）
     * @return Map 摘要（含 size，不含 snapshot）
     */
    private Map<String, Object> toSummaryMap(FileCollabStore.FileCollab collab, String userId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", collab.id());
        m.put("bucket", collab.bucket());
        m.put("objectKey", collab.objectKey());
        m.put("fileName", collab.fileName());
        m.put("owner", collab.owner());
        m.put("visibility", collab.visibility().name());
        m.put("allowedUserIds", collab.allowedUserIds());
        m.put("createdAt", collab.createdAt());
        m.put("updatedAt", collab.updatedAt());
        m.put("version", collab.version());
        m.put("path", collab.path());
        m.put("type", collab.type());
        // 文件大小：快照 UTF-8 字节数（卡片展示用；不需要把内容传下去）
        m.put("size", bytesOf(collab.snapshot()));
        m.put("canWrite", FileCollabStore.canWrite(collab, userId));
        m.put("isOwner", FileCollabStore.isOwner(collab, userId));
        // 归档 / 回收桶时间戳：常规列表里恒为 0；前端视图据此显示「归档于 / 删除于」
        m.put("archivedAt", collabStore.archivedAt(collab.id()));
        m.put("deletedAt", collabStore.trashedAt(collab.id()));
        return m;
    }
}