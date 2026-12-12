/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  lombok.Generated
 *  org.springframework.context.annotation.Configuration
 *  org.springframework.web.servlet.HandlerInterceptor
 *  org.springframework.web.servlet.config.annotation.InterceptorRegistry
 *  org.springframework.web.servlet.config.annotation.WebMvcConfigurer
 */
package com.chua.starter.docker.context;

import com.chua.starter.docker.context.DockerHostTokenInterceptor;
import lombok.Generated;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class DockerWebMvcConfiguration
implements WebMvcConfigurer {
    private final DockerHostTokenInterceptor hostTokenInterceptor;

    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor((HandlerInterceptor)this.hostTokenInterceptor).addPathPatterns(new String[]{"/ms/server/docker/**"});
    }

    @Generated
    public DockerWebMvcConfiguration(DockerHostTokenInterceptor hostTokenInterceptor) {
        this.hostTokenInterceptor = hostTokenInterceptor;
    }
}

