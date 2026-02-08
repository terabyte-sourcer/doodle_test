package com.example.doodle.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI/Swagger configuration for API documentation.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI doodleOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Mini Doodle API")
                        .description("Meeting scheduling platform - manage time slots, book meetings, and query availability")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("Doodle Team")
                                .email("team@doodle.example.com")));
    }
}

