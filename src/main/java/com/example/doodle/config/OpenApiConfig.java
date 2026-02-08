package com.example.doodle.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI/Swagger configuration for API documentation.
 * Includes JWT bearer authentication so the reviewer can test
 * protected endpoints directly from the Swagger UI.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI doodleOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Mini Doodle API")
                        .description("Meeting scheduling platform - manage time slots, book meetings, and query availability.\n\n"
                                + "**Authentication:** Use `/api/v1/auth/register` or `/api/v1/auth/login` to get a JWT token, "
                                + "then click the **Authorize** button above and enter: `Bearer <your-token>`")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("Doodle Team")
                                .email("team@doodle.example.com")))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Enter your JWT token obtained from /api/v1/auth/register or /api/v1/auth/login")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}

