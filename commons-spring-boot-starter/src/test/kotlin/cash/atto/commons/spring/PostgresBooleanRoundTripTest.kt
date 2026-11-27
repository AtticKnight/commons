package cash.atto.commons.spring

import cash.atto.commons.spring.conversion.AttoR2dbcCustomConversionsAutoConfiguration
import io.r2dbc.spi.ConnectionFactories
import io.r2dbc.spi.ConnectionFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.data.annotation.Id
import org.springframework.data.r2dbc.convert.MappingR2dbcConverter
import org.springframework.data.r2dbc.convert.R2dbcCustomConversions
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate
import org.springframework.data.r2dbc.dialect.DialectResolver
import org.springframework.data.r2dbc.mapping.R2dbcMappingContext
import org.springframework.data.relational.core.mapping.Table
import org.springframework.r2dbc.core.DatabaseClient
import java.time.Duration
import java.util.function.Supplier

class PostgresBooleanRoundTripTest {
    @Table("atto_dialect_probe")
    data class Flag(@Id val id: Long?, val active: Boolean)

    @Test
    fun `persist true and false as native PostgreSQL booleans`() {
        val factory = ConnectionFactories.get(System.getenv("ATTO_TEST_DATABASE"))
        ApplicationContextRunner()
            .withBean(ConnectionFactory::class.java, Supplier { factory })
            .withUserConfiguration(AttoR2dbcCustomConversionsAutoConfiguration::class.java)
            .run { context ->
                val deadline = Duration.ofSeconds(12)
                val client = DatabaseClient.create(factory)
                client.sql("CREATE TABLE IF NOT EXISTS atto_dialect_probe (id BIGSERIAL PRIMARY KEY, active BOOLEAN NOT NULL)")
                    .then().block(deadline)
                val conversions = context.getBean(R2dbcCustomConversions::class.java)
                val mapping = R2dbcMappingContext().apply {
                    setSimpleTypeHolder(conversions.simpleTypeHolder)
                    afterPropertiesSet()
                }
                val template = R2dbcEntityTemplate(client, DialectResolver.getDialect(factory), MappingR2dbcConverter(mapping, conversions))
                for (value in listOf(true, false)) {
                    val saved = requireNotNull(template.insert(Flag(null, value)).block(deadline))
                    val read = client.sql("SELECT active FROM atto_dialect_probe WHERE id = :id")
                        .bind("id", requireNotNull(saved.id))
                        .map { row, _ -> requireNotNull(row.get("active", Boolean::class.javaObjectType)) }
                        .one().block(deadline)
                    assertThat(read).isEqualTo(value)
                }
            }
    }
}
