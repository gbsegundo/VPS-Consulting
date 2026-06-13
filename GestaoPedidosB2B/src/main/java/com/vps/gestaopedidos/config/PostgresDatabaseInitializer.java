package com.vps.gestaopedidos.config;

import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Profiles;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PostgresDatabaseInitializer {

    private static final Pattern JDBC_URL_PATTERN =
            Pattern.compile("jdbc:postgresql://([^:/]+)(?::(\\d+))?/([^?]+)");

    private PostgresDatabaseInitializer() {
    }

    public static void initialize(ConfigurableEnvironment environment) {
        if (!environment.getProperty("app.database.auto-create", Boolean.class, true)) {
            return;
        }
        if (environment.acceptsProfiles(Profiles.of("test"))) {
            return;
        }

        ConnectionTarget target = resolveConnectionTarget(environment);
        String adminDatabase = environment.getProperty("app.database.admin-database", "postgres");
        String adminUser = environment.getProperty("app.database.admin-user", "postgres");
        String adminPassword = environment.getProperty("app.database.admin-password", "123456");
        String appUser = environment.getProperty("app.database.app-user", resolveAppUsername(environment));
        String appPassword = environment.getProperty("app.database.app-password", resolveAppPassword(environment));

        PostgresDatabaseBootstrap.ensureInfrastructure(
                target.host(),
                target.port(),
                adminUser,
                adminPassword,
                adminDatabase,
                appUser,
                appPassword,
                target.database());
    }

    private static ConnectionTarget resolveConnectionTarget(ConfigurableEnvironment environment) {
        String jdbcUrl = environment.getProperty("spring.datasource.url");
        if (jdbcUrl != null) {
            Matcher matcher = JDBC_URL_PATTERN.matcher(jdbcUrl);
            if (matcher.find()) {
                int port = matcher.group(2) != null ? Integer.parseInt(matcher.group(2)) : 5432;
                return new ConnectionTarget(matcher.group(1), port, matcher.group(3));
            }
        }

        return new ConnectionTarget(
                environment.getProperty("DB_HOST", "localhost"),
                environment.getProperty("DB_PORT", Integer.class, 5432),
                environment.getProperty("DB_NAME", "gestao_pedidos"));
    }

    private static String resolveAppUsername(ConfigurableEnvironment environment) {
        String username = environment.getProperty("spring.datasource.username");
        if (username != null && !username.isBlank()) {
            return username;
        }
        return environment.getProperty("DB_USER", "gestao_pedidos");
    }

    private static String resolveAppPassword(ConfigurableEnvironment environment) {
        String password = environment.getProperty("spring.datasource.password");
        if (password != null) {
            return password;
        }
        return environment.getProperty("DB_PASSWORD", "gestao_pedidos");
    }

    private record ConnectionTarget(String host, int port, String database) {
    }
}
