package com.chua.starter.lowcode.service;

import com.chua.starter.lowcode.entity.LowcodePage;
import com.chua.starter.lowcode.entity.LowcodePageVersion;
import com.chua.starter.lowcode.model.LowcodePageQuery;
import com.chua.starter.lowcode.model.LowcodePageRequest;
import com.chua.starter.lowcode.model.LowcodeRetention;
import com.chua.starter.lowcode.store.LowcodePageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 低代码页面业务的门户测试。
 *
 * <p>唯一被测入口是 {@link LowcodePageService}（调用方只接触它）；仓储用内存实现替换
 * 外部数据库，业务规则本身全部真实执行。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
class LowcodePageServiceTest {

    /**
     * 内存仓储。
     */
    private MemoryRepository repository;

    /**
     * 被测业务。
     */
    private LowcodePageService service;

    @BeforeEach
    void setUp() {
        repository = new MemoryRepository();
        service = new LowcodePageService(repository);
    }

    @Test
    void createNormalizesDefaults() {
        LowcodePage page = service.create(new LowcodePageRequest("landing-a", "落地页 A", null, null));
        assertEquals("PAGE", page.type());
        assertEquals("DRAFT", page.status());
        assertEquals(1, page.version());
        assertEquals(0, page.publishedVersion());
        assertEquals("{\"type\":\"page\",\"items\":[]}", page.schema());
        assertTrue(page.gmtCreate() > 0);
    }

    @Test
    void createRejectsInvalidCode() {
        LowcodeException error = assertThrows(LowcodeException.class,
                () -> service.create(new LowcodePageRequest("1bad", "名称", "PAGE", null)));
        assertTrue(error.getMessage().contains("字母开头"));
    }

    @Test
    void createRejectsDuplicateCode() {
        service.create(new LowcodePageRequest("dup-code", "第一个", "PAGE", null));
        LowcodeException error = assertThrows(LowcodeException.class,
                () -> service.create(new LowcodePageRequest("dup-code", "第二个", "PAGE", null)));
        assertTrue(error.getMessage().contains("已存在"));
    }

    @Test
    void createRejectsNonObjectSchema() {
        LowcodeException error = assertThrows(LowcodeException.class, () -> service.create(
                new LowcodePageRequest("bad-schema", "名称", "PAGE", "[1,2,3]")));
        assertTrue(error.getMessage().contains("根节点"));
        assertThrows(LowcodeException.class, () -> service.create(
                new LowcodePageRequest("bad-json", "名称", "PAGE", "{oops")));
    }

    @Test
    void updateIncrementsVersionAndFallsBackToDraft() {
        LowcodePage created = service.create(new LowcodePageRequest("edit-me", "页面", "PAGE", "{\"type\":\"page\",\"items\":[]}"));
        LowcodePage published = service.publish(created.id());
        assertEquals("PUBLISHED", published.status());
        assertEquals(1, published.publishedVersion());

        LowcodePage updated = service.update(created.id(),
                new LowcodePageRequest(null, "页面改名", null, "{\"type\":\"page\",\"items\":[{\"id\":\"n1\",\"type\":\"text\"}]}"));
        assertEquals("DRAFT", updated.status(), "有未发布改动必须回落草稿");
        assertEquals(2, updated.version());
        assertEquals(1, updated.publishedVersion(), "发布快照的修订号不变");
        assertEquals(published.publishedSchema(), updated.publishedSchema(), "发布快照内容不被草稿覆盖");
        assertEquals("页面改名", updated.name());
        assertEquals(created.code(), updated.code(), "编码不可修改");
    }

    @Test
    void publishFreezesSnapshot() {
        LowcodePage created = service.create(new LowcodePageRequest("pub-me", "页面", "FORM", "{\"type\":\"page\",\"items\":[]}"));
        LowcodePage published = service.publish(created.id());
        assertEquals("PUBLISHED", published.status());
        assertEquals(published.version(), published.publishedVersion());
        assertEquals(published.schema(), published.publishedSchema());

        service.update(created.id(), new LowcodePageRequest(null, null, null, "{\"type\":\"page\",\"items\":[{\"id\":\"a\",\"type\":\"divider\"}]}"));
        Map<String, Object> rendered = service.render(created.id());
        assertEquals(published.schema(), rendered.get("schema"), "渲染必须读已发布快照而不是草稿");
        assertEquals(1, rendered.get("version"));
    }

    @Test
    void renderRejectsUnpublishedPage() {
        LowcodePage created = service.create(new LowcodePageRequest("draft-only", "草稿", "PAGE", null));
        LowcodeException error = assertThrows(LowcodeException.class, () -> service.render(created.id()));
        assertTrue(error.getMessage().contains("尚未发布"));
        assertTrue(service.renderByCode("draft-only").isEmpty());
    }

