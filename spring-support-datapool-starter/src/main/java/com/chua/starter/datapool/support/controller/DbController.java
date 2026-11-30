package com.chua.starter.datapool.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.lang.document.DocumentData;
import com.chua.starter.common.support.datasource.DataSourceCatalog;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.starter.datapool.support.dbconsole.DbColumnVO;
import com.chua.starter.datapool.support.dbconsole.DbDatabaseDTO;
import com.chua.starter.datapool.support.dbconsole.DbInfoVO;
import com.chua.starter.datapool.support.dbconsole.DbSchemaVO;
import com.chua.starter.datapool.support.dbconsole.DbTableDataVO;
import com.chua.starter.datapool.support.dbconsole.DbTableDetailVO;
import com.chua.starter.datapool.support.dbconsole.DbTableVO;
import com.chua.starter.datapool.support.dbconsole.DbSqlBatchVO;
import com.chua.starter.datapool.support.dbconsole.DbSqlExecuteDTO;
import com.chua.starter.datapool.support.dbconsole.DbSqlResultVO;
import com.chua.starter.datapool.support.model.DbConnectionProperties;
import com.chua.starter.datapool.support.model.DbSourceVO;
import com.chua.starter.datapool.support.model.dto.DbConnectionRequest;
import com.chua.starter.datapool.support.model.dto.DbCreateRequest;
import com.chua.starter.datapool.support.model.dto.DbSqlRequest;
import com.chua.starter.datapool.support.service.DbSchemaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.util.List;
import java.util.Map;

