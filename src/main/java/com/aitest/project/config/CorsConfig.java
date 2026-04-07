package com.aitest.project.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS Configuration for Angular Frontend Integration
 * 
 * This configuration allows the Angular frontend (http://localhost:4200) 
 * to make requests to the Spring Boot backend.
 * 
 * IMPORTANT: Update allowedOrigins for production deployment!
 */
@Configuration
public class CorsConfig {
    
    @Bean
    public WebMvcConfigurer corsConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/api/**")
                    // Development: Allow Angular dev server
                    .allowedOrigins(
                        "http://localhost:4200",      // Angular dev server
                        "http://127.0.0.1:4200"       // Alternative localhost
                    )
                    // Production: Uncomment and update with your domain
                    // .allowedOrigins("https://yourfrontend.com")
                    
                    // Allow these HTTP methods
                    .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                    
                    // Allow all headers
                    .allowedHeaders("*")
                    
                    // Allow credentials (cookies, authorization headers)
                    .allowCredentials(true)
                    
                    // Cache preflight response for 1 hour
                    .maxAge(3600);
            }
        };
    }
}
