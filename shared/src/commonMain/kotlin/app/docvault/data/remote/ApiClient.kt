package app.docvault.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** Lenient on unknown keys so additive API changes (api-contract.md §1) never break old app builds. */
val ApiJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/**
 * One HttpClient for the app. `engine = null` picks the platform engine from the classpath
 * (OkHttp on Android, Darwin on iOS); tests pass a MockEngine.
 */
fun createHttpClient(baseUrl: String, engine: HttpClientEngine? = null): HttpClient {
    val config: io.ktor.client.HttpClientConfig<*>.() -> Unit = {
        expectSuccess = false
        install(ContentNegotiation) { json(ApiJson) }
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 30_000
        }
        defaultRequest { url(baseUrl) }
    }
    return if (engine != null) HttpClient(engine, config) else HttpClient(config)
}
