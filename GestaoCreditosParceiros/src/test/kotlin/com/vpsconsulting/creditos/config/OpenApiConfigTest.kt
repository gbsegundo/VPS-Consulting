package com.vpsconsulting.creditos.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class OpenApiConfigTest {

    @Test
    fun `customOpenAPI deve expor metadados e seguranca JWT`() {
        val openApi = OpenApiConfig(serverPort = 8090).customOpenAPI()

        assertEquals("Gestão de Créditos para Parceiros", openApi.info.title)
        assertEquals("1.0.0", openApi.info.version)
        assertNotNull(openApi.components.securitySchemes["bearer-jwt"])
        assertEquals("http://localhost:8090", openApi.servers.first().url)
    }
}
