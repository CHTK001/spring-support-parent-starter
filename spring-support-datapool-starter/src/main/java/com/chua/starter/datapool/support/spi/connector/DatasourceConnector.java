package com.chua.starter.datapool.support.spi.connector;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.starter.datapool.support.entity.MsDatasource;
import com.chua.starter.datapool.support.model.DataSourceVO;
import com.chua.starter.datapool.support.model.DatasourceJdbcInfo;
import com.chua.starter.datapool.support.model.DbConnectionProperties;
import com.chua.starter.datapool.support.support.DatasourceProbeSupport;

import java.sql.Connection;

/**
 * 数据源连接扩展点：把「一种数据源怎么建连、怎么探活」收敛成一个实现。
 *
 * <p><b>为什么要有这一层</b>：本模块原先在
 * {@code DatasourceServiceImpl#connection(Long)} 里用 {@code if} 硬编码了三类分支
 * —— 应用主库取 Spring 的 {@link javax.sql.DataSource}、Calcite 合并源走成员装配、
 * 其余 JDBC 走 {@code DriverManager} 自建连接。三类分支散落在
 * {@code connection} / {@code newConnection} / {@code probe} / {@code jdbcInfo}
 * 四处，每加一种来源就要改四遍，改漏一处就是「能连上但打不开表」这类半通状态。</p>
 *
 * <p>改为扩展点之后，服务层只做一次分发（{@link DatasourceConnectorRegistry}），
 * 新增一种数据源只需提交一个实现类并注册别名，不必再动调用方。四类实现：</p>
 * <ul>
 *   <li>{@code app} —— 应用主库，直接复用容器里的 {@code DataSource} bean；</li>
 *   <li>{@code jdbc} —— 台账里的 JDBC 族（jdbc / clickhouse / duckdb），自建连接并做空闲复用；</li>
 *   <li>{@code calcite} —— 合并数据源，按成员装配联邦 schema；</li>
 *   <li>{@code socket} —— 非 JDBC 的中间件（redis / kafka / prometheus …），只做 TCP 探活。</li>
 * </ul>
 *
 * <p><strong>实现约定</strong>：实现类由 SPI 以无参构造创建，再由
 * {@code SpringServiceAutowire} 补字段注入，因此依赖必须写成
 * {@code @Autowired} 字段，不能只依赖构造器注入。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi(DatasourceConnector.SPI_NAME)
public interface DatasourceConnector {

    /**
     * 扩展点名称。
     */
    String SPI_NAME = "datasource-connector";

    /**
     * 扩展别名，用于日志与排障。
     *
     * @return 别名，如 {@code app} / {@code jdbc} / {@code calcite} / {@code socket}
     */
    String name();

    /**
     * 是否接管该类型的数据源。
     *
     * @param type 归一后的小写类型；应用主库传入 {@code app}
     * @return 接管返回 true
     */
    boolean supports(String type);

    /**
     * 取本次操作独占的连接租约。
     *
     * <p>调用方必须用 try-with-resources 关闭；池化实现将连接归还原池，
     * 非池化实现释放底层连接。不能向并发请求借出同一条物理连接。</p>
     *
     * @param datasourceId 数据源 ID；应用主库为 null 或 {@code 0}
     * @param row          台账记录；应用主库为 null
     * @return 连接
     * @throws Exception 建连失败
     */
    Connection connection(Long datasourceId, MsDatasource row) throws Exception;

    /**
     * 取连接并应用临时数据库账号。
     *
     * <p>默认只允许没有账号覆盖的实现复用原连接路径；需要支持临时账号的
     * 应用主库与 JDBC 台账实现必须显式覆写。</p>
     *
     * @param datasourceId 数据源 ID
     * @param row          台账记录
     * @param properties   临时数据库账号
     * @return 连接
     * @throws Exception 建连失败或不支持账号覆盖
     */
    default Connection connection(Long datasourceId, MsDatasource row,
                                  DbConnectionProperties properties) throws Exception {
        if (properties == null || !properties.hasUsername()) {
            return connection(datasourceId, row);
        }
        throw new IllegalArgumentException("该数据源不支持临时数据库账号");
    }

    /**
     * 取一条独占管理生命周期的连接（主库仍从容器连接池借出）。
     *
     * @param datasourceId 数据源 ID；应用主库为 null 或 {@code 0}
     * @param row          台账记录；应用主库为 null
     * @return 新建连接
     * @throws Exception 建连失败
     */
    Connection newConnection(Long datasourceId, MsDatasource row) throws Exception;

    /**
     * 取独立连接并应用临时数据库账号。
     *
     * @param datasourceId 数据源 ID
     * @param row          台账记录
     * @param properties   临时数据库账号
     * @return 新连接
     * @throws Exception 建连失败或不支持账号覆盖
     */
    default Connection newConnection(Long datasourceId, MsDatasource row,
                                     DbConnectionProperties properties) throws Exception {
        if (properties == null || !properties.hasUsername()) {
            return newConnection(datasourceId, row);
        }
        throw new IllegalArgumentException("该数据源不支持临时数据库账号");
    }

    /**
     * 探活并测量两个延迟。
     *
     * @param datasourceId 数据源 ID；应用主库为 null 或 {@code 0}
     * @param row          台账记录；应用主库为 null
     * @param view         数据源视图，用于取类型与展示名；可为 null
     * @param host         实际目标主机（可能已被 SSH 隧道改写）
     * @param port         实际目标端口（可能已被 SSH 隧道改写），允许 null
     * @param timeoutMs    探测超时（毫秒）
     * @return 探活结果
     */
    DatasourceProbeSupport.ProbeOutcome probe(Long datasourceId, MsDatasource row, DataSourceVO view,
                                              String host, Integer port, int timeoutMs);

    /**
     * 取可直接交给 {@code DriverManager} 的 JDBC 三元组。
     *
     * <p>只有真正能拼出单一连接串的实现才有意义；应用主库与合并数据源没有单一
     * 连接串，应抛出 {@link UnsupportedOperationException} 并在信息里说明原因，
     * 而不是返回一个假 URL。</p>
     *
     * @param datasourceId 数据源 ID
     * @param row          台账记录
     * @return JDBC 三元组
     */
    DatasourceJdbcInfo jdbcInfo(Long datasourceId, MsDatasource row);

    /**
     * 清退该数据源的缓存连接（配置变更 / 删除时调用）。
     *
     * @param datasourceId 数据源 ID
     */
    default void evict(Long datasourceId) {
        // 无缓存连接的类型不需要做任何事
    }
}
