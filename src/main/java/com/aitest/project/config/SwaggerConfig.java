package com.aitest.project.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.Contact;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerConfig {

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Bash Command Executor API")
                        .version("1.0.0")
                        .description("API for executing multiple bash commands in a single process with comprehensive logging")
                        .contact(new Contact()
                                .name("API Support")
                                .email("support@example.com")));
    }
}
