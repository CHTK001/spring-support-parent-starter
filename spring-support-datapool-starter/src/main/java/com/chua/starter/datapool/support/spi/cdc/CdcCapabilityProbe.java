package com.chua.starter.datapool.support.spi.cdc;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.starter.datapool.support.entity.MsDatasource;

import java.sql.Connection;

/**
 * CDC 能力探测扩展点：判断一个数据源是否支持变更数据捕获（Change Data Capture）。
 *
 * <p><b>为什么单独一个 SPI</b>：同步管理现有两种模式（全量 / 增量水位）都是「按字段轮询拉取」，
 * 捕获不到物理删除、要求存在单调递增字段、延迟受调度粒度限制。CDC 读数据库日志（MySQL binlog /
 * PostgreSQL WAL）顺流消费，没有这些限制。但并非所有数据库都具备可用日志——MySQL 需要 binlog
 * 打开且 {@code binlog_format=ROW}、账号具备 REPLICATION 权限；PostgreSQL 需要
 * {@code wal_level=logical}；其它数据库可能完全没有实现。</p>
 *
 * <p>本 SPI 只回答「这个数据源现在能不能用 CDC」，不负责启动捕获。SB 装配时先探测，
 * 探测通过才把 CDC 模式暴露给用户；探测失败要把<b>具体缺口</b>带回界面（例如「binlog 未开启」），
 * 不能让用户看到「不支持」却不知道去哪改。</p>
 *
 * <p><b>实现约定</b>：实现类由 SPI 无参构造创建，需要 Spring Bean 时用
 * {@code SpringServiceAutowire} 做字段注入，不要写 {@code @Autowired}。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi(CdcCapabilityProbe.SPI_NAME)
public interface CdcCapabilityProbe {

    /**
     * 扩展点名称。
     */
    String SPI_NAME = "cdc-capability-probe";

    /**
     * 扩展点名称，用于日志与排查。
     *
     * @return 实现名，如 {@code mysql} / {@code postgresql}
     */
    String name();

    /**
     * 是否接管该类型数据源的 CDC 探测。
     *
     * @param datasourceType 数据源类型（{@link MsDatasource#getDatasourceType()}）
     * @return 接管返回 true
     */
    boolean supports(String datasourceType);

    /**
     * 探测该数据源当前的 CDC 可用性。
     *
     * <p>本方法必须是<b>只读探测</b>：不得建立复制连接、不得订阅、不得修改源库任何配置。
     * 允许执行 {@code SHOW VARIABLES} / {@code SELECT} 这类读取语句。</p>
     *
     * <p>连接失败不应抛异常，而应返回 {@link CdcCapability#unavailable} 并带上失败原因——
     * 界面本就要展示「为什么不可用」，抛异常会把可读原因变成通用错误页。</p>
     *
     * @param row        数据源台账记录
     * @param connection 已建立的连接（可复用，避免重复建连开销）；为 null 时实现可自行建连
     * @return 探测结果，不带 null
     */
    CdcCapability probe(MsDatasource row, Connection connection);
}
