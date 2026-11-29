package com.chua.starter.ai.support.manage.service;

import com.chua.common.support.ai.chat.route.RouteTarget;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.utils.CollectionUtils;
import com.chua.common.support.utils.StringUtils;
import com.chua.deeplearning.support.engine.ModelHardwareFilter;
import com.chua.deeplearning.support.engine.ModelRegistry;
import com.chua.starter.account.channel.service.AccountChannelModelDirectoryContributor;
import com.chua.starter.account.channel.service.AccountChannelService;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.ai.support.chat.MagpieRouteSource;
import com.chua.starter.ai.support.chat.ModelClientResolver;
import com.chua.starter.ai.support.service.AiModelCatalogService;
import com.chua.starter.ai.support.util.ProviderRouteTargets;
import com.chua.starter.account.channel.support.ChannelModelDirectoryRequest;
import com.chua.starter.common.support.channel.KeylessMediaChannel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.*;
import static com.chua.starter.account.channel.support.AccountChannelPlatforms.isWebPlatform;

/** AI 自有的本地模型与聚合路由目录，只提供读取结果，不写渠道资产。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AiChannelModelDirectoryContributor implements AccountChannelModelDirectoryContributor {
    private final AccountChannelService accountChannelService;
    private final ModelClientResolver modelClientResolver;
    private final MagpieRouteSource magpieRouteSource;
    private final AiModelCatalogService aiModelCatalogService;
    private final OnnxExternalDirectoryService onnxExternalDirectoryService;

    /** 保留 ONNX 优先、Web 先于免费路由目录的原分支顺序。 */
    @Override
    public boolean supports(ChannelModelDirectoryRequest request) {
        String platform = request.platform();
        return (platform != null && platform.toLowerCase().contains("onnx"))
                || (!isWebPlatform(platform) && ProviderRouteTargets.isFreeChannel(platform));
    }

    /** 目录扩展不承担导入规则、持久化或资产事务。 */
    @Override
    public Map<String, Object> fetch(ChannelModelDirectoryRequest request) {
        if (request.platform() != null && request.platform().toLowerCase().contains("onnx")) {
            return fetchLocalModelsFromFacade();
        }
        return fetchFreeChannelRoutes(request.providerId(), request.extra());
    }

    /** 保留 ONNX/GGUF 虚拟供应商在没有渠道行时仍可列目录的语义。 */
    @Override
    public Map<String, Object> fetchVirtual(String providerId) {
        if (AiChannelModelViewContributor.isOnnxProvider(providerId)) return fetchLocalModelsFromFacade();
        if (providerId != null && "gguf".equalsIgnoreCase(providerId.trim())) return fetchGgufModelsFromFacade();
        return null;
    }

    /**
     * 免费渠道（free-channel）拉模型：返回路由表 {@code extra.routes} 的模型/前缀键清单。
     *
     * <p>免费渠道是纯路由聚合，没有真实上游目录可拉；模型清单即路由键（如
     * {@code glm-4.7}、{@code kilo}），用户选中哪个键，请求就路由到对应的
     * baseUrl —— 对应 {@code FreeChannelChatClient.route(model)} 的命中键。</p>
     *
     * <p>{@code default} 键是兜底路由，不是可选择的模型，返回时剔除。
     * 未配置 {@code routes} 时返回空清单 + 提示，不抛错。</p>
     *
     * <p>每行补充路由表节点提供的上游信息（provider / baseUrl / authScheme）；
     * 语义交给前端的 {@code describeFetchRow} 渲染成行内小字，让用户看到这一行
     * 实际走哪个上游通道，而不是只看到裸路由键。</p>
     *
     * @param extra 供应商扩展配置（{@code extra.routes}）
     * @return { models: [...], hint?: 字符串 }；形态与其它供应商拉取一致
     */
    private Map<String, Object> fetchFreeChannelRoutes(String providerId, Map<String, Object> extra) {
        Map<String, RouteTarget> routes = ProviderRouteTargets.fromExtra(extra);
        // 与运行时同源：FreeChannelChatClient 用的就是 ModelClientResolver#mergedRoutes
        // （静态 extra.routes + 从渠道管理动态收集的 OAuth 渠道路由 + Magpie）。
        // 拉取列表若只读 extra.routes，就会出现「渠道管理里 82 个模型、这里只看到 2 个」。
        if (providerId != null && !providerId.isBlank()) {
            try {
                SysAccountChannel channelProvider = accountChannelService.require(providerId);
                routes = modelClientResolver.mergedRoutes(
                        channelProvider, com.chua.starter.ai.support.chat.ModelClientResolver.ownerScopeOf(channelProvider));
            } catch (Exception e) {
                // 必须 WARN：退回 extra.routes 只会给出静态那几条路由（实测 2 条），
                // 用户在界面上看到的就是「渠道里明明有 80+ 个模型，这里只拉到 2 个」。
                // 之前打 DEBUG，日志被 INFO 级别吞掉，排查时只能看到结果不对劲，
                // 看不到「合并路由失败」这个真正原因。
                log.warn("[Provider] 合并渠道路由失败，已退回 extra.routes（模型清单会明显变少）: {}",
                        e.toString());
            }
        }
        List<Map<String, Object>> models = new ArrayList<>(8);
        if (routes != null) {
            // 渠道前缀键（平台名，如 OPENCODE / KILO）也是路由键，但它只是「该渠道任意模型」
            // 的前缀兜底，不是可选模型；混在模型列表里会让人以为有个叫 OPENCODE 的模型。
            java.util.Set<String> channelPlatformKeys = new java.util.HashSet<>();
            try {
                for (SysAccountChannel p : accountChannelService.listByAuthScheme("oauth")) {
                    if (p.getPlatform() != null && !p.getPlatform().isBlank()) {
                        channelPlatformKeys.add(p.getPlatform().trim().toLowerCase(java.util.Locale.ROOT));
                    }
                }
            } catch (Exception e) {
                log.debug("[Provider] 读取渠道平台键失败（不影响模型列表）: {}", e.getMessage());
            }
            // 静态 extra.routes 里显式写下的键一律保留：它们可能正好与渠道平台同名
            // （例如 kilo 渠道 + extra.routes 里的 kilo 路由），那是管理员明确要暴露的入口。
            // 注意必须按**原样大小写**判断：平台键是 KILO，静态键是 kilo，两者不同名。
            Map<String, RouteTarget> staticRoutes = ProviderRouteTargets.fromExtra(extra);
            for (Map.Entry<String, RouteTarget> entry : routes.entrySet()) {
                String key = entry.getKey();
                // default 是兜底路由，不作为可选模型暴露
                if ("default".equalsIgnoreCase(key)) {
                    continue;
                }
                // 渠道前缀键同样跳过，但静态路由显式声明的不动（见 staticRoutes 注释）
                String lowerKey = key.trim().toLowerCase(java.util.Locale.ROOT);
                if (channelPlatformKeys.contains(lowerKey) && (staticRoutes == null || !staticRoutes.containsKey(key))) {
                    continue;
                }
                RouteTarget target = entry.getValue();
                Map<String, Object> m = new LinkedHashMap<>(7);
                // 路由表节点信息：这一行实际路由到的上游提供商（后端状态色、
                // 前端通道徽标都靠它，不是裸路由键）
                m.put("id", key);
                m.put("name", key);
                m.put("provider", target.getProvider());
                m.put("baseUrl", target.getBaseUrl());
                m.put("authScheme", target.getAuthScheme());
                m.put("tasks", inferTasks(key));
                m.put("traits", List.of("streaming"));
                m.put("description", describeRouteTarget(key, target));
                // 免登录渠道路由键即运行时可用集合：路由表只收录已启用的渠道模型
                // （AccountChannelRouteSource 按 listEnabled() 注册），出现在这里就代表可用。
                // 导入按启用落库，避免「导入即停用」把模型管理各下拉过滤得只剩手工启用过的模型。
                m.put("enabled", true);
                models.add(m);
            }
        }
        // Magpie 网关的模型目录由网关自己维护、不落库：拉取时并入当前可用模型。
        // 与路由合并口径一致——已由 extra.routes 显式登记的 id 不重复添加。
        java.util.Set<String> seenIds = new HashSet<>();
        for (Map<String, Object> m : models) {
            seenIds.add(String.valueOf(m.get("id")));
        }
        try {
            for (Map<String, Object> row : magpieRouteSource.modelRows("_free")) {
                String id = String.valueOf(row.get("id"));
                if (!seenIds.add(id)) {
                    continue;
                }
                Object upstream = row.get("provider");
                Map<String, Object> m = new LinkedHashMap<>(7);
                m.put("id", id);
                m.put("name", row.get("name"));
                m.put("provider", MagpieRouteSource.CHANNEL);
                m.put("baseUrl", row.get("baseUrl"));
                m.put("authScheme", "api_key");
                m.put("tasks", inferTasks(id));
                m.put("traits", List.of("streaming"));
                m.put("description", "Magpie 网关"
                        + (upstream == null ? "" : " · 上游 " + upstream)
                        + (row.get("baseUrl") == null ? "" : " · " + row.get("baseUrl")));
                // 与路由键行同口径：进入免登录目录即代表可用，导入按启用落库
                m.put("enabled", true);
                models.add(m);
            }
        } catch (Exception e) {
            log.debug("[Provider] 并入 Magpie 网关模型失败: {}", e.getMessage());
        }
        // 免登录生成类渠道（文生图 / 文生视频）：duckduckgo / pollinations 等渠道的产出模型
        // 不在聊天路由表里（FreeChannelChatClient 只跑对话），但用户要的是「免费渠道下能看到
        // 所有渠道的全部 chat 与 image 模型」。这里按渠道实现各自声明的 tasks 补进行目录，
        // 出图模型才不会被当成对话模型或直接缺席。
        appendKeylessMediaModels(models, seenIds);
        Map<String, Object> out = new LinkedHashMap<>(4);
        out.put("models", models);
        out.put("route_keys", true);
        if (models.isEmpty()) {
            out.put("hint", "暂无可用模型：请先在渠道管理启用模型，或检查上游渠道连接后重试");
        }
        return out;
    }

    /**
     * 把免登录生成类渠道（文生图 / 文生视频）的内置模型并入免费渠道目录。
     *
     * <p>这些渠道不出现在聊天路由表里：免费渠道客户端只负责对话路由，出图 / 出视频
     * 由账号模块的 {@code ImageChannelProvider} / {@code VideoChannelProvider} 直接执行。
     * 但「从供应商获取模型」是模型目录，用户要在免费渠道下看到渠道管理里的<b>全部</b>
     * chat 与 image 模型，因此这里按渠道声明的 {@code tasks} 补挂目录行：
     * 例如 {@code image-pollinations} 的 {@code flux} / {@code turbo} 会以
     * {@code image_generation} 能力出现，而不是缺席或被误标成对话模型。</p>
     *
     * <p>去重沿用调用方传入的 {@code seenIds}：聊天路由或 Magpie 已经给出的同名模型
     * 不再重复追加（同一模型有两份目录行会让批量录入产生重复行）。</p>
     *
     * @param models  已收集的模型行（原地追加）
     * @param seenIds 已出现的模型标识（原地更新）
     */
    private void appendKeylessMediaModels(List<Map<String, Object>> models, Set<String> seenIds) {
        Map<String, KeylessMediaChannel> channels;
        try {
            channels = ServiceProvider.of(KeylessMediaChannel.class).list();
        } catch (Exception e) {
            log.debug("[Provider] 免登录生成类渠道未接入: {}", e.getMessage());
            return;
        }
        if (channels == null || channels.isEmpty()) {
            return;
        }
        for (KeylessMediaChannel channel : channels.values()) {
            if (channel == null || StringUtils.isBlank(channel.channel())) {
                continue;
            }
            List<Map<String, Object>> rows;
            try {
                rows = channel.listModels();
            } catch (Exception e) {
                // 单个渠道取模型失败不影响其它渠道的目录
                log.debug("[Provider] 生成类渠道 {} 模型清单读取失败: {}", channel.channel(), e.getMessage());
                continue;
            }
            if (CollectionUtils.isEmpty(rows)) {
                continue;
            }
            String source = StringUtils.isBlank(channel.extension()) ? channel.channel() : channel.extension();
            List<String> tasks = channel.tasks();
            for (Map<String, Object> row : rows) {
                Object rawId = row == null ? null : row.get("id");
                if (rawId == null || StringUtils.isBlank(String.valueOf(rawId))) {
                    continue;
                }
                String id = String.valueOf(rawId).trim();
                if (!seenIds.add(id)) {
                    continue;
                }
                // modelName 必须落到模型标识（id）：批量录入按 modelName 建行，
                // 用展示名（如「Flux（默认）」）入库会得到一条永远路由不到的模型。
                // 展示名改放描述，列表里仍能看到人可读的名称。
                Object rawName = row.get("name");
                String modelLabel = rawName == null ? "" : String.valueOf(rawName).trim();
                Map<String, Object> m = new LinkedHashMap<>(8);
                m.put("id", id);
                m.put("name", id);
                m.put("provider", source);
                m.put("baseUrl", "");
                m.put("authScheme", "none");
                m.put("tasks", CollectionUtils.isEmpty(tasks) ? List.of("chat") : tasks);
                // 生成类模型不是流式对话能力，只有上游行显式给出 traits 才带
                m.put("traits", row.get("traits") instanceof List<?> traits ? traits : List.of());
                m.put("description", modelLabel.isEmpty() || modelLabel.equals(id)
                        ? channel.displayName() : channel.displayName() + " · " + modelLabel);
                // 与路由键行同口径：免登录渠道目录行 = 平台声明的能力集合，导入按启用落库，
                // 避免出图/出视频/3D 模型「导入即停用」而被模型下拉过滤
                m.put("enabled", true);
                models.add(m);
            }
        }
    }

    /**
     * 免费渠道行内描述：这条路由通往的上游 provider 与地址。
     *
     * <p>文本直接落到模型行的 {@code description} 字段，前端 {@code describeFetchRow}
     * 取到它后在模型名下方渲染一行小字；没有描述信息时返回空串，前端不渲染。</p>
     *
     * @param key    路由键（线程缺失 provider 时的兜底标识）
     * @param target 路由目标
     * @return 描述文本（provider · baseUrl，鉴权方案存在时一并给出）
     */
    private String describeRouteTarget(String key, RouteTarget target) {
        if (target == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(target.getProvider() != null ? target.getProvider() : key);
        String baseUrl = target.getBaseUrl();
        if (baseUrl != null && !baseUrl.isBlank()) {
            sb.append(" · ").append(baseUrl);
        }
        String scheme = target.getAuthScheme();
        if (scheme != null && !scheme.isBlank() && !"none".equalsIgnoreCase(scheme)) {
            sb.append(" · ").append(scheme);
        }
        return sb.toString();
    }

    /**
     * canonical Dir
     * @param raw 字符串
     * @return 返回值
    */
    private static String canonicalDir(String raw) {
        return com.chua.starter.ai.support.manage.service.OnnxExternalDirectoryService.canonicalDir(raw);
    }

        /**
     * 通过本地模型门面拉取 ONNX 模型清单。
     *
     * <p>ONNX 提供商的"凭证"是本地模型路径而非远程 Key，没有可拉取的远程目录，
     * 因此不能走 HTTP 拉取；改为按平台类型分发给本地模型门面
     * （{@code AiModelCatalogService}，底层为 {@code ModelRegistry} SPI 注册表），
     * 与其它提供商的「从提供商获取」体验保持一致。</p>
     *
     * <p>只返回用户可见范围内的模型，避免把整个注册表（上百个未下载模型）全列出来：</p>
     * <ul>
     *   <li>外部目录模型：仅返回「绑定外部目录」中登记过的路径</li>
     *   <li>内置模型：仅在模型文件已就绪时返回</li>
     * </ul>
     *
     * @return 与上游一致的 models 结构（{@code name}/{@code modelName}）并附带 onnx 专有字段
     */
    public Map<String, Object> fetchLocalModelsFromFacade() {
        List<Map<String, Object>> models = listVisibleLocalModels();
        Map<String, Object> out = new LinkedHashMap<>(4);
        out.put("models", models);
        return out;
    }

    /**
     * 通过本地模型注册表拉取 GGUF 模型清单。
     *
     * <p>GGUF 提供商与 ONNX 一样没有可拉取的远程目录：模型元数据由 jitllm 的
     * GGUF 注册器经 SPI 集中登记进 {@code ModelRegistry}，这里直接枚举注册表中
     * {@code .gguf} 条目并按本机硬件过滤（{@code ModelHardwareFilter}），
     * 只返回当前机器跑得动的模型，避免用户选中后运行即 OOM/崩溃。</p>
     *
     * @return 与上游一致的 models 结构（{@code name}/{@code modelName}）并附带 gguf 专有字段
     */
    public Map<String, Object> fetchGgufModelsFromFacade() {
        Map<String, Object> out = new LinkedHashMap<>(4);
        out.put("models", listGgufModels());
        return out;
    }

    /**
     * 列出当前硬件可运行的 GGUF 模型（gguf 提供商的模型目录）。
     *
     * <p>数据来源是 {@code ModelRegistry} SPI 注册表；权重是否已下载不影响目录展示
     * （{@code available} 恒为 false，下载/放置动作由用户完成），但硬件跑不动的模型
     * 直接不进目录（后端自动过滤，前端无需再判）。</p>
     *
     * @return 模型条目列表（含 id/name/modelName/capability/task/tasks/supported 等）
     */
    public List<Map<String, Object>> listGgufModels() {
        try {
            ModelRegistry.discoverAll();
        } catch (Exception e) {
            log.debug("[GGUF] 模型注册表发现失败: {}", e.getMessage());
        }
        // discoverAll 会把模型根重置为库默认值：与本地模型门面同口径，立即恢复持久化根目录
        try {
            onnxExternalDirectoryService.applyModelRoot();
        } catch (Exception e) {
            log.debug("[GGUF] 恢复模型根失败: {}", e.getMessage());
        }
        List<Map<String, Object>> models = new ArrayList<>();
        for (ModelRegistry.Entry entry : ModelRegistry.getAll()) {
            String file = entry.downloadFileName();
            if (file == null || !file.toLowerCase(Locale.ROOT).endsWith(".gguf")) {
                continue;
            }
            // 本机硬件跑不动的模型直接不进目录
            if (!ModelHardwareFilter.isSupported(entry)) {
                continue;
            }
            String modelId = entry.modelId();
            Map<String, Object> item = new LinkedHashMap<>(12);
            item.put("id", modelId);
            item.put("name", modelId);
            item.put("modelName", modelId);
            item.put("capability", "chat");
            item.put("external", false);
            item.put("available", false);
            item.put("supported", true);
            item.put("recommended", entry.isRecommended());
            item.put("task", "chat");
            item.put("tasks", List.of("chat"));
            item.put("file", file);
            item.put("download_url", entry.downloadUrl());
            item.put("description", modelId + "（GGUF · " + file + " · 本机硬件满足）");
            models.add(item);
        }
        return models;
    }

    /**
     * 列出用户可见的本地模型（ONNX 提供商的模型目录）。
     *
     * <p>数据来源统一走本地模型门面 {@code AiModelCatalogService}（底层 {@code ModelRegistry} SPI），
     * 不再自己遍历注册表。门面的 {@code available} 字段由只读探测得出，不会触发模型下载。</p>
     *
     * <p>过滤规则（避免把注册表里上百个未下载模型全部列出）：</p>
     * <ul>
     *   <li>外部目录模型：仅返回「绑定外部目录」中登记过的路径</li>
     *   <li>内置模型：仅在模型文件已就绪（{@code available=true}）时返回</li>
     * </ul>
     *
     * @return 模型条目列表（含 id/name/modelName/capability/external/available）
     */
    public List<Map<String, Object>> listVisibleLocalModels() {
        List<Map<String, Object>> details;
        try {
            details = aiModelCatalogService.listLocalModelDetails();
        } catch (Exception e) {
            log.warn("[ONNX] 本地模型门面返回失败: {}", e.getMessage());
            return List.of();
        }
        if (details == null) {
            return List.of();
        }

        // 已绑定的外部目录：目录 → 任务（按绑定时登记的模板模型归类）
        Set<String> boundDirs = new HashSet<>();
        Map<String, String> externalTaskByDir = new java.util.HashMap<>(8);
        for (Map<String, String> en : onnxExternalDirectoryService.readEntries()) {
            String d = canonicalDir(en.get("dir"));
            if (d != null && !d.isBlank()) {
                boundDirs.add(d);
                String tpl = en.get("template");
                externalTaskByDir.put(d, classifyOnnxTask(tpl == null ? d : tpl));
            }
        }

        List<Map<String, Object>> models = new ArrayList<>();
        // 外部目录模型以「用户通过 ReFileSystem 选中的目录清单」为准：
        // 外部目录在 ModelRegistry 里是独立结构，不会出现在 getAll()，
        // 只靠目录门面过滤会一个都取不到（ONNX 刷新模型返回空）。
        for (Map<String, String> en : onnxExternalDirectoryService.readEntries()) {
            String d = canonicalDir(en.get("dir"));
            if (d == null || d.isBlank()) {
                continue;
            }
            String tpl = en.get("template");
            // id/name/modelName 用注册表模型标识（template），与其它提供商的模型名同构；
            // 目录路径单独放 path，不混进模型名
            String name = tpl == null || tpl.isBlank() ? dirNameOf(d) : tpl.trim();
            String task = classifyOnnxTask(name);
            Map<String, Object> item = new LinkedHashMap<>(9);
            item.put("id", name);
            item.put("name", name);
            item.put("modelName", name);
            item.put("path", d);
            item.put("capability", null);
            item.put("external", true);
            item.put("available", true);
            item.put("task", task);
            item.put("description", "外部目录 · " + d + " · " + onnxTaskLabel(task));
            models.add(item);
        }
        // 再补上本地已就绪的内置模型（available=true），避免把上百个未下载候选全列出来
        for (Map<String, Object> detail : details) {
            Object modelId = detail.get("modelId");
            if (modelId == null || String.valueOf(modelId).isBlank()) {
                continue;
            }
            String id = String.valueOf(modelId);
            if (models.stream().anyMatch(m -> id.equals(m.get("id")))) {
                continue;
            }
            // 外部目录在注册表里是以「绝对路径」为 key 注册的独立条目，会被模型门面
            // 当作内置模型一并返回；这些模型上面已按模板模型标识登记过，若不去重，
            // 同一个模型会以目录路径的形态重复出现（「从提供商获取」列表里混进路径）。
            if (boundDirs.contains(canonicalDir(id)) || isAbsolutePathLike(id)) {
                continue;
            }
            if (!Boolean.TRUE.equals(detail.get("available"))) {
                continue;
            }
            String task = classifyOnnxTask(id);
            Map<String, Object> item = new LinkedHashMap<>(12);
            item.put("id", id);
            item.put("name", id);
            item.put("modelName", id);
            item.put("path", null);
            item.put("capability", detail.get("capability"));
            item.put("external", false);
            item.put("available", true);
            item.put("task", task);
            // 批量录入（import-all）读的是 tasks/subtype：不带上这两个字段，
            // ONNX 模型入库后会没有 capabilities，前端只能按名字兜底成「文本」。
            item.put("tasks", List.of(task));
            String subType = OnnxModelTaxonomy.subtype(id, task);
            if (!subType.isBlank()) {
                item.put("subtype", subType);
            }
            item.put("description", "ONNX 本地模型 · " + onnxTaskLabel(task));
            models.add(item);
        }
        return models;
    }

    /**
     * is Absolute Path Like
     * @param id 字符串
     * @return 返回值
    */
    private static boolean isAbsolutePathLike(String id) {
        if (id == null || id.isBlank()) {
            return false;
        }
        String v = id.trim();
        if (v.startsWith("/") || v.startsWith("\\\\")) {
            return true;
        }
        return v.length() >= 3
                && Character.isLetter(v.charAt(0))
                && v.charAt(1) == ':'
                && (v.charAt(2) == '/' || v.charAt(2) == '\\');
    }

    /**
     * 按模型名约定把 ONNX 注册表模型归类到唯一规范 capability.task。 顺序敏感：布局 → OCR → 人脸 → 语音 → 嵌入 → 重排序 → 生成类 → 其余归图片识别。
     * @param modelId 字符串
     * @return 返回值
    */
    private static String classifyOnnxTask(String modelId) {
        // 统一走 OnnxModelTaxonomy：修复了旧实现里 "age" 命中 "image" 把图像编码器
        // 误判成人脸的问题，并与物化器 / 前端使用同一套词表。
        return OnnxModelTaxonomy.task(modelId);
    }

    /**
     * 取目录名（未登记模板时作为模型名的回退）。
     *
     * @param dir 模型目录
     * @return 目录名
     */
    private static String dirNameOf(String dir) {
        int slash = dir.lastIndexOf('/');
        return slash < 0 || slash == dir.length() - 1 ? dir : dir.substring(slash + 1);
    }

    /**
     * onnx Task Label
     * @param task 字符串
     * @return 返回值
    */
    private static String onnxTaskLabel(String task) {
        switch (task) {
            case "layout": return "布局识别";
            case "ocr": return "OCR 识别";
            case "face_recognition": return "人脸识别";
            case "speech_recognition": return "语音识别";
            case "speech_synthesis": return "语音合成";
            case "embedding": return "特征嵌入";
            case "rerank": return "重排序";
            case "image_generation": return "文生图";
            case "video_generation": return "文生视频";
            case "image_cv":
            default: return "图片识别";
        }
    }

    private List<String> inferTasks(String modelId) {
        return com.chua.starter.account.channel.service.AccountChannelModelDirectoryService.inferTasks(modelId);
    }
}
