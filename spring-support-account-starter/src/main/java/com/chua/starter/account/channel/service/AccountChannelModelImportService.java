package com.chua.starter.account.channel.service;

import com.chua.starter.account.channel.event.ChannelModelsImportedEvent;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import com.chua.starter.account.channel.support.*;
import com.chua.starter.account.channel.view.AccountChannelModelView;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.chua.starter.account.channel.support.AccountChannelModelInput.*;

/** 渠道模型导入规则、幂等补录、元数据合并与整批事务边界。 */
@Service
public class AccountChannelModelImportService {
    private static final String[] PRICE_METRIC_KEYS = {
            "price_input_per_musd", "price_output_per_musd", "price_cache_hit_per_musd",
            "price_cache_write_per_musd", "cost_per_task"
    };
    private final AccountChannelService channels;
    private final AccountChannelModelService accountChannelModelService;
    private final AccountChannelModelDirectoryService directory;
    private final ObjectProvider<AccountChannelModelMetadataContributor> contributors;
    private final AccountChannelModelView view;
    private final ApplicationEventPublisher events;

    /** 账号模块统一控制资产写入与通知，宿主仅补充自己的指标目录。 */
    public AccountChannelModelImportService(AccountChannelService channels, AccountChannelModelService models,
            AccountChannelModelDirectoryService directory, ObjectProvider<AccountChannelModelMetadataContributor> contributors,
            AccountChannelModelView view, ApplicationEventPublisher events) {
        this.channels=channels; this.accountChannelModelService=models; this.directory=directory;
        this.contributors=contributors; this.view=view; this.events=events;
    }

