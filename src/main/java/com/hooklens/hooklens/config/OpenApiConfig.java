
package com.hooklens.hooklens.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI hookLensOpenAPI() {

        return new OpenAPI()
                .info(new Info()
                        .title("HookLens - Webhook Inspector API")
                        .description(
                                "A secure Webhook Inspector API for creating endpoints, " +
                                        "receiving webhook events, inspecting payloads, and " +
                                        "managing API keys."
                        )
                        .version("1.0.0")
                )
                .components(new Components()
                        .addSecuritySchemes("Bearer Authentication",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                        )
                        .addSecuritySchemes("API Key Authentication",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.APIKEY)
                                        .in(SecurityScheme.In.HEADER)
                                        .name("X-API-Key")
                        )
                );
    }
}
