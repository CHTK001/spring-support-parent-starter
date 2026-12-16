package com.chua.starter.logger.skywalking;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Logger 的 SkyWalking OAP 配置（前缀 {@code plugin.logger.skywalking}）。
 *
 * <p>缺省地址 {@code http://127.0.0.1:12800}（本机 OAP 常用端口），需要时用
 * {@code plugin.logger.skywalking.url} 覆盖；桥接 Bean 缺省装配并把值写入进程级
 * {@code SkywalkingSettings}，本机无 OAP 时查询在运行期降级，不影响启动。
 * 链路上下文（agent）与 OAP 查询（{@code OtnlEngine}）都由 utils 提供。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "plugin.logger.skywalking")
public class LoggerSkywalkingProperties {

    /**
     * OAP 地址，缺省 {@code http://127.0.0.1:12800}；写入前会去掉尾部 {@code /} 与 {@code /graphql}
     */
    private String url = "http://127.0.0.1:12800";

    /**
     * OAP Basic 鉴权用户名
     */
    private String username;

    /**
     * OAP Basic 鉴权口令
     */
    private String password;

    /**
     * 单次查询超时（毫秒），{@code <=0} 时沿用 utils 默认值
     */
    private long timeout = 5000L;
}
