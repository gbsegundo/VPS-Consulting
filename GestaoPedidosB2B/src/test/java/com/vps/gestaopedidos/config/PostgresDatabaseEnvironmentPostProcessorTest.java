package com.vps.gestaopedidos.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PostgresDatabaseEnvironmentPostProcessorTest {

    private final PostgresDatabaseEnvironmentPostProcessor processor =
            new PostgresDatabaseEnvironmentPostProcessor();

    @Test
    @DisplayName("Deve ignorar bootstrap quando auto-create está desabilitado")
    void shouldSkipWhenAutoCreateDisabled() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("app.database.auto-create", "false");

        assertThatCode(() -> processor.postProcessEnvironment(environment, new SpringApplication()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Deve ignorar bootstrap no profile test")
    void shouldSkipOnTestProfile() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        environment.setProperty("app.database.auto-create", "true");

        assertThatCode(() -> processor.postProcessEnvironment(environment, new SpringApplication()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Deve falhar com credenciais administrativas inválidas")
    void shouldFailWithInvalidCredentials() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("app.database.auto-create", "true")
                .withProperty("app.database.admin-user", "invalid")
                .withProperty("app.database.admin-password", "invalid")
                .withProperty("DB_HOST", "localhost")
                .withProperty("DB_PORT", "59999")
                .withProperty("DB_USER", "gestao_pedidos")
                .withProperty("DB_PASSWORD", "gestao_pedidos")
                .withProperty("DB_NAME", "gestao_pedidos");

        assertThatThrownBy(() -> processor.postProcessEnvironment(environment, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Failed to prepare PostgreSQL infrastructure");
    }

    @Nested
    @Testcontainers(disabledWithoutDocker = true)
    class WithPostgres {

        @Container
        static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
                .withDatabaseName("postgres")
                .withUsername("postgres")
                .withPassword("postgres");

        @Test
        @DisplayName("Deve criar usuário e banco via EnvironmentPostProcessor")
        void shouldCreateDatabaseThroughProcessor() {
            MockEnvironment environment = new MockEnvironment()
                    .withProperty("app.database.auto-create", "true")
                    .withProperty("app.database.admin-user", postgres.getUsername())
                    .withProperty("app.database.admin-password", postgres.getPassword())
                    .withProperty("DB_HOST", postgres.getHost())
                    .withProperty("DB_PORT", String.valueOf(postgres.getMappedPort(5432)))
                    .withProperty("DB_USER", "gestao_pedidos_epp")
                    .withProperty("DB_PASSWORD", "gestao_pedidos")
                    .withProperty("DB_NAME", "gestao_pedidos_epp");

            assertThatCode(() -> processor.postProcessEnvironment(environment, new SpringApplication()))
                    .doesNotThrowAnyException();
        }
    }
}
