package com.chua.starter.lowcode.service;

import com.chua.common.support.lang.json.Json;
import com.chua.starter.lowcode.entity.LowcodePage;
import com.chua.starter.lowcode.entity.LowcodePageStatus;
import com.chua.starter.lowcode.entity.LowcodePageType;
import com.chua.starter.lowcode.entity.LowcodePageVersion;
import com.chua.starter.lowcode.model.LowcodePageQuery;
import com.chua.starter.lowcode.model.LowcodePageRequest;
import com.chua.starter.lowcode.model.LowcodeRetention;
import com.chua.starter.lowcode.store.LowcodePageRepository;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * 低代码页面业务。
 *
 * <p>规则集中在这里，控制器只做参数接收与错误转换：</p>
 * <ol>
 *   <li>编码创建后不可修改，且全局唯一；</li>
 *   <li>schema 必须是 JSON 对象，否则拒绝保存（保存半截 JSON 会让渲染端整页失败）；</li>
 *   <li>每次保存草稿修订号 +1，状态回落 DRAFT；</li>
 *   <li>发布把当前草稿冻结成快照，渲染端只读快照；下线清除快照。</li>
 * </ol>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class LowcodePageService {

    /**
     * 页面编码格式：字母开头，只允许字母、数字、下划线与短横线。
     */
    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,127}$");

    /**
     * 空页面 schema。
     */
    private static final String EMPTY_SCHEMA = "{\"type\":\"page\",\"items\":[]}";

    /**
     * 页面存储。
     */
    private final LowcodePageRepository store;

    /**
     * 快照保留策略。
     */
    private final LowcodeRetention retention;

    /**
     * 时钟（测试可推进时间验证超龄裁剪）。
     */
    private final LongSupplier clock;

    /**
     * 构造业务（默认策略）。
     *
     * @param store 页面存储
     */
    public LowcodePageService(LowcodePageRepository store) {
        this(store, LowcodeRetention.DEFAULT, System::currentTimeMillis);
    }

    /**
     * 构造业务（自定义保留策略）。
     *
     * @param store     页面存储
     * @param retention 保留策略
     */
    public LowcodePageService(LowcodePageRepository store, LowcodeRetention retention) {
        this(store, retention, System::currentTimeMillis);
    }

    /**
     * 构造业务（完整依赖注入）。
     *
     * @param store     页面存储
     * @param retention 保留策略
     * @param clock     时钟
     */
    public LowcodePageService(LowcodePageRepository store, LowcodeRetention retention, LongSupplier clock) {
        this.store = store;
        this.retention = retention;
        this.clock = clock;
    }

    /**
     * 当前生效的保留策略。
     *
     * @return 策略
     */
    public LowcodeRetention retention() {
        return retention;
    }

    /**
     * 分页查询页面。
     *
     * @param query 查询条件
     * @return 含 {@code total} 与 {@code data} 的结果
     */
    public Map<String, Object> list(LowcodePageQuery query) {
        List<LowcodePage> rows = store.list(query.keyword(), query.type(), query.status(), query.offset(), query.pageSize());
        long total = store.count(query.keyword(), query.type(), query.status());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("page", query.page());
        result.put("pageSize", query.pageSize());
        result.put("data", rows);
        return result;
    }

    /**
     * 读取单个页面。
     *
     * @param id 主键
     * @return 页面
     */
    public LowcodePage get(String id) {
        return store.get(requireId(id))
                .orElseThrow(() -> new LowcodeException("页面不存在: " + id));
    }

    /**
     * 新建页面。
     *
     * @param request 请求
     * @return 新建的页面
     */
    public LowcodePage create(LowcodePageRequest request) {
        String code = requireText(request.code(), "页面编码不能为空");
        if (!CODE_PATTERN.matcher(code).matches()) {
            throw new LowcodeException("页面编码需以字母开头，且只允许字母、数字、下划线、短横线（2~128 位）");
        }
        if (store.getByCode(code).isPresent()) {
            throw new LowcodeException("页面编码已存在: " + code);
        }
        String name = requireText(request.name(), "页面名称不能为空");
        String type = normalType(request.type());
        String schema = normalSchema(request.schema());
        long now = System.currentTimeMillis();
        LowcodePage page = new LowcodePage(
                UUID.randomUUID().toString().replace("-", ""),
                code,
                name,
                type,
                schema,
                LowcodePageStatus.DRAFT.name(),
                1,
                0,
                null,
                now,
                now);
        store.save(page);
        log.info("[lowcode] 新建页面 code={} type={} id={}", code, type, page.id());
        return page;
    }

    /**
     * 更新页面草稿。
     *
     * @param id      主键
     * @param request 请求
     * @return 更新后的页面
     */
    public LowcodePage update(String id, LowcodePageRequest request) {
        LowcodePage current = get(id);
        String name = request.name() == null ? current.name() : requireText(request.name(), "页面名称不能为空");
        String type = request.type() == null ? current.type() : normalType(request.type());
        String schema = request.schema() == null ? current.schema() : normalSchema(request.schema());
        LowcodePage updated = new LowcodePage(
                current.id(),
                current.code(),
                name,
                type,
                schema,
                LowcodePageStatus.DRAFT.name(),
                current.version() + 1,
                current.publishedVersion(),
                current.publishedSchema(),
                current.gmtCreate(),
                System.currentTimeMillis());
        store.save(updated);
        return updated;
    }

    /**
     * 发布页面：把当前草稿冻结成渲染快照。
     *
     * @param id 主键
     * @return 发布后的页面
     */
    public LowcodePage publish(String id) {
        LowcodePage current = get(id);
        long now = clock.getAsLong();
        LowcodePage published = new LowcodePage(
                current.id(),
                current.code(),
                current.name(),
                current.type(),
                current.schema(),
                LowcodePageStatus.PUBLISHED.name(),
                current.version(),
                current.version(),
                current.schema(),
                current.gmtCreate(),
                now);
        store.save(published);
        store.saveVersion(new LowcodePageVersion(
                UUID.randomUUID().toString().replace("-", ""),
                published.id(),
                published.version(),
                published.name(),
                published.type(),
                published.schema(),
                now));
        int pruned = store.pruneVersions(published.id(), retention.maxVersionsPerPage(),
                retention.cutoffMillis(now), published.version());
        if (pruned > 0) {
            log.info("[lowcode] 发布后裁剪旧快照 code={} removed={} retention={}",
                    published.code(), pruned, retention);
        }
        log.info("[lowcode] 发布页面 code={} version={}", published.code(), published.version());
        return published;
    }

    /**
     * 列出页面的发布历史（按版本号倒序）。
     *
     * @param id 主键
     * @return 快照列表
     */
    public List<LowcodePageVersion> versions(String id) {
        LowcodePage page = get(id);
        return store.listVersions(page.id(), 50);
    }

    /**
     * 回滚：把指定发布快照写回草稿，线上内容不变，需再发布才生效。
     *
     * @param id        主键
     * @param versionNo 版本号
     * @return 回滚后的页面
     */
    public LowcodePage rollback(String id, int versionNo) {
        LowcodePage current = get(id);
        LowcodePageVersion snapshot = store.getVersion(current.id(), versionNo)
                .orElseThrow(() -> new LowcodeException("发布版本不存在: v" + versionNo));
        LowcodePage rolled = new LowcodePage(
                current.id(),
                current.code(),
                snapshot.name(),
                snapshot.type(),
                snapshot.schema(),
                LowcodePageStatus.DRAFT.name(),
                current.version() + 1,
                current.publishedVersion(),
                current.publishedSchema(),
                current.gmtCreate(),
                System.currentTimeMillis());
        store.save(rolled);
        log.info("[lowcode] 回滚页面 code={} 到 v{}（草稿 v{}）", rolled.code(), versionNo, rolled.version());
        return rolled;
    }

    /**
     * 下线页面：清除渲染快照，保留草稿内容。
     *
     * @param id 主键
     * @return 下线后的页面
     */
    public LowcodePage unpublish(String id) {
        LowcodePage current = get(id);
        if (current.publishedVersion() == 0) {
            throw new LowcodeException("页面尚未发布，无需下线");
        }
        LowcodePage offline = new LowcodePage(
                current.id(),
                current.code(),
                current.name(),
                current.type(),
                current.schema(),
                LowcodePageStatus.DRAFT.name(),
                current.version(),
                0,
                null,
                current.gmtCreate(),
                System.currentTimeMillis());
        store.save(offline);
        log.info("[lowcode] 下线页面 code={}", offline.code());
        return offline;
    }

    /**
     * 删除页面。
     *
     * @param id 主键
     * @return 是否删除成功
     */
    public boolean delete(String id) {
        get(id);
        boolean removed = store.delete(id);
        if (removed) {
            log.info("[lowcode] 删除页面 id={}", id);
        }
        return removed;
    }

    /**
     * 读取渲染产物：只返回已发布快照。
     *
     * @param id 主键
     * @return 含页面信息与 schema 的渲染数据
     */
    public Map<String, Object> render(String id) {
        LowcodePage page = get(id);
        if (page.publishedVersion() == 0 || page.publishedSchema() == null) {
            throw new LowcodeException("页面尚未发布，请先发布后再渲染");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", page.id());
        result.put("code", page.code());
        result.put("name", page.name());
        result.put("type", page.type());
        result.put("version", page.publishedVersion());
        result.put("schema", page.publishedSchema());
        return result;
    }

    /**
     * 按编码读取渲染产物（供对外页面入口使用）。
     *
     * @param code 页面编码
     * @return 渲染数据，页面不存在或未发布时为空
     */
    public Optional<Map<String, Object>> renderByCode(String code) {
        return store.getByCode(requireText(code, "页面编码不能为空"))
                .filter(page -> page.publishedVersion() > 0 && page.publishedSchema() != null)
                .map(page -> {
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("id", page.id());
                    result.put("code", page.code());
                    result.put("name", page.name());
                    result.put("type", page.type());
                    result.put("version", page.publishedVersion());
                    result.put("schema", page.publishedSchema());
                    return result;
                });
    }

    /**
     * 校验主键非空。
     *
     * @param id 主键
     * @return 原值
     */
    private String requireId(String id) {
        if (id == null || id.isBlank()) {
            throw new LowcodeException("页面 id 不能为空");
        }
        return id.trim();
    }

    /**
     * 校验文本非空。
     *
     * @param value 文本
     * @param msg   错误提示
     * @return 去空白后的文本
     */
    private String requireText(String value, String msg) {
        if (value == null || value.isBlank()) {
            throw new LowcodeException(msg);
        }
        return value.trim();
    }

    /**
     * 归一页面类型。
     *
     * @param type 类型文本
     * @return 类型名
     */
    private String normalType(String type) {
        if (type == null || type.isBlank()) {
            return LowcodePageType.PAGE.name();
        }
        try {
            return LowcodePageType.valueOf(type.trim().toUpperCase()).name();
        } catch (IllegalArgumentException e) {
            throw new LowcodeException("页面类型不合法: " + type + "（可选 PAGE / FORM）");
        }
    }

    /**
     * 校验 schema 是 JSON 对象。
     *
     * @param schema schema 文本
     * @return 规整后的文本
     */
    private String normalSchema(String schema) {
        if (schema == null || schema.isBlank()) {
            return EMPTY_SCHEMA;
        }
        String text = schema.trim();
        if (!Json.validate(text)) {
            throw new LowcodeException("页面 schema 不是合法 JSON");
        }
        Object parsed;
        try {
            parsed = Json.fromJson(text);
        } catch (RuntimeException e) {
            // 数组/标量根节点在反序列化到 Map 时抛运行时异常，按用户输入不合法处理。
            throw new LowcodeException("页面 schema 根节点必须是 JSON 对象");
        }
        if (!(parsed instanceof Map)) {
            throw new LowcodeException("页面 schema 根节点必须是 JSON 对象");
        }
        return text;
    }
}
