package com.vps.gestaopedidos.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

final class PostgresDatabaseBootstrap {

    private static final Logger log = LoggerFactory.getLogger(PostgresDatabaseBootstrap.class);

    private PostgresDatabaseBootstrap() {
    }

    static void ensureInfrastructure(String host, int port,
                                     String adminUser, String adminPassword, String adminDatabase,
                                     String appUser, String appPassword,
                                     String databaseName) {
        validateIdentifier(adminDatabase);
        validateIdentifier(databaseName);
        validateIdentifier(appUser);

        String adminUrl = jdbcUrl(host, port, adminDatabase);

        try (Connection adminConnection = DriverManager.getConnection(adminUrl, adminUser, adminPassword)) {
            ensureUser(adminConnection, appUser, appPassword);
            ensureDatabase(adminConnection, databaseName, appUser);
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    ("Failed to prepare PostgreSQL infrastructure (database '%s', user '%s'). "
                            + "Check admin credentials (app.database.admin-user / admin-password).")
                            .formatted(databaseName, appUser),
                    exception);
        }

        grantSchemaPrivileges(host, port, adminUser, adminPassword, databaseName, appUser);
    }

    private static void ensureUser(Connection connection, String appUser, String appPassword) throws SQLException {
        if (userExists(connection, appUser)) {
            log.debug("PostgreSQL user '{}' already exists", appUser);
            return;
        }

        log.info("Creating PostgreSQL user '{}' (first run)", appUser);
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "CREATE ROLE " + appUser + " WITH LOGIN PASSWORD '" + escapeLiteral(appPassword) + "'");
        }
        log.info("PostgreSQL user '{}' created successfully", appUser);
    }

    private static void ensureDatabase(Connection connection, String databaseName, String appUser)
            throws SQLException {
        if (databaseExists(connection, databaseName)) {
            log.debug("Database '{}' already exists", databaseName);
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("GRANT ALL PRIVILEGES ON DATABASE " + databaseName + " TO " + appUser);
                statement.executeUpdate("ALTER DATABASE " + databaseName + " OWNER TO " + appUser);
            }
            return;
        }

        log.info("Creating PostgreSQL database '{}' (first run)", databaseName);
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE DATABASE " + databaseName + " OWNER " + appUser);
        }
        log.info("Database '{}' created successfully", databaseName);
    }

    private static void grantSchemaPrivileges(String host, int port,
                                              String adminUser, String adminPassword,
                                              String databaseName, String appUser) {
        String databaseUrl = jdbcUrl(host, port, databaseName);

        try (Connection connection = DriverManager.getConnection(databaseUrl, adminUser, adminPassword);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("GRANT ALL ON SCHEMA public TO " + appUser);
            statement.executeUpdate("GRANT CREATE ON SCHEMA public TO " + appUser);
            statement.executeUpdate("GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO " + appUser);
            statement.executeUpdate("GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO " + appUser);
            statement.executeUpdate(
                    "ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO " + appUser);
            statement.executeUpdate(
                    "ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO " + appUser);
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Failed to grant schema privileges to user '%s' on database '%s'."
                            .formatted(appUser, databaseName),
                    exception);
        }
    }

    static boolean databaseExists(Connection connection, String databaseName) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT 1 FROM pg_database WHERE datname = '" + escapeLiteral(databaseName) + "'")) {
            return resultSet.next();
        }
    }

    static boolean userExists(Connection connection, String username) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT 1 FROM pg_roles WHERE rolname = '" + escapeLiteral(username) + "'")) {
            return resultSet.next();
        }
    }

    private static String jdbcUrl(String host, int port, String databaseName) {
        return "jdbc:postgresql://%s:%d/%s".formatted(host, port, databaseName);
    }

    private static String escapeLiteral(String value) {
        return value.replace("'", "''");
    }

    private static void validateIdentifier(String identifier) {
        if (identifier == null || !identifier.matches("[a-zA-Z0-9_]+")) {
            throw new IllegalArgumentException("Invalid PostgreSQL identifier: " + identifier);
        }
    }
}
