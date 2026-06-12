package com.vpsconsulting.creditos

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles

@SpringBootTest
@ActiveProfiles("test")
class GestaoCreditosParceirosApplicationTest {

    @Test
    fun `contexto Spring deve carregar com perfil test`() {
        // smoke test: valida wiring de beans e configuração base da aplicação
    }
}