    /** 先定位渠道，再拉取目录，保持缺失渠道的异常优先级。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String,Object> importAll(String providerId, Map<String,Object> body) {
        SysAccountChannel provider=channels.require(providerId);
        boolean tryFix=body!=null && Boolean.TRUE.equals(body.get("try_fix"));
        Map<String,Object> upstream=directory.fetch(new ChannelModelDirectoryRequest(provider.getPlatform(),
                provider.getBaseUrl(), provider.getCredentials(), ChannelDirectoryAuth.of(provider.getAuthScheme(),provider.getExtra()),
                provider.getProxy(),tryFix,provider.getExtra(),provider.getProviderId()));
        return importModels(provider,body,upstream);
    }

    /** 导入已读取的目录；全部存量更新先于统一新增，并在原事务内发布通知。 */
    @Transactional(rollbackFor = Exception.class)
    @SuppressWarnings("unchecked")
    public Map<String,Object> importModels(SysAccountChannel entity, Map<String,Object> body, Map<String,Object> upstream) {
        String providerId=entity.getProviderId();
        boolean webCatalog=com.chua.starter.account.channel.support.AccountChannelPlatforms.isWebPlatform(entity.getPlatform());
        Object rawModels = upstream.get("models");
        List<Map<String, Object>> upstreamModels = rawModels instanceof List<?> list ? (List<Map<String, Object>>) list
                : new ArrayList<>(0);
        // 只录入用户勾选的模型：body.models 为空表示「全部录入」（保持原语义）。
        // 放在落库前过滤，仍复用同一套元数据回填 / 去重逻辑。
        if (body != null && body.get("models") instanceof List<?> only) {
            Set<String> wanted = new HashSet<>(16);
            for (Object item : only) {
                if (item != null) {
                    wanted.add(String.valueOf(item));
                }
            }
            if (!wanted.isEmpty()) {
                List<Map<String, Object>> filtered = new ArrayList<>(wanted.size());
                for (Map<String, Object> m : upstreamModels) {
                    // 前端勾选键来自 remote_models 的 modelName（web 行=id），与落库键同源
                    if (wanted.contains(modelKeyOf(m, webCatalog))) {
                        filtered.add(m);
                    }
                }
                upstreamModels = filtered;
            }
        }

        // 已存在的模型名一次取齐：既是幂等判据，也省掉每条一次 select；
        // 顺带算出最大排序号，新模型排在既有行之后
        Set<String> seen = new HashSet<>(16);
        Map<String, SysAccountChannelModel> existing = new HashMap<>(16);
        // 别名索引：web 目录行改口径（id 落 model、展示名退别名）后，
        // 旧版按展示名落库的存量行靠它保持幂等，不因重复导入多出一行同义模型
        Map<String, SysAccountChannelModel> existingByAlias = new HashMap<>(8);
        int maxSort = -1;
        for (SysAccountChannelModel row : accountChannelModelService.listAll(providerId)) {
            if (row.getModel() != null) {
                existing.put(row.getModel(), row);
            }
            if (row.getAlias() != null && !row.getAlias().isBlank()) {
                existingByAlias.putIfAbsent(row.getAlias(), row);
            }
            if (row.getSortOrder() != null && row.getSortOrder() > maxSort) {
                maxSort = row.getSortOrder();
            }
        }
        // 按上游下标直接落库会和既有行撞出并列序号（并列时显示顺序不稳定），
        // 统一平移到既有行之后
        int sortBase = maxSort + 1;

        long now = System.currentTimeMillis();
        int imported;
        int skipped = 0;
        int enriched = 0;
        List<Map<String, Object>> importedRows = new ArrayList<>(8);
        List<SysAccountChannelModel> candidates = new ArrayList<>(8);
        for (int i = 0; i < upstreamModels.size(); i++) {
            Map<String, Object> m = upstreamModels.get(i);
            String name = modelKeyOf(m, webCatalog);
            // 上游缺模型名的坏条目计入 skipped
            if (name == null) {
                skipped++;
                continue;
            }
            SysAccountChannelModel exist = existing.get(name);
            if (exist == null && webCatalog) {
                // 旧口径存量行的幂等命中：旧版导入把目录展示名落在 model 列（alias 不写），
                // 先按 model=展示名 命中，再退 alias=展示名（用户手填过别名的行）。
                // 命中后不迁移 model 列、不多建行，避免同一脚本出现两行同义模型。
                String displayName = str(m, "name");
                if (displayName != null && !displayName.isBlank()) {
                    exist = existing.get(displayName);
                    if (exist == null) {
                        exist = existingByAlias.get(displayName);
                    }
                }
            }
            if (exist != null) {
                // 已存在：不覆盖用户配置，只补上游真实元数据（仅空列 + metrics 合并）
                if (mergeUpstreamMetadata(entity, exist, m, now)) {
                    enriched++;
                }
                skipped++;
                continue;
            }
            // Set#add：上游内部重名也跳过，避免同批插入两条
            if (!seen.add(name)) {
                skipped++;
                continue;
            }
            SysAccountChannelModel row = toModelEntity(providerId, batchModelInput(m, name, sortBase + i, webCatalog), now);
            enrichFromMetrics(entity, row);
            // 落库交给账号模块的模型业务：幂等补录 + 统一追排序号
            candidates.add(row);
        }
        imported = accountChannelModelService.createMissing(providerId, candidates);
        for (SysAccountChannelModel row : candidates) {
            importedRows.add(toProviderModelResponse(entity, row));
        }

        Map<String, Object> out = new LinkedHashMap<>(8);
        out.put("total", upstreamModels.size());
        out.put("imported", imported);
        out.put("skipped", skipped);
        out.put("enriched", enriched);
        out.put("models", importedRows);
        // 批量录入改变的是「可路由模型集合」：索引里 5 分钟路由缓存必须立刻失效，
        // 否则刚拉进来的模型在免费渠道里要等一个 TTL 才出现。
        events.publishEvent(new ChannelModelsImportedEvent(providerId));
        return out;
    
    }

    /**
     * 取上游模型条目的模型名（{@code name} 优先，缺 name 回退 {@code id}）。
     *
     * @param m 上游条目
     * @return 模型名；条目缺失或两个字段都为空返回 null
     */
    private String batchModelName(Map<String, Object> m) {
        if (m == null) {
            return null;
        }
        if (m.get("name") instanceof String s && !s.isBlank()) {
            return s;
        }
        if (m.get("id") instanceof String s && !s.isBlank()) {
            return s;
        }
        return null;
    }

    /**
     * 上游条目 → 落库模型键。普通供应商用展示名优先（{@link #batchModelName}）；
     * Web 浏览器推理目录行改用真实模型 id 优先 —— 会话复合 id（web:&lt;model&gt;）
     * 与前端脚本反查都以 model 列为准，目录展示名退为别名后不能再当主键。
     *
     * @param m          上游条目
     * @param webCatalog 是否为 Web 浏览器推理目录行
     * @return 模型键；条目缺失或字段都为空返回 null
     */
    private String modelKeyOf(Map<String, Object> m, boolean webCatalog) {
        if (!webCatalog) {
            return batchModelName(m);
        }
        if (m == null) {
            return null;
        }
        if (m.get("id") instanceof String s && !s.isBlank()) {
            return s;
        }
        return batchModelName(m);
    }

