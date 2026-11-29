// [P3C A20 豁免] A20/A30/A31: 含日志/界面/SQL 字符串字面量等非业务魔法值场景，豁免。
package com.chua.starter.datasource.configuration;

import com.chua.datasource.support.engine.DataSourceConversion;
import com.chua.datasource.support.engine.ShardingConversionOptions;
import com.chua.starter.datasource.properties.ShardingDataSourceProperties;
import com.chua.starter.datasource.support.DataSourceContextSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.chua.common.support.utils.StringUtils;

/**
 * 分库分表sphere 分库分表自动配置。
 * <p>
 * {@code plugin.datasource.sharding} 支持列表形态：每个配置项注册为独立的
 * 分片数据源 Bean（{@code name} 指定 Bean 名，缺省 {@code shardingDataSource}），
 * 由 {@link ShardingDataSourceRegistrar} 在 Bean 定义阶段完成注册；
 * 兼容旧的单对象写法（等价于单元素列表）。
 * </p>
 *
 * <p>
 * 用户可注册名为 {@code shardingV5Conversion} 的 {@link DataSourceConversion}
 * Bean 覆盖默认行为；否则在实际构建数据源时查询当前 SPI 扩展。
 * </p>
 *
 * @since 2026/07/14
 * @author CH
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
public class ShardingAutoConfiguration {

    /**
     * 注册分库分表数据源注册器。
     *
     * <p>静态 {@code @Bean} + {@link org.springframework.beans.factory.config.BeanFactoryPostProcessor}：
     * 在 Bean 定义加载阶段把 {@code plugin.datasource.sharding} 列表逐项注册为
     * 独立数据源 Bean，支持 {@code name} 自定义 Bean 名、同名冲突告警跳过、
     * {@code enabled=false} 跳过；旧的单对象写法等价于单元素列表。</p>
     *
     * @param environment 环境配置
     * @return 分片数据源注册器
     */
    @Bean
    public static ShardingDataSourceRegistrar shardingDataSourceRegistrar(Environment environment) {
        return new ShardingDataSourceRegistrar(environment);
    }

    /**
     * 将配置翻译为单次转换的不可变规则，不修改共享 SPI 对象。
     * @param properties 属性
     * @return 本次转换的分片规则
     */
    static ShardingConversionOptions configureSharding(ShardingDataSourceProperties properties) {
        List<ShardingConversionOptions.Algorithm> algorithms = new ArrayList<>();
        List<ShardingConversionOptions.Table> tables = new ArrayList<>();
        List<ShardingConversionOptions.Database> databases = new ArrayList<>();

        // 配置分表规则
        if (properties.getTables() != null) {
            for (ShardingDataSourceProperties.ShardingTableConfig tableConfig : properties.getTables()) {
                String logicTable = tableConfig.getLogicTable();
                String shardingColumn = tableConfig.getShardingColumn();
                String timeUnit = tableConfig.getTimeUnit();

                if (StringUtils.isNotEmpty(timeUnit)) {
 // 时间分片：使用 间隔 算法
                    String algoName = "interval_" + logicTable;
                    Map<String, String> algoProps = new HashMap<>();
                    algoProps.put("datetime-pattern", "yyyy-MM-dd");
                    algoProps.put("datetime-lower", "2000-01-01");
                    algoProps.put("datetime-upper", "2099-12-31");
                    algoProps.put("datetime-partition-pattern", getTimePartitionPattern(timeUnit));

                    algorithms.add(new ShardingConversionOptions.Algorithm(algoName, "INTERVAL", algoProps));
                    // 时间分片使用 12 个分片（覆盖一年）
                    tables.add(new ShardingConversionOptions.Table(logicTable, shardingColumn, 12, algoName));
                    log.info("[Sharding] 配置时间分片表: {} (列: {}, 单位: {})", logicTable, shardingColumn, timeUnit);
                } else {
                    // 普通分片：使用 MOD 算法
                    String algoName = "mod_" + logicTable;
                    algorithms.add(new ShardingConversionOptions.Algorithm(algoName, "MOD", Map.of()));
                    tables.add(new ShardingConversionOptions.Table(logicTable, shardingColumn, 16, algoName));
                    log.info("[Sharding] 配置普通分片表: {} (列: {})", logicTable, shardingColumn);
                }
            }
        }

 // 配置分库规则：分库与分表同前缀/同分片列对齐（原固定前缀 "db"/"用户_id" 与表前缀不匹配，
 // 导致 finddb配置 永远找不到分库配置、分库+分表分支从不激活——修正为按表逐表注册）
        boolean dbShardingEnabled = properties.getDatabases() != null && properties.getDatabases().size() > 1;
        if (dbShardingEnabled) {
            String algoName = "db_mod";
            algorithms.add(new ShardingConversionOptions.Algorithm(algoName, "MOD", Map.of()));
            if (properties.getTables() != null) {
                for (ShardingDataSourceProperties.ShardingTableConfig tableConfig : properties.getTables()) {
                    // 分库使用与分表相同的分片列，按库数 MOD 路由
                    databases.add(new ShardingConversionOptions.Database(tableConfig.getLogicTable(),
                            tableConfig.getShardingColumn(), properties.getDatabases().size(), algoName));
                }
            }
            log.info("[Sharding] 配置分库: {} 个数据库", properties.getDatabases().size());
        }

        return new ShardingConversionOptions(true, algorithms, tables, databases);
    }

    /**
     * 根据时间单位返回分片模式
     * @param timeUnit 时间unit
     * @return 获取时间分区模式的结果
     */
    private static String getTimePartitionPattern(String timeUnit) {
        switch (timeUnit.toUpperCase()) {
            case "YEAR":
                return "yyyy";
            case "QUARTER":
                return "yyyyQ";
            case "MONTH":
                return "yyyyMM";
            case "WEEK":
                return "yyyyww";
            case "DAY":
                return "yyyyMMdd";
            case "HOUR":
                return "yyyyMMddHH";
            default:
                return "yyyyMM";
        }
    }

    /**
     * 收集所有已注册的数据源（过滤动态路由数据源和分片数据源）
     * @return collect数据源的结果
     */
    static List<DataSource> collectDataSources() {
        Map<String, DataSource> allDataSources = DataSourceContextSupport.getAllDataSources();
        List<DataSource> result = new ArrayList<>();

        for (Map.Entry<String, DataSource> entry : allDataSources.entrySet()) {
            String name = entry.getKey();
            DataSource ds = entry.getValue();

            // 跳过分片数据源自身（含列表化自定义 Bean 名）
            if ("shardingDataSource".equals(name) || DataSourceContextSupport.SHARDING_BEAN_NAMES.contains(name)) {
                continue;
            }

            // 跳过动态路由数据源
            if (ds instanceof org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource) {
                continue;
            }

            result.add(ds);
        }

        return result;
    }
}
