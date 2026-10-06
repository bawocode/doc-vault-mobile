package app.docvault.data.remote

import app.docvault.data.auth.RefreshRequest
import app.docvault.data.auth.SessionDto
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** Lenient on unknown keys so additive API changes (api-contract.md §1) never break old app builds. */
val ApiJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/** What the HTTP client needs from the session layer (kept as an interface to avoid a DI cycle). */
interface SessionHooks {
    fun currentTokens(): BearerTokens?
    fun tokensRefreshed(access: String, refresh: String)
    /** The server rejected the refresh token (expired, revoked, reused): sign the user out. */
    suspend fun sessionEnded()
}

/**
 * One HttpClient for the app. `engine = null` picks the platform engine (OkHttp / Darwin); tests
 * pass a MockEngine. With [session], requests carry the access token and a 401 triggers exactly one
 * refresh (Ktor's bearer provider serialises concurrent refreshes) before the request is retried.
 */
fun createHttpClient(baseUrl: String, engine: HttpClientEngine? = null, session: SessionHooks? = null): HttpClient {
    val config: HttpClientConfig<*>.() -> Unit = {
        expectSuccess = false
        install(ContentNegotiation) { json(ApiJson) }
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 30_000
        }
        install(SSE)
        defaultRequest { url(baseUrl) }
        if (session != null) {
            install(Auth) {
                bearer {
                    loadTokens { session.currentTokens() }
                    // Send the token up front on authenticated routes; never on the public auth endpoints.
                    sendWithoutRequest { req ->
                        val path = req.url.pathSegments.joinToString("/")
                        !path.contains("v1/auth/") || path.endsWith("v1/auth/logout")
                    }
                    refreshTokens {
                        val old = oldTokens?.refreshToken ?: return@refreshTokens null
                        val response = client.post("v1/auth/refresh") {
                            markAsRefreshTokenRequest()
                            contentType(ContentType.Application.Json)
                            setBody(RefreshRequest(old))
                        }
                        when {
                            response.status.isSuccess() -> {
                                val s = response.body<SessionDto>()
                                session.tokensRefreshed(s.accessToken, s.refreshToken)
                                BearerTokens(s.accessToken, s.refreshToken)
                            }
                            response.status == HttpStatusCode.Unauthorized -> {
                                session.sessionEnded()
                                null
                            }
                            else -> null // transient: keep the session, this request fails
                        }
                    }
                }
            }
        }
    }
    return if (engine != null) HttpClient(engine, config) else HttpClient(config)
}

/**
 * For presigned S3 URLs: absolute URLs, no auth plugin. No cap on a whole request: a 5 MiB part on a
 * slow mobile link takes minutes (≈110 s at 384 kbit/s), and a 120 s cap made such uploads restart the
 * same part forever (found on a throttled emulator). A stalled connection is still caught by the 60 s
 * inactivity timeout.
 */
fun createTransferClient(engine: HttpClientEngine? = null): HttpClient {
    val config: HttpClientConfig<*>.() -> Unit = {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
            socketTimeoutMillis = 60_000
        }
    }
    return if (engine != null) HttpClient(engine, config) else HttpClient(config)
}