    @Test
    void unpublishClearsSnapshotAndKeepsDraft() {
        LowcodePage created = service.create(new LowcodePageRequest("off-me", "页面", "PAGE", null));
        LowcodePage published = service.publish(created.id());
        LowcodePage offline = service.unpublish(created.id());
        assertEquals("DRAFT", offline.status());
        assertEquals(0, offline.publishedVersion());
        assertNull(offline.publishedSchema());
        assertEquals(published.schema(), offline.schema(), "草稿内容保留");

        LowcodeException error = assertThrows(LowcodeException.class, () -> service.unpublish(created.id()));
        assertTrue(error.getMessage().contains("尚未发布"));
    }

    @Test
    void listFiltersByKeywordTypeAndStatusWithPaging() {
        service.create(new LowcodePageRequest("page-one", "活动页 一", "PAGE", null));
        service.create(new LowcodePageRequest("page-two", "活动页 二", "PAGE", null));
        LowcodePage form = service.create(new LowcodePageRequest("form-one", "报名表", "FORM", null));
        service.publish(form.id());

        assertEquals(3L, service.list(new LowcodePageQuery("", "", "", 1, 20)).get("total"));
        assertEquals(2L, service.list(new LowcodePageQuery("活动页", "", "", 1, 20)).get("total"));
        assertEquals(1L, service.list(new LowcodePageQuery("", "FORM", "", 1, 20)).get("total"));
        assertEquals(1L, service.list(new LowcodePageQuery("", "", "PUBLISHED", 1, 20)).get("total"));

        Map<String, Object> firstPage = service.list(new LowcodePageQuery("", "", "", 1, 2));
        assertEquals(2, ((List<?>) firstPage.get("data")).size());
        Map<String, Object> secondPage = service.list(new LowcodePageQuery("", "", "", 2, 2));
        assertEquals(1, ((List<?>) secondPage.get("data")).size(), "第二页只剩 1 条");
    }

    @Test
    void deleteRejectsMissingPage() {
        LowcodeException error = assertThrows(LowcodeException.class, () -> service.delete("missing"));
        assertTrue(error.getMessage().contains("页面不存在"));
    }

    @Test
    void publishRecordsVersionAndRollbackRestoresDraft() {
        LowcodePage created = service.create(new LowcodePageRequest("ver-page", "初版", "PAGE", "{\"type\":\"page\",\"items\":[{\"id\":\"a\",\"type\":\"text\"}]}"));
        service.publish(created.id());
        LowcodePage second = service.update(created.id(),
                new LowcodePageRequest(null, "改版", null, "{\"type\":\"page\",\"items\":[{\"id\":\"b\",\"type\":\"button\"}]}"));
        service.publish(second.id());

        List<LowcodePageVersion> versions = service.versions(created.id());
        assertEquals(2, versions.size(), "两次发布各留一条快照");
        assertEquals(2, versions.get(0).versionNo(), "按版本号倒序");
        assertEquals(1, versions.get(1).versionNo());

        LowcodePage rolled = service.rollback(created.id(), 1);
        assertEquals("DRAFT", rolled.status(), "回滚只改草稿");
        assertEquals(3, rolled.version(), "草稿修订号继续自增");
        assertEquals(2, rolled.publishedVersion(), "线上发布版本不变");
        assertTrue(rolled.schema().contains("\"type\":\"text\""), "草稿恢复为 v1 内容");
        assertTrue(rolled.schema().contains("\"a\""));

        LowcodeException error = assertThrows(LowcodeException.class, () -> service.rollback(created.id(), 9));
        assertTrue(error.getMessage().contains("发布版本不存在"));
    }

    @Test
    void retentionKeepsOnlyNewestVersions() {
        LowcodePageService limited = new LowcodePageService(repository, new LowcodeRetention(2, 0));
        LowcodePage page = limited.create(new LowcodePageRequest("trim-page", "v1", "PAGE", null));
        limited.publish(page.id());
        for (int round = 2; round <= 3; round++) {
            page = limited.update(page.id(), new LowcodePageRequest(null, "v" + round, null,
                    "{\"type\":\"page\",\"items\":[{\"id\":\"n" + round + "\",\"type\":\"text\"}]}"));
            limited.publish(page.id());
        }
        List<LowcodePageVersion> versions = limited.versions(page.id());
        assertEquals(2, versions.size(), "只保留最近 2 个版本");
        assertEquals(3, versions.get(0).versionNo());
        assertEquals(2, versions.get(1).versionNo());
    }

