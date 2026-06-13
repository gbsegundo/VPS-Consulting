package com.vps.gestaopedidos.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
class PostgresDatabaseBootstrapTest {

    private static final String APP_USER = "gestao_pedidos_app";
    private static final String APP_PASSWORD = "gestao_pedidos";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("postgres")
            .withUsername("postgres")
            .withPassword("postgres");

    @Test
    @DisplayName("Deve criar usuário, banco e permissões na primeira execução")
    void shouldCreateUserDatabaseAndGrants() throws SQLException {
        String databaseName = "gestao_pedidos_bootstrap";

        cleanup(databaseName, APP_USER);

        assertThatCode(() -> PostgresDatabaseBootstrap.ensureInfrastructure(
                postgres.getHost(),
                postgres.getMappedPort(5432),
                postgres.getUsername(),
                postgres.getPassword(),
                "postgres",
                APP_USER,
                APP_PASSWORD,
                databaseName)).doesNotThrowAnyException();

        try (Connection adminConnection = adminConnection()) {
            assertThat(PostgresDatabaseBootstrap.databaseExists(adminConnection, databaseName)).isTrue();
            assertThat(PostgresDatabaseBootstrap.userExists(adminConnection, APP_USER)).isTrue();
        }

        String appJdbcUrl = "jdbc:postgresql://%s:%d/%s"
                .formatted(postgres.getHost(), postgres.getMappedPort(5432), databaseName);
        try (Connection appConnection = DriverManager.getConnection(appJdbcUrl, APP_USER, APP_PASSWORD);
             Statement statement = appConnection.createStatement()) {
            statement.execute("SELECT 1");
        }
    }

    @Test
    @DisplayName("Deve ignorar quando usuário e banco já existem")
    void shouldSkipWhenInfrastructureAlreadyExists() {
        assertThatCode(() -> PostgresDatabaseBootstrap.ensureInfrastructure(
                postgres.getHost(),
                postgres.getMappedPort(5432),
                postgres.getUsername(),
                postgres.getPassword(),
                "postgres",
                postgres.getUsername(),
                postgres.getPassword(),
                "postgres")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Deve rejeitar identificador nulo")
    void shouldRejectNullIdentifier() {
        assertThatThrownBy(() -> PostgresDatabaseBootstrap.ensureInfrastructure(
                postgres.getHost(),
                postgres.getMappedPort(5432),
                postgres.getUsername(),
                postgres.getPassword(),
                "postgres",
                APP_USER,
                APP_PASSWORD,
                null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid PostgreSQL identifier");
    }

    @Test
    @DisplayName("Deve rejeitar identificador inválido")
    void shouldRejectInvalidIdentifier() {
        assertThatThrownBy(() -> PostgresDatabaseBootstrap.ensureInfrastructure(
                postgres.getHost(),
                postgres.getMappedPort(5432),
                postgres.getUsername(),
                postgres.getPassword(),
                "postgres",
                APP_USER,
                APP_PASSWORD,
                "gestao;drop"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid PostgreSQL identifier");
    }

    @Test
    @DisplayName("Deve falhar com credenciais administrativas inválidas")
    void shouldFailWithInvalidAdminCredentials() {
        assertThatThrownBy(() -> PostgresDatabaseBootstrap.ensureInfrastructure(
                postgres.getHost(),
                postgres.getMappedPort(5432),
                "invalid",
                "invalid",
                "postgres",
                APP_USER,
                APP_PASSWORD,
                "gestao_pedidos"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Failed to prepare PostgreSQL infrastructure");
    }

    private Connection adminConnection() throws SQLException {
        return DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    private void cleanup(String databaseName, String appUser) throws SQLException {
        try (Connection connection = adminConnection();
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
