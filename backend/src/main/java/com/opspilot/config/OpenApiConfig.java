package com.opspilot.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI opsPilotOpenApi() {
        SecurityScheme bearer = new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT")
                .description("Paste the access token returned by POST /api/v1/auth/login");

        return new OpenAPI()
                .info(new Info()
                        .title("OpsPilot AI API")
                        .version("1.0.0")
                        .description("""
                                Enterprise engineering operations copilot API.

                                All operational data is simulated demo data. The rule-based investigation
                                engine is deterministic and every diagnosis includes the supporting evidence.
                                Sensitive remediation actions require an independent human approval.
                                """)
                        .contact(new Contact().name("OpsPilot AI")))
                .components(new Components().addSecuritySchemes("bearerAuth", bearer))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
