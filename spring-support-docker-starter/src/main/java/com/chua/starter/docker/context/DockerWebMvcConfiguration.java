package com.chua.starter.docker.context;

import lombok.Generated;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class DockerWebMvcConfiguration implements WebMvcConfigurer {
   private final DockerHostTokenInterceptor hostTokenInterceptor;

   public void addInterceptors(InterceptorRegistry registry) {
      registry.addInterceptor(this.hostTokenInterceptor).addPathPatterns(new String[]{"/ms/server/docker/**"});
   }

   @Generated
   public DockerWebMvcConfiguration(final DockerHostTokenInterceptor hostTokenInterceptor) {
      this.hostTokenInterceptor = hostTokenInterceptor;
   }
}