/**
 * 统一数据库接口。
 *
 * <p>数据库管理业务仍复用 {@link DbConsoleController} 与
 * {@link DbSchemaService}；本控制器只提供 {@code /v1/db} 契约适配。
 * {@code {db}} 始终表示数据源服务器内的物理库名。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Tag(name = "数据库接口", description = "数据库列表/生命周期/SQL执行/结构查询")
@RestController
@RequestMapping("/v1/db")
@RequiredArgsConstructor
public class DbController {

    /**
     * GET/DELETE 临时账号请求头，避免口令进入 URL 与代理日志。
     */
    private static final String USERNAME_HEADER = "X-DB-Username";
    /**
     * GET/DELETE 临时口令请求头。
     */
    private static final String PASSWORD_HEADER = "X-DB-Password";

    /**
     * 既有数据库控制台业务。
     */
    private final DbConsoleController dbConsoleController;

    /**
     * 数据库结构采集服务。
     */
    private final DbSchemaService dbSchemaService;

    /**
     * 运行时数据源目录。
     */
    private final ObjectProvider<DataSourceCatalog> dataSourceCatalogProvider;

    /**
     * 列举当前进程实际注册的运行时数据源。
     *
     * @return 数据源目录
     */
    @Operation(summary = "列举运行时数据源")
    @GetMapping("/_meta/sources")
    public ReturnResult<List<DbSourceVO>> sources() {
        DataSourceCatalog catalog = dataSourceCatalogProvider.getIfAvailable();
        if (catalog == null) {
            return ReturnResult.error("当前应用未装配运行时数据源目录");
        }
        Map<String, DataSource> sources = catalog.getDataSources();
        String current = catalog.getCurrentDataSourceName();
        String defaultSource = catalog.getDefaultDataSourceName();
        List<DbSourceVO> result = sources.entrySet().stream()
                .map(entry -> new DbSourceVO(entry.getKey(), "runtime",
                        entry.getValue() == null ? null : entry.getValue().getClass().getSimpleName(),
                        entry.getKey().equals(current), entry.getKey().equals(defaultSource)))
                .sorted((left, right) -> left.id().compareToIgnoreCase(right.id()))
                .toList();
        return ReturnResult.ok(result);
    }

    /**
     * 获取指定数据库基本信息。
     *
     * @param db       物理库名
     * @param request  Bean 与临时账号
     * @param username 临时账号请求头
     * @param password 临时口令请求头
     * @return 数据库基本信息
     */
    @Operation(summary = "获取数据库信息")
    @GetMapping("/{db}")
    public ReturnResult<DbInfoVO> info(
            @PathVariable String db,
            @ModelAttribute DbConnectionRequest request,
            @RequestHeader(value = USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = PASSWORD_HEADER, required = false) String password) {
        DbConnectionProperties properties = mergeProperties(request.properties(), username, password);
        String denied = requireVisible(db, request.datasourceId(), properties);
        if (denied != null) {
            return ReturnResult.error(denied);
        }
        return dbConsoleController.databaseInfo(request.datasourceId(), db, properties);
    }

    /**
     * 获取指定库的表和视图列表。
     *
     * @param db       物理库名
     * @param request  Bean 与临时账号
     * @param username 临时账号请求头
     * @param password 临时口令请求头
     * @return 表/视图列表
     */
    @Operation(summary = "获取表和视图列表")
    @GetMapping("/{db}/tables")
    public ReturnResult<List<DbTableVO>> tables(
            @PathVariable String db,
            @ModelAttribute DbConnectionRequest request,
            @RequestHeader(value = USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = PASSWORD_HEADER, required = false) String password) {
        DbConnectionProperties properties = mergeProperties(request.properties(), username, password);
        String denied = requireVisible(db, request.datasourceId(), properties);
        if (denied != null) {
            return ReturnResult.error(denied);
        }
        return dbConsoleController.getDbTables(null, request.datasourceId(), db, properties);
    }

    /**
     * 获取表结构聚合：DDL、列、索引和外键。
     *
     * @param db       物理库名
     * @param table    表或视图名
     * @param request  Bean 与临时账号
     * @param username 临时账号请求头
     * @param password 临时口令请求头
     * @return 表结构聚合
     */
    @Operation(summary = "获取表结构聚合")
    @GetMapping("/{db}/tables/{table}")
    public ReturnResult<DbTableDetailVO> table(
            @PathVariable String db,
            @PathVariable String table,
            @ModelAttribute DbConnectionRequest request,
            @RequestHeader(value = USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = PASSWORD_HEADER, required = false) String password) {
        DbConnectionProperties properties = mergeProperties(request.properties(), username, password);
        String denied = requireVisible(db, request.datasourceId(), properties);
        if (denied != null) {
            return ReturnResult.error(denied);
        }
        ReturnResult<List<DbTableVO>> listed = dbConsoleController.getDbTables(
                null, request.datasourceId(), db, properties);
        if (!listed.isSuccess()) {
            return ReturnResult.error(listed.getMsg());
        }
        DbTableVO meta = listed.getData().stream()
                .filter(item -> item.name().equalsIgnoreCase(table))
                .findFirst()
                .orElse(null);
        if (meta == null) {
            return ReturnResult.error("表或视图不存在: " + table);
        }
        String resolvedTable = meta.name();
        boolean view = "VIEW".equalsIgnoreCase(meta.type());
        ReturnResult<String> ddl = view ? ReturnResult.ok(null)
                : dbConsoleController.getTableDdl(resolvedTable, null, request.datasourceId(), db, properties);
        ReturnResult<List<DbColumnVO>> columns =
                dbConsoleController.getTableColumns(resolvedTable, null, request.datasourceId(), db, properties);
        ReturnResult<List<Map<String, Object>>> indexes = view ? ReturnResult.ok(List.of())
                : dbConsoleController.getTableIndexes(resolvedTable, null, request.datasourceId(), db, properties);
        ReturnResult<List<Map<String, Object>>> foreignKeys = view ? ReturnResult.ok(List.of())
                : dbConsoleController.getForeignKeys(resolvedTable, null, request.datasourceId(), db, properties);
        if (!ddl.isSuccess() || !columns.isSuccess() || !indexes.isSuccess() || !foreignKeys.isSuccess()) {
            return ReturnResult.error(!ddl.isSuccess() ? ddl.getMsg()
                    : !columns.isSuccess() ? columns.getMsg()
                    : !indexes.isSuccess() ? indexes.getMsg() : foreignKeys.getMsg());
        }
        return ReturnResult.ok(new DbTableDetailVO(meta.name(), meta.type(), meta.remark(),
                ddl.getData(), columns.getData(), indexes.getData(), foreignKeys.getData()));
    }

    /**
     * 获取表数据分页。
     *
     * @param db       物理库名
     * @param table    表或视图名
     * @param request  Bean 与临时账号
     * @param username 临时账号请求头
     * @param password 临时口令请求头
     * @param page     页码
     * @param pageSize 每页条数
     * @param orderBy  排序列
     * @param orderDir 排序方向
     * @param count    是否统计总数
     * @param where    自由 WHERE 条件
     * @param filters  结构化筛选 JSON
     * @return 表数据分页结果
     */
    @Operation(summary = "获取表数据分页")
    @GetMapping("/{db}/tables/{table}/data")
    public ReturnResult<DbTableDataVO> tableData(
            @PathVariable String db,
            @PathVariable String table,
            @ModelAttribute DbConnectionRequest request,
            @RequestHeader(value = USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = PASSWORD_HEADER, required = false) String password,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int pageSize,
            @RequestParam(required = false) String orderBy,
            @RequestParam(required = false) String orderDir,
            @RequestParam(defaultValue = "true") boolean count,
            @RequestParam(required = false) String where,
            @RequestParam(required = false) String filters) {
        DbConnectionProperties properties = mergeProperties(request.properties(), username, password);
        String denied = requireVisible(db, request.datasourceId(), properties);
        if (denied != null) {
            return ReturnResult.error(denied);
        }
        return dbConsoleController.getTableData(table, page, pageSize, orderBy, orderDir, null,
                request.datasourceId(), db, count, where, filters, properties);
    }

    /**
     * 列举当前数据源下，本次数据库账号可见的库。
     *
     * @param request 数据源与临时账号
     * @return 数据库名列表
     */
    @Operation(summary = "列举可见数据库")
    @GetMapping
    public ReturnResult<List<String>> list(
            @ModelAttribute DbConnectionRequest request,
            @RequestHeader(value = USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = PASSWORD_HEADER, required = false) String password) {
        return dbConsoleController.listDatabases(null, request.datasourceId(),
                mergeProperties(request.properties(), username, password));
    }

    /**
     * 创建数据库，仅管理员可调用。
     *
     * @param request 创建参数
     * @return 创建结果
     */
    @Operation(summary = "创建数据库")
    @Permission("admin")
    @PostMapping
    public ReturnResult<Boolean> create(@RequestBody DbCreateRequest request) {
        DbDatabaseDTO target = new DbDatabaseDTO(request.name(), null, request.charset(),
                request.collation(), request.datasourceId(), request.properties());
        return dbConsoleController.createDatabase(target);
    }

    /**
     * 删除数据库，仅管理员可调用且目标库不能是当前连接挂载的库。
     *
     * @param db      物理库名
     * @param request 数据源与临时账号
     * @return 删除结果
     */
    @Operation(summary = "删除数据库")
    @Permission("admin")
    @DeleteMapping("/{db}")
    public ReturnResult<Boolean> delete(
            @PathVariable String db,
            @ModelAttribute DbConnectionRequest request,
            @RequestHeader(value = USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = PASSWORD_HEADER, required = false) String password) {
        DbConnectionProperties properties = mergeProperties(request.properties(), username, password);
        ReturnResult<List<String>> visible = dbConsoleController.listDatabases(
                null, request.datasourceId(), properties);
        if (!visible.isSuccess()) {
            return ReturnResult.error(visible.getMsg());
        }
        if (!containsDatabase(visible.getData(), db)) {
            return ReturnResult.error("数据库不存在或当前账号不可见: " + db);
        }
        return dbConsoleController.dropDatabase(null, request.datasourceId(), db, properties);
    }

    /**
     * 在指定库执行单条 SQL。
     *
     * @param db      物理库名
     * @param request SQL 与临时账号
     * @return SQL 执行结果
     */
    @Operation(summary = "执行 SQL")
    @PostMapping("/{db}/sql")
    public ReturnResult<DbSqlResultVO> sql(@PathVariable String db,
                                           @RequestBody DbSqlRequest request) {
        String denied = requireVisible(db, request.datasourceId(), request.properties());
        if (denied != null) {
            return ReturnResult.error(denied);
        }
        DbSqlExecuteDTO target = new DbSqlExecuteDTO(request.sql(), null, db,
                request.stopOnError(), request.params(), null, request.datasourceId(), request.properties());
        return dbConsoleController.executeDbSql(target);
    }

    /**
     * 在指定库批量执行 SQL 脚本。
     *
     * @param db      物理库名
     * @param request SQL 脚本与临时账号
     * @return 批量执行结果
     */
    @Operation(summary = "批量执行 SQL")
    @PostMapping("/{db}/sql/batch")
    public ReturnResult<DbSqlBatchVO> sqlBatch(@PathVariable String db,
                                               @RequestBody DbSqlRequest request) {
        String denied = requireVisible(db, request.datasourceId(), request.properties());
        if (denied != null) {
            return ReturnResult.error(denied);
        }
        DbSqlExecuteDTO target = new DbSqlExecuteDTO(request.sql(), null, db,
                request.stopOnError(), request.params(), null, request.datasourceId(), request.properties());
        return dbConsoleController.executeDbSqlBatch(target);
    }

    /**
     * 查询指定库结构。
     *
     * @param db      物理库名
     * @param request 数据源与临时账号
     * @return 数据库结构
     */
    @Operation(summary = "查询数据库结构")
    @GetMapping("/{db}/schema")
    public ReturnResult<DbSchemaVO> schema(
            @PathVariable String db,
            @ModelAttribute DbConnectionRequest request,
            @RequestHeader(value = USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = PASSWORD_HEADER, required = false) String password) {
        DbConnectionProperties properties = mergeProperties(request.properties(), username, password);
        String denied = requireVisible(db, request.datasourceId(), properties);
        if (denied != null) {
            return ReturnResult.error(denied);
        }
        try {
            DocumentData data = dbSchemaService.schema(null, request.datasourceId(), db, properties);
            return ReturnResult.ok(new DbSchemaVO(data.getDatabaseName(), data.getProductName(),
                    data.getProductVersion(), data.getTables()));
        } catch (Exception e) {
            return ReturnResult.error("查询数据库结构失败: " + e.getMessage());
        }
    }

    /**
     * 合并查询参数与请求头中的临时账号；请求头优先。
     *
     * @param bound    查询参数绑定结果
     * @param username 请求头账号
     * @param password 请求头口令
     * @return 临时账号
     */
    private static DbConnectionProperties mergeProperties(DbConnectionProperties bound,
                                                          String username, String password) {
        if (username == null || username.isBlank()) {
            return bound;
        }
        return new DbConnectionProperties(username, password);
    }

    /**
     * 校验目标库在当前数据库账号下可见。
     *
     * @param db           物理库名
     * @param datasourceId 运行时 DataSource Bean 标识
     * @param properties   临时账号
     * @return 拒绝原因；通过返回 null
     */
    private String requireVisible(String db, String datasourceId, DbConnectionProperties properties) {
        ReturnResult<List<String>> visible = dbConsoleController.listDatabases(null, datasourceId, properties);
        if (!visible.isSuccess()) {
            return visible.getMsg();
        }
        return containsDatabase(visible.getData(), db)
                ? null : "数据库不存在或当前账号不可见: " + db;
    }

    /**
     * 按数据库名大小写不敏感匹配。
     *
     * @param databases 数据库列表
     * @param target    目标库名
     * @return 是否存在
     */
    private static boolean containsDatabase(List<String> databases, String target) {
        if (databases == null || target == null) {
            return false;
        }
        String normalized = target.trim();
        return databases.stream().anyMatch(name -> name != null && name.equalsIgnoreCase(normalized));
    }
}