    @Test
    void retentionPrunesSnapshotsOlderThanAge() {
        AtomicLong now = new AtomicLong(1_700_000_000_000L);
        LowcodePageService aged = new LowcodePageService(repository, new LowcodeRetention(20, 1), now::get);
        LowcodePage page = aged.create(new LowcodePageRequest("age-page", "旧版", "PAGE", null));
        aged.publish(page.id());
        assertEquals(1, aged.versions(page.id()).size());

        now.addAndGet(3L * 24 * 60 * 60 * 1000);
        page = aged.update(page.id(), new LowcodePageRequest(null, "新版", null, null));
        aged.publish(page.id());

        List<LowcodePageVersion> versions = aged.versions(page.id());
        assertEquals(1, versions.size(), "超过 1 天的旧快照被裁剪");
        assertEquals(2, versions.get(0).versionNo(), "当前发布版本保留");
    }

    @Test
    void retentionNeverDeletesCurrentPublishedVersion() {
        AtomicLong now = new AtomicLong(1_700_000_000_000L);
        LowcodePageService aged = new LowcodePageService(repository, new LowcodeRetention(20, 1), now::get);
        LowcodePage page = aged.create(new LowcodePageRequest("protect-page", "保护", "PAGE", null));
        aged.publish(page.id());

        now.addAndGet(10L * 24 * 60 * 60 * 1000);
        aged.publish(page.id());

        List<LowcodePageVersion> versions = aged.versions(page.id());
        assertEquals(1, versions.size(), "当前发布版本即使超龄也不删");
        assertEquals(1, versions.get(0).versionNo());
    }

    /**
     * 内存仓储：只实现契约，不复制业务规则。
     */
    private static final class MemoryRepository implements LowcodePageRepository {

        /**
         * 行数据。
         */
        private final Map<String, LowcodePage> rows = new LinkedHashMap<>();

        @Override
        public List<LowcodePage> list(String keyword, String type, String status, int offset, int limit) {
            List<LowcodePage> matched = new ArrayList<>(filter(keyword, type, status));
            matched.sort(Comparator.comparingLong(LowcodePage::gmtModified).reversed());
            if (offset >= matched.size()) {
                return List.of();
            }
            return new ArrayList<>(matched.subList(offset, Math.min(offset + limit, matched.size())));
        }

        @Override
        public long count(String keyword, String type, String status) {
            return filter(keyword, type, status).size();
        }

        @Override
        public Optional<LowcodePage> get(String id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public Optional<LowcodePage> getByCode(String code) {
            return rows.values().stream().filter(row -> row.code().equals(code)).findFirst();
        }

        @Override
        public void save(LowcodePage page) {
            rows.put(page.id(), page);
        }

        @Override
        public boolean delete(String id) {
            return rows.remove(id) != null;
        }

        /**
         * 发布快照，按 pageId#versionNo 存。
         */
        private final Map<String, LowcodePageVersion> versions = new LinkedHashMap<>();

        @Override
        public void saveVersion(LowcodePageVersion version) {
            versions.put(version.pageId() + "#" + version.versionNo(), version);
        }

        @Override
        public List<LowcodePageVersion> listVersions(String pageId, int limit) {
            return versions.values().stream()
                    .filter(item -> item.pageId().equals(pageId))
                    .sorted(Comparator.comparingInt(LowcodePageVersion::versionNo).reversed())
                    .limit(limit)
                    .toList();
        }

        @Override
        public Optional<LowcodePageVersion> getVersion(String pageId, int versionNo) {
            return Optional.ofNullable(versions.get(pageId + "#" + versionNo));
        }

        @Override
        public int pruneVersions(String pageId, int keep, long beforeMillis, int protectedVersionNo) {
            List<LowcodePageVersion> matched = versions.values().stream()
                    .filter(item -> item.pageId().equals(pageId))
                    .sorted(Comparator.comparingInt(LowcodePageVersion::versionNo).reversed())
                    .toList();
            int removed = 0;
            for (int index = 0; index < matched.size(); index++) {
                LowcodePageVersion item = matched.get(index);
                boolean overCount = keep > 0 && index >= keep;
                boolean overAge = beforeMillis > 0 && item.gmtCreate() > 0 && item.gmtCreate() < beforeMillis;
                if ((overCount || overAge) && item.versionNo() != protectedVersionNo) {
                    versions.remove(item.pageId() + "#" + item.versionNo());
                    removed++;
                }
            }
            return removed;
        }

        /**
         * 过滤。
         *
         * @param keyword 关键字
         * @param type    类型
         * @param status  状态
         * @return 匹配行
         */
        private List<LowcodePage> filter(String keyword, String type, String status) {
            String kw = keyword == null ? "" : keyword.trim();
            return rows.values().stream()
                    .filter(row -> kw.isEmpty() || row.name().contains(kw) || row.code().contains(kw))
                    .filter(row -> type == null || type.isBlank() || row.type().equals(type))
                    .filter(row -> status == null || status.isBlank() || row.status().equals(status))
                    .toList();
        }
    }
}