    /**
     * 上游条目 → 「保存提供者模型」输入（{@link #toModelEntity} 认识的形态）。
     *
     * <p>上游 OpenAI 兼容接口只给 {@code {id,name,tasks,traits}}。这里把它映射成
     * {@code capabilities[].task / traits} 结构，前端的模型类型标签与能力图标才能与
     * 单条保存路径一致 —— 不落 capabilities 的话批量录入出来的卡片会全退化成
     * 「文本」类型，图像/视频模型在模型选择器里也会被分错组。</p>
     *
     * <p>上游目录携带的元数据（上下文窗口、输出上限、family、能力开关、模态）也原样
     * 带过去，{@link #toModelEntity} 直接落实体列；<b>上游没给的键不写入</b>，
     * 保持「未指定」，由指标库快照或用户手填补上。</p>
     *
     * @param m     上游条目
     * @param name  模型名（已判空；web 目录行=真实模型 id）
     * @param sortOrder 排序号（既有行之后的序号，保证不与已有行并列）
     * @param webCatalog 是否为 Web 浏览器推理目录行
     * @return 模型输入
     */
    private Map<String, Object> batchModelInput(Map<String, Object> m, String name, int sortOrder, boolean webCatalog) {
        Map<String, Object> input = new LinkedHashMap<>(24);
        input.put("model", name);
        if (webCatalog) {
            // Web 目录行：真实模型 id 落 model 列，目录展示名退为别名 ——
            // 「浏览器本地对话」这类笼统名只做展示，不再顶掉 web-chat-local 等真实 id
            String displayName = str(m, "name");
            if (displayName != null && !displayName.isBlank() && !displayName.equals(name)) {
                input.put("alias", displayName);
            }
        }
        // 开关取自上游行，不预设常量：上游没声明就按「关闭」入库，由管理员在模型管理里开启。
        // 之前写死 true 会把「导入」变成「整批启用」，模型数直接虚高。
        input.put("enabled", bool(m, "enabled", false));
        input.put("sort_order", sortOrder);
        if (m.get("description") instanceof String s && !s.isBlank()) {
            input.put("description", s);
        }
        if (m.get("metrics") instanceof Map<?, ?>) {
            input.put("metrics", m.get("metrics"));
        }
        // 上游目录直接给出的实体列元数据：与前端「保存模型」同一套字段名
        for (String key : new String[]{"context_window", "max_tokens", "family", "knowledge",
                "release_date", "last_updated", "modalities", "open_weights", "attachment",
                "reasoning", "tool_call", "temperature_supported"}) {
            Object value = m.get(key);
            if (value != null) {
                input.put(key, value);
            }
        }

        List<String> traits = new ArrayList<>(4);
        if (m.get("traits") instanceof List<?> list) {
            for (Object t : list) {
                if (t instanceof String s && !s.isBlank()) {
                    traits.add(s);
                }
            }
        }
        List<Map<String, Object>> caps = new ArrayList<>(2);
        if (m.get("tasks") instanceof List<?> tasks) {
            for (Object t : tasks) {
                if (t instanceof String s && !s.isBlank()) {
                    Map<String, Object> cap = new LinkedHashMap<>(4);
                    cap.put("task", s);
                    cap.put("traits", traits);
                    // 上游条目如果有细分类型（capabilities[].subtype），批量录入时原样保留
                    String subType = str(m, "subtype");
                    if (subType == null && m.get("capabilities") instanceof List<?> rawCaps) {
                        for (Object rc : rawCaps) {
                            if (rc instanceof Map<?, ?> rm && rm.get("subtype") instanceof String sub && !sub.isBlank()) {
                                subType = sub;
                                break;
                            }
                        }
                    }
                    if (subType != null) {
                        cap.put("subtype", subType);
                    }
                    caps.add(cap);
                }
            }
        }
        if (!caps.isEmpty()) {
            // Web 浏览器推理：目录行顶层的 js_path 随首个能力节点落库（capabilities[0].js_path），
            // 与模型表单手填路径同一存储位 —— 前端聊天分流按该字段动态 import 推理脚本。
            if (m.get("js_path") instanceof String jsPath && !jsPath.isBlank()) {
                caps.get(0).put("js_path", jsPath.trim());
            }
            input.put("capabilities", caps);
        }
        return input;
    }

