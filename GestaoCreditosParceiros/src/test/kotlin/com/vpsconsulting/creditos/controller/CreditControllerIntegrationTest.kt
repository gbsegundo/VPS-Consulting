package com.vpsconsulting.creditos.controller

import com.fasterxml.jackson.databind.ObjectMapper
import com.vpsconsulting.creditos.dto.CreditRequest
import com.vpsconsulting.creditos.dto.DebitRequest
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CreditControllerIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    private val partnerId = UUID.randomUUID()

    @Test
    fun `GET balance deve retornar saldo zero para novo parceiro`() {
        mockMvc.get("/api/v1/partners/$partnerId/balance")
            .andExpect {
                status { isOk() }
                jsonPath("$.partnerId") { value(partnerId.toString()) }
                jsonPath("$.balance") { value(0) }
            }
    }

    @Test
    fun `POST credits deve adicionar creditos com idempotency key`() {
        val request = CreditRequest(BigDecimal("1500.00"), "Bonus parceiro")

        mockMvc.post("/api/v1/partners/$partnerId/credits") {
            contentType = MediaType.APPLICATION_JSON
            header("Idempotency-Key", "api-credit-001")
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isCreated() }
            jsonPath("$.status") { value("CONCLUIDA") }
            jsonPath("$.type") { value("CREDITO") }
            jsonPath("$.amount") { value(1500.00) }
        }

        mockMvc.get("/api/v1/partners/$partnerId/balance")
            .andExpect {
                status { isOk() }
                jsonPath("$.balance") { value(1500.00) }
            }
    }

    @Test
    fun `POST consume deve retornar 422 quando saldo insuficiente`() {
        val credit = CreditRequest(BigDecimal("50.00"), "Credito pequeno")
        mockMvc.post("/api/v1/partners/$partnerId/credits") {
            contentType = MediaType.APPLICATION_JSON
            header("Idempotency-Key", "api-credit-small")
            content = objectMapper.writeValueAsString(credit)
        }

        val debit = DebitRequest(BigDecimal("100.00"), "Venda grande")
        mockMvc.post("/api/v1/partners/$partnerId/credits/consume") {
            contentType = MediaType.APPLICATION_JSON
            header("Idempotency-Key", "api-debit-fail")
            content = objectMapper.writeValueAsString(debit)
        }.andExpect {
            status { isUnprocessableEntity() }
            jsonPath("$.message") { value(containsString("Saldo insuficiente")) }
        }
    }

    @Test
    fun `GET transactions deve listar historico`() {
        val credit = CreditRequest(BigDecimal("75.00"), "Credito historico")
        mockMvc.post("/api/v1/partners/$partnerId/credits") {
            contentType = MediaType.APPLICATION_JSON
            header("Idempotency-Key", "api-hist-credit")
            content = objectMapper.writeValueAsString(credit)
        }

        mockMvc.get("/api/v1/partners/$partnerId/transactions?page=0&size=10")
            .andExpect {
                status { isOk() }
                jsonPath("$.totalElements") { value(1) }
                jsonPath("$.content[0].description") { value("Credito historico") }
            }
    }

    @Test
    fun `POST consume deve debitar creditos com sucesso`() {
        val credit = CreditRequest(BigDecimal("200.00"), "Credito para consumo")
        mockMvc.post("/api/v1/partners/$partnerId/credits") {
            contentType = MediaType.APPLICATION_JSON
            header("Idempotency-Key", "api-credit-for-consume")
            content = objectMapper.writeValueAsString(credit)
        }

        val debit = DebitRequest(BigDecimal("75.00"), "Venda ok")
        mockMvc.post("/api/v1/partners/$partnerId/credits/consume") {
            contentType = MediaType.APPLICATION_JSON
            header("Idempotency-Key", "api-debit-success")
            content = objectMapper.writeValueAsString(debit)
        }.andExpect {
            status { isCreated() }
            jsonPath("$.status") { value("CONCLUIDA") }
            jsonPath("$.type") { value("DEBITO") }
        }

        mockMvc.get("/api/v1/partners/$partnerId/balance")
            .andExpect {
                status { isOk() }
                jsonPath("$.balance") { value(125.00) }
            }
    }

    @Test
    fun `POST credits sem idempotency key deve retornar 400`() {
        val request = CreditRequest(BigDecimal("10.00"), "Sem chave")
        mockMvc.post("/api/v1/partners/$partnerId/credits") {
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isBadRequest() }
        }
    }

    @Test
    fun `POST credits com valor invalido deve retornar 400`() {
        val request = CreditRequest(BigDecimal("-10.00"), "Valor negativo")
        mockMvc.post("/api/v1/partners/$partnerId/credits") {
            contentType = MediaType.APPLICATION_JSON
            header("Idempotency-Key", "api-invalid-amount")
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.message") { value(containsString("amount")) }
        }
    }
}
