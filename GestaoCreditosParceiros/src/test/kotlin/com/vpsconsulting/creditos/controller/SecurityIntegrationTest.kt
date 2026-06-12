package com.vpsconsulting.creditos.controller

import com.fasterxml.jackson.databind.ObjectMapper
import com.vpsconsulting.creditos.dto.TokenRequest
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("security-it")
class SecurityIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Test
    fun `endpoint protegido sem token deve retornar 401`() {
        val partnerId = UUID.randomUUID()

        mockMvc.get("/api/v1/partners/$partnerId/balance")
            .andExpect {
                status { isUnauthorized() }
            }
    }

    @Test
    fun `endpoint protegido com token valido deve retornar 200`() {
        val token = obtainAccessToken()
        val partnerId = UUID.randomUUID()

        mockMvc.get("/api/v1/partners/$partnerId/balance") {
            header("Authorization", "Bearer $token")
        }.andExpect {
            status { isOk() }
            jsonPath("$.partnerId") { value(partnerId.toString()) }
        }
    }

    private fun obtainAccessToken(): String {
        val response = mockMvc.post("/api/v1/auth/token") {
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(TokenRequest("partner-api", "partner-secret"))
        }.andReturn()

        return objectMapper.readTree(response.response.contentAsString).get("accessToken").asText()
    }
}
