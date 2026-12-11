package com.chua.starter.tshark.support.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * 网络抓包业务的独立装配入口。
 *
 * <p>会话、解析、存储、推送和保留调度均由本模块装配，宿主无需补充业务扫描包。
 * Web 容器、数据库驱动和 Socket 协议实现由部署宿主选择。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration
@ComponentScan("com.chua.starter.tshark.support")
@MapperScan("com.chua.starter.tshark.support.mapper")
@EnableScheduling
@EnableTransactionManagement
public class TsharkAutoConfiguration {
}
