package com.chua.starter.trace;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

/**
 * 链路追踪装配：只负责把本模块的控制器纳入宿主（核心能力在 utils 追踪门户）。
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration
@ComponentScan("com.chua.starter.trace")
public class TraceAutoConfiguration {
}
