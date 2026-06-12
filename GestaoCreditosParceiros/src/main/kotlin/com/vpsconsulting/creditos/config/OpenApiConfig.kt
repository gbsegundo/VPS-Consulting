package com.vpsconsulting.creditos.config

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Contact
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.info.License
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import io.swagger.v3.oas.models.servers.Server
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class OpenApiConfig(
    @Value("\${server.port:8080}") private val serverPort: Int
) {

    @Bean
    fun customOpenAPI(): OpenAPI {
        val securityScheme = SecurityScheme()
            .name("bearer-jwt")
            .type(SecurityScheme.Type.HTTP)
            .scheme("bearer")
            .bearerFormat("JWT")
            .description("Obtenha o token em POST /api/v1/auth/token")

        return OpenAPI()
            .info(
                Info()
                    .title("Gestão de Créditos para Parceiros")
                    .description(
                        """
                        API REST para gestão de créditos B2B com suporte a alta concorrência,
                        idempotência, conciliação de transações pendentes e notificações via mensageria.
                        """.trimIndent()
                    )
                    .version("1.0.0")
                    .contact(Contact().name("VPS Consulting").email("dev@vpsconsulting.com"))
                    .license(License().name("MIT"))
            )
            .components(Components().addSecuritySchemes("bearer-jwt", securityScheme))
            .addSecurityItem(SecurityRequirement().addList("bearer-jwt"))
            .addServersItem(Server().url("http://localhost:$serverPort").description("Local"))
    }
}
