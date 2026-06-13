package com.vpsconsulting.creditos.config

import com.zaxxer.hikari.HikariDataSource
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import org.springframework.context.annotation.Profile

@Configuration
@Profile("!test & !security-it")
class PostgresDataSourceConfig {

    @Value("\${spring.datasource.admin.username:postgres}")
    private lateinit var adminUsername: String

    @Value("\${spring.datasource.admin.password:}")
    private lateinit var adminPassword: String

    @Bean
    @Primary
    @ConfigurationProperties("spring.datasource.hikari")
    fun dataSource(properties: DataSourceProperties): HikariDataSource {
        val jdbcUrl = properties.url
        val appUsername = properties.username
        val appPassword = properties.password

        if (jdbcUrl != null &&
            jdbcUrl.startsWith("jdbc:postgresql://") &&
            !appUsername.isNullOrBlank() &&
            appPassword != null
        ) {
            val ready = PostgresDatabaseProvisioner.ensurePostgresReady(
                jdbcUrl = jdbcUrl,
                appUsername = appUsername,
                appPassword = appPassword,
                adminUsername = adminUsername,
                adminPassword = adminPassword
            )

            if (!ready) {
                throw IllegalStateException(
                    """
                    Nao foi possivel autenticar no PostgreSQL com usuario '$appUsername'.
                    Na primeira execucao, defina as credenciais do superusuario para criar usuario e banco:

                      SPRING_DATASOURCE_ADMIN_USERNAME=postgres
                      SPRING_DATASOURCE_ADMIN_PASSWORD=<senha-do-postgres>

                    A aplicacao usa por padrao:
                      SPRING_DATASOURCE_USERNAME=creditos
                      SPRING_DATASOURCE_PASSWORD=creditos
                      SPRING_DATASOURCE_URL=$jdbcUrl

                    PowerShell (defina a senha do postgres local):
                      Set SPRING_DATASOURCE_ADMIN_USERNAME=postgres
                      Set SPRING_DATASOURCE_ADMIN_PASSWORD=sua-senha
                      .\gradlew.bat bootRun
                    """.trimIndent()
                )
            }
        }

        return properties.initializeDataSourceBuilder()
            .type(HikariDataSource::class.java)
            .build()
    }
}
