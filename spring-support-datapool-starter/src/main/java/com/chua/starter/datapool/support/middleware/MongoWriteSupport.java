package com.chua.starter.datapool.support.middleware;

import com.chua.datasource.support.middleware.mongodb.MongoManageTarget;
import com.chua.starter.datapool.support.model.dto.MongoWriteDTO;
import com.mongodb.MongoException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.result.DeleteResult;
import com.mongodb.client.result.UpdateResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * MongoDB 文档写支持：直连驱动执行 insert/update/delete 与集合/库级操作。
 *
 * <p>与只读浏览不同，写路径需要真实的连接执行面：连接目标由 {@link MongoManageSupport}
 * 按台账解析（数据源 ID 或临时目标），本类只负责动作分发与结果归一化。
 * 语句不合法原样抛出 {@link IllegalArgumentException}，驱动异常转成可读的业务错误。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class MongoWriteSupport {

    /**
     * Mongo 管理面取用入口（连接目标解析）。
     */
    private final MongoManageSupport support;

    /**
     * 执行一次写操作。
     *
     * @param request 写请求（操作类型、库/集合、文档与文档 ID）
     * @return 归一化结果：action/database/collection 及动作特有字段
     * @throws IllegalArgumentException 写请求不合法
     * @throws IllegalStateException    驱动执行失败
     */
    public Map<String, Object> execute(MongoWriteDTO request) {
        if (request == null) {
            throw new IllegalArgumentException("写请求不能为空");
        }
        String action = text(request.action());
        if (action.isEmpty()) {
            throw new IllegalArgumentException("操作类型不能为空");
        }
        MongoManageTarget target = this.support.target(request.datasourceId());
        String database = text(request.database()).isEmpty() ? target.effectiveDatabase() : text(request.database());
        String collection = text(request.collection());
        if (database.isEmpty()) {
            throw new IllegalArgumentException("逻辑库名不能为空");
        }

        try (MongoClient client = MongoClients.create(target.connectionString())) {
            MongoDatabase db = client.getDatabase(database);
            return switch (action) {
                case "createCollection" -> this.createCollection(db, database, collection);
                case "insert" -> this.insert(db, database, collection, request.document());
                case "update" -> this.update(db, database, collection, request.id(), request.document());
                case "delete" -> this.delete(db, database, collection, request.id());
                case "dropCollection" -> this.dropCollection(db, database, collection);
                case "dropDatabase" -> this.dropDatabase(db, database);
                default -> throw new IllegalArgumentException("不支持的操作: " + action);
            };
        } catch (MongoException e) {
            log.warn("[mongodb] 写操作失败 action={} db={} collection={}: {}", action, database, collection, e.getMessage());
            throw new IllegalStateException("MongoDB 写操作失败: " + firstLine(e.getMessage()), e);
        }
    }

    private Map<String, Object> createCollection(MongoDatabase db, String database, String collection) {
        requireCollection(collection);
        db.createCollection(collection);
        return result("createCollection", database, collection, Map.of("created", true));
    }

    private Map<String, Object> insert(MongoDatabase db, String database, String collection, String json) {
        requireCollection(collection);
        Document document = parseDocument(json);
        MongoCollection<Document> coll = db.getCollection(collection);
        coll.insertOne(document);
        return result("insert", database, collection, Map.of("insertedId", String.valueOf(document.get("_id"))));
    }

    private Map<String, Object> update(MongoDatabase db, String database, String collection, String id, String json) {
        requireCollection(collection);
        if (text(id).isEmpty()) {
            throw new IllegalArgumentException("更新文档时 _id 不能为空");
        }
        Document document = parseDocument(json);
        Object idValue = idValue(id);
        document.put("_id", idValue);
        UpdateResult update = db.getCollection(collection).replaceOne(Filters.eq("_id", idValue), document);
        return result("update", database, collection,
                Map.of("matched", update.getMatchedCount(), "modified", update.getModifiedCount()));
    }

    private Map<String, Object> delete(MongoDatabase db, String database, String collection, String id) {
        requireCollection(collection);
        if (text(id).isEmpty()) {
            throw new IllegalArgumentException("删除文档时 _id 不能为空");
        }
        DeleteResult delete = db.getCollection(collection).deleteOne(Filters.eq("_id", idValue(id)));
        return result("delete", database, collection, Map.of("deleted", delete.getDeletedCount()));
    }

    private Map<String, Object> dropCollection(MongoDatabase db, String database, String collection) {
        requireCollection(collection);
        db.getCollection(collection).drop();
        return result("dropCollection", database, collection, Map.of("dropped", true));
    }

    private Map<String, Object> dropDatabase(MongoDatabase db, String database) {
        db.drop();
        return result("dropDatabase", database, "", Map.of("dropped", true));
    }

    private static Map<String, Object> result(String action, String database, String collection,
                                                Map<String, Object> extra) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("action", action);
        result.put("database", database);
        if (!collection.isEmpty()) {
            result.put("collection", collection);
        }
        result.putAll(extra);
        return result;
    }

    private static Document parseDocument(String json) {
        String value = text(json);
        if (value.isEmpty()) {
            throw new IllegalArgumentException("文档 JSON 不能为空");
        }
        try {
            return Document.parse(value);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("文档 JSON 格式不合法: " + e.getMessage(), e);
        }
    }

    private static Object idValue(String id) {
        String value = text(id);
        return ObjectId.isValid(value) && value.length() == 24 ? new ObjectId(value) : value;
    }

    private static void requireCollection(String collection) {
        if (collection.isEmpty()) {
            throw new IllegalArgumentException("集合名不能为空");
        }
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    private static String firstLine(String message) {
        if (message != null && !message.isBlank()) {
            int index = message.indexOf(10);
            return index < 0 ? message : message.substring(0, index);
        }
        return "未知错误";
    }
}
