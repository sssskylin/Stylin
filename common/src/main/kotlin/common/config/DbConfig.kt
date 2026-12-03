package common.config

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Liquibase
import liquibase.database.DatabaseFactory
import liquibase.database.jvm.JdbcConnection
import liquibase.resource.ClassLoaderResourceAccessor
import javax.sql.DataSource

data class DbConfig(
    val url: String,
    val username: String,
    val password: String,
    val poolSize: Int,
) {
    fun dataSource(poolName: String): HikariDataSource =
        HikariDataSource(
            HikariConfig().apply {
                jdbcUrl = url
                username = this@DbConfig.username
                password = this@DbConfig.password
                driverClassName = "org.postgresql.Driver"
                maximumPoolSize = poolSize
                minimumIdle = 2
                connectionTimeout = 5_000
                this.poolName = poolName
            },
        )

    companion object {
        fun fromEnv() = DbConfig(
            url = Env.required("DB_URL"),
            username = Env.required("DB_USERNAME"),
            password = Env.required("DB_PASSWORD"),
            poolSize = Env.int("DB_POOL_SIZE", 10),
        )
    }
}

/** Runs the service's own Liquibase changelog (db-changelog-master.yaml on the classpath). */
fun DataSource.migrate(changelog: String = "db-changelog-master.yaml") {
    connection.use { connection ->
        val database = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(JdbcConnection(connection))
        Liquibase(changelog, ClassLoaderResourceAccessor(), database).use {
            it.update(Contexts(), LabelExpression())
        }
    }
}
