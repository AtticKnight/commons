package verification.openapi

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.WebApplicationType
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

data class AttoProbeBalance(
    val balance: String,
)

@RestController
class BalanceProbeController {
    @GetMapping("/balance")
    fun balance(): AttoProbeBalance = AttoProbeBalance("1250")
}

@Configuration(proxyBeanMethods = false)
@EnableAutoConfiguration
@Import(BalanceProbeController::class)
class SchemaProbeConfiguration

class AttoGeneratedDocumentTest {
    @Test
    fun `all Atto block mappings in the published v3 API docs resolve`() {
        SpringApplicationBuilder(SchemaProbeConfiguration::class.java)
            .web(WebApplicationType.REACTIVE)
            .properties(
                "server.port=0",
                "server.address=127.0.0.1",
                "spring.r2dbc.url=r2dbc:h2:mem:///schema_probe",
                "spring.main.banner-mode=off",
            ).run()
            .use { app ->
                val port = app.environment.getRequiredProperty("local.server.port")
                val url = URI.create("http://127.0.0.1:$port/v3/api-docs")
                val response =
                    HttpClient.newHttpClient().send(
                        HttpRequest.newBuilder(url).GET().build(),
                        HttpResponse.BodyHandlers.ofString(),
                    )
                assertThat(response.statusCode()).isEqualTo(200)
                val doc = Json.parseToJsonElement(response.body()).jsonObject
                assertThat(doc.getValue("paths").jsonObject.keys).contains("/balance")
                val schemas =
                    doc
                        .getValue("components")
                        .jsonObject
                        .getValue("schemas")
                        .jsonObject
                assertThat(schemas.keys).contains("AttoProbeBalance", "AttoBlock")
                val mappings =
                    schemas
                        .getValue("AttoBlock")
                        .jsonObject
                        .getValue("discriminator")
                        .jsonObject["mapping"] as? JsonObject
                val dangling =
                    mappings
                        .orEmpty()
                        .values
                        .map { it.jsonPrimitive.content }
                        .filter { it.substringAfterLast('/') !in schemas }
                println("Generated /v3/api-docs: ${schemas.size} components; unresolved Atto discriminator targets: $dangling")
                assertThat(dangling).describedAs("Unresolved Atto block discriminator targets").isEmpty()
            }
    }
}
