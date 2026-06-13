package com.vpsconsulting.creditos.config

import org.slf4j.LoggerFactory
import java.sql.Connection
import java.sql.DriverManager

object PostgresDatabaseProvisioner {

    private val log = LoggerFactory.getLogger(PostgresDatabaseProvisioner::class.java)
    private val identifierPattern = Regex("^[a-zA-Z_][a-zA-Z0-9_]*$")

    /**
     * @return true se a aplicacao consegue autenticar no database configurado apos o provisionamento
     */
    fun ensurePostgresReady(
        jdbcUrl: String,
        appUsername: String,
        appPassword: String,
        adminUsername: String,
        adminPassword: String
    ): Boolean {
        if (!jdbcUrl.startsWith("jdbc:postgresql://")) {
            return true
        }

        val (hostPort, database) = parsePostgresUrl(jdbcUrl) ?: return true
        if (database == "postgres" || !identifierPattern.matches(database) || !identifierPattern.matches(appUsername)) {
            return true
        }

        if (verifyAppConnection(hostPort, database, appUsername, appPassword)) {
            log.info("database_provisioning app connection ok user={} database={}", appUsername, database)
            return true
        }

        val adminUrl = "jdbc:postgresql://$hostPort/postgres"
        val connection = openAdminConnection(
            adminUrl = adminUrl,
            adminUsername = adminUsername,
            adminPassword = adminPassword,
            appUsername = appUsername,
            appPassword = appPassword
        )

        if (connection == null) {
            log.error(
                "database_provisioning failed admin connection at {}. " +
                    "Defina SPRING_DATASOURCE_ADMIN_USERNAME e SPRING_DATASOURCE_ADMIN_PASSWORD " +
                    "(usuario superusuario, ex.: postgres).",
                hostPort
            )
            return false
        }

        connection.use { conn ->
            conn.autoCommit = true
            ensureRole(conn, appUsername, appPassword)
            createDatabaseIfNotExists(conn, database, appUsername)
            grantDatabasePrivileges(conn, database, appUsername)
        }

        grantSchemaPrivileges(hostPort, database, appUsername, appPassword, adminUsername, adminPassword)

        val ready = verifyAppConnection(hostPort, database, appUsername, appPassword)
        if (ready) {
            log.info("database_provisioning completed user={} database={}", appUsername, database)
        } else {
            log.error(
                "database_provisioning failed app authentication user={} database={}",
                appUsername,
                database
            )
        }
        return ready
    }

    private fun openAdminConnection(
        adminUrl: String,
        adminUsername: String,
        adminPassword: String,
        appUsername: String,
        appPassword: String
    ): Connection? {
        val credentialPairs = listOf(
            adminUsername to adminPassword,
            appUsername to appPassword
        )

        for ((username, password) in credentialPairs) {
            if (username.isBlank()) {
                continue
            }
            try {
                log.debug("database_provisioning trying admin connection user={}", username)
                return DriverManager.getConnection(adminUrl, username, password)
            } catch (ex: Exception) {
                log.debug("database_provisioning admin connection failed user={} reason={}", username, ex.message)
            }
        }
        return null
    }

    private fun ensureRole(connection: Connection, role: String, password: String) {
        connection.createStatement().use { statement ->
            val exists = statement.executeQuery(
                "SELECT 1 FROM pg_roles WHERE rolname = '$role'"
            ).next()

            val escapedPassword = escapeSqlLiteral(password)
            if (!exists) {
                log.info("database_provisioning creating role={}", role)
                statement.executeUpdate(
                    "CREATE ROLE $role WITH LOGIN PASSWORD '$escapedPassword'"
                )
                log.info("database_provisioning created role={}", role)
            } else {
                log.info("database_provisioning syncing password for role={}", role)
                statement.executeUpdate(
                    "ALTER ROLE $role WITH LOGIN PASSWORD '$escapedPassword'"
                )
            }
        }
    }

    private fun createDatabaseIfNotExists(connection: Connection, database: String, owner: String) {
        connection.createStatement().use { statement ->
            val exists = statement.executeQuery(
                "SELECT 1 FROM pg_database WHERE datname = '$database'"
            ).next()

            if (!exists) {
                log.info("database_provisioning creating database={} owner={}", database, owner)
                statement.executeUpdate("CREATE DATABASE $database OWNER $owner")
                log.info("database_provisioning created database={}", database)
            }
        }
    }

    private fun grantDatabasePrivileges(connection: Connection, database: String, role: String) {
        connection.createStatement().use { statement ->
            statement.executeUpdate("GRANT ALL PRIVILEGES ON DATABASE $database TO $role")
        }
    }

    private fun grantSchemaPrivileges(
        hostPort: String,
        database: String,
        appUsername: String,
        appPassword: String,
        adminUsername: String,
        adminPassword: String
    ) {
        val targetUrl = "jdbc:postgresql://$hostPort/$database"
        val connection = openAdminConnection(
            adminUrl = targetUrl,
            adminUsername = adminUsername,
            adminPassword = adminPassword,
            appUsername = appUsername,
            appPassword = appPassword
        ) ?: return

        connection.use { conn ->
            conn.autoCommit = true
            conn.createStatement().use { statement ->
                statement.executeUpdate("GRANT ALL ON SCHEMA public TO $appUsername")
                statement.executeUpdate("GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO $appUsername")
                statement.executeUpdate("GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO $appUsername")
            }
        }
    }

    private fun verifyAppConnection(
        hostPort: String,
        database: String,
        username: String,
        password: String
    ): Boolean {
        val appUrl = "jdbc:postgresql://$hostPort/$database"
        return try {
            DriverManager.getConnection(appUrl, username, password).use { }
            true
        } catch (ex: Exception) {
            log.debug("database_provisioning app connection failed user={} reason={}", username, ex.message)
            false
        }
    }

    private fun escapeSqlLiteral(value: String): String = value.replace("'", "''")

    private fun parsePostgresUrl(url: String): Pair<String, String>? {
        val withoutPrefix = url.removePrefix("jdbc:postgresql://")
        val slashIndex = withoutPrefix.indexOf('/')
        if (slashIndex < 0) {
            return null
        }

        val hostPort = withoutPrefix.substring(0, slashIndex)
        val database = withoutPrefix.substring(slashIndex + 1).split('?').first()
        if (hostPort.isBlank() || database.isBlank()) {
            return null
        }

        return hostPort to database
    }
}
