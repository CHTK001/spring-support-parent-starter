package com.chua.starter.docker.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

@AutoConfiguration
@ComponentScan(
   basePackages = {"com.chua.starter.docker"}
)
public class DockerAutoConfiguration {
}
