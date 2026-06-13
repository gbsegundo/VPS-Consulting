package com.vps.gestaopedidos.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThatCode;

class PostgresDatabaseInitializerTest {

    @Test
    @DisplayName("Deve ignorar inicialização no profile test")
    void shouldSkipOnTestProfile() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        environment.setProperty("app.database.auto-create", "true");

        assertThatCode(() -> PostgresDatabaseInitializer.initialize(environment))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Deve ignorar inicialização quando auto-create está desabilitado")
    void shouldSkipWhenAutoCreateDisabled() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("app.database.auto-create", "false");

        assertThatCode(() -> PostgresDatabaseInitializer.initialize(environment))
                .doesNotThrowAnyException();
    }

    @Nested
    @Testcontainers(disabledWithoutDocker = true)
    class WithPostgres {

        private static final String APP_USER = "gestao_pedidos_init";

        @Container
        static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
                .withDatabaseName("postgres")
                .withUsername("postgres")
                .withPassword("postgres");

        @Test
        @DisplayName("Deve criar usuário e banco usando configuração da aplicação")
        void shouldCreateInfrastructureUsingApplicationProperties() throws SQLException {
            cleanup("gestao_pedidos_init_db", APP_USER);

            MockEnvironment environment = new MockEnvironment()
                    .withProperty("app.database.auto-create", "true")
                    .withProperty("app.database.admin-user", postgres.getUsername())
                    .withProperty("app.database.admin-password", postgres.getPassword())
                    .withProperty("spring.datasource.url",
                            postgres.getJdbcUrl().replace("/postgres", "/gestao_pedidos_init_db"))
                    .withProperty("spring.datasource.username", APP_USER)
                    .withProperty("spring.datasource.password", "gestao_pedidos");

            assertThatCode(() -> PostgresDatabaseInitializer.initialize(environment))
                    .doesNotThrowAnyException();
        }

        private void cleanup(String databaseName, String appUser) throws SQLException {
            try (Connection connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 Statement statement = connection.createStatement()) {
                if (PostgresDatabaseBootstrap.databaseExists(connection, databaseName)) {
                    statement.executeUpdate(
                            "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '"
                                    + databaseName + "' AND pid <> pg_backend_pid()");
                    statement.executeUpdate("DROP DATABASE " + databaseName);
                }
                if (PostgresDatabaseBootstrap.userExists(connection, appUser)) {
                    statement.executeUpdate("DROP ROLE " + appUser);
                }
            }
        }
    }
}
