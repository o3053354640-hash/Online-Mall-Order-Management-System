package com.example.shop.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Paths;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Value("${app.upload-dir:uploads}")
    private String uploadDir;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/static/**")
                .addResourceLocations("classpath:/static/");
        String uploads = Paths.get(uploadDir).toAbsolutePath().normalize().toUri().toString();
        if (!uploads.endsWith("/")) {
            uploads += "/";
        }
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(uploads);
    }
}