    /**
     * 用上游 {@code /models} 条目回填已存在模型行的元数据。
     *
     * <p>只走「空列回填」语义（{@link AccountChannelModelMetadata#enrich}）：
     * 别名、启用状态、排序、手填的上下文窗口 / 输出上限与能力开关一律保留；
     * 上游未声明的键也不会写成空。无实际变化时不产生一次「全表写」。</p>
     *
     * @param provider 服务商行（用于记录来源地址）
     * @param row      已存在的模型行（就地修改并在有变化时落库）
     * @param upstream 上游目录条目
     * @param now      本次采集时间
     * @return 是否写入了新元数据
     */
    @SuppressWarnings("unchecked")
    private boolean mergeUpstreamMetadata(SysAccountChannel provider, SysAccountChannelModel row,
                                          Map<String, Object> upstream, long now) {
        Object rawMetrics = upstream.get("metrics");
        if (!(rawMetrics instanceof Map<?, ?>)) {
            return false;
        }
        Map<String, Object> metrics = (Map<String, Object>) rawMetrics;
        if (metrics.isEmpty()) {
            return false;
        }
        Map<String, Object> beforeMetrics = row.getMetrics() == null
                ? new LinkedHashMap<>(8)
                : new LinkedHashMap<>(row.getMetrics());
        beforeMetrics.remove("metrics_captured_at");
        Map<String, Object> beforeColumns = entityColumns(row);
        Map<String, Object> current = row.getMetrics() == null
                ? new LinkedHashMap<>(24)
                : new LinkedHashMap<>(row.getMetrics());
        enrichFromUpstream(provider, row, current, metrics, now);
        // 上游 /models 自带 pricing 时也要落到行 metrics：模型卡片的「价格 / 免费」
        // 读的是行 metrics，只写指标库的话卡片上仍然看不到价格。
        // 只补行里还没有的价，已有价格（官方指标同步写入的）优先。
        for (String priceKey : PRICE_METRIC_KEYS) {
            Object price = metrics.get(priceKey);
            if (price != null && current.get(priceKey) == null) {
                current.put(priceKey, price);
            }
        }
        Map<String, Object> afterMetrics = new LinkedHashMap<>(current);
        afterMetrics.remove("metrics_captured_at");
        // 采集时间每次都会变，不参与「是否有变化」判断，否则每次点击都全表写
        if (afterMetrics.equals(beforeMetrics) && entityColumns(row).equals(beforeColumns)) {
            return false;
        }
        row.setUpdatedAt(now);
        // 模型行的写入统一走账号模块的模型业务（复合主键局部更新）
        accountChannelModelService.updateByKey(row);
        return true;
    }

    /**
     * 快照 {@link AccountChannelModelMetadata#enrich} 会回填的实体列。
     *
     * <p>用于判断一次合并是否真的带来新值，避免「元数据没变也写库」。</p>
     *
     * @param row 模型行
     * @return 列名 → 值
     */
    private static Map<String, Object> entityColumns(SysAccountChannelModel row) {
        Map<String, Object> columns = new LinkedHashMap<>(16);
        columns.put("context_window", row.getContextWindow());
        columns.put("max_tokens", row.getMaxTokens());
        columns.put("family", row.getFamily());
        columns.put("knowledge", row.getKnowledge());
        columns.put("release_date", row.getReleaseDate());
        columns.put("last_updated", row.getLastUpdated());
        columns.put("open_weights", row.getOpenWeights());
        columns.put("attachment", row.getAttachment());
        columns.put("reasoning", row.getReasoning());
        columns.put("tool_call", row.getToolCall());
        columns.put("temperature_supported", row.getTemperatureSupported());
        columns.put("modalities", row.getModalities());
        return columns;
    }

    /** 实体输入继续复用模型保存的同一映射。 */
    private SysAccountChannelModel toModelEntity(String providerId, Map<String,Object> input, long now) {
        return AccountChannelModelInput.toModelEntity(providerId,input,now,str(input,"model"));
    }

    private void enrichFromMetrics(SysAccountChannel provider, SysAccountChannelModel model) {
        for (AccountChannelModelMetadataContributor contributor : contributors.orderedStream().toList()) {
            contributor.enrichFromMetrics(provider,model);
        }
    }

    private void enrichFromUpstream(SysAccountChannel provider, SysAccountChannelModel row,
            Map<String,Object> current, Map<String,Object> metrics, long capturedAt) {
        boolean handled=false;
        for (AccountChannelModelMetadataContributor contributor : contributors.orderedStream().toList()) {
            handled |= contributor.enrichFromUpstream(provider,row,current,metrics,capturedAt);
        }
        if (!handled) AccountChannelModelMetadata.enrich(row,current,metrics,Set.of(),"upstream:/models",provider.getBaseUrl(),capturedAt);
    }

    private Map<String,Object> toProviderModelResponse(SysAccountChannel provider, SysAccountChannelModel model) {
        return view.toResponse(provider,model);
    }

}
