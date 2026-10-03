package app.docvault.testing

import app.docvault.data.auth.AuthApi
import app.docvault.data.auth.AuthRepository
import app.docvault.data.auth.MeDto
import app.docvault.data.auth.SessionStore
import app.docvault.data.db.LocalData
import app.docvault.data.remote.SessionHooks
import app.docvault.data.remote.createHttpClient
import app.docvault.platform.InMemorySecureStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf

class FakeLocalData : LocalData {
    var account: MeDto? = null
    var wipes = 0
    override suspend fun saveAccount(me: MeDto) { account = me }
    override suspend fun wipe() { account = null; wipes++ }
}

/** A scripted API: route handlers keyed by "METHOD /path"; every request is recorded. */
class FakeApi {
    val requests = mutableListOf<HttpRequestData>()
    val routes = mutableMapOf<String, suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData>()

    val engine = MockEngine { req ->
        requests += req
        val key = "${req.method.value} ${req.url.encodedPath}"
        routes[key]?.invoke(this, req) ?: respond("""{"error":{"code":"NOT_FOUND","message":"no route $key"}}""", HttpStatusCode.NotFound, JSON)
    }

    fun count(key: String) = requests.count { "${it.method.value} ${it.url.encodedPath}" == key }
    fun bodyOf(req: HttpRequestData) = (req.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()

    companion object {
        val JSON = headersOf(HttpHeaders.ContentType, "application/json")
        fun session(access: String, refresh: String, isNew: Boolean = false) =
            """{"accessToken":"$access","accessTokenExpiresAt":"2026-10-03T12:00:00.000Z","refreshToken":"$refresh","user":{"id":"u-1","email":"bawo@example.com"},"isNewUser":$isNew}"""
        const val ME = """{"id":"u-1","email":"bawo@example.com","displayName":null,"plan":"free","storageUsedBytes":0,"storageQuotaBytes":null,"documentCount":0,"researchNoteCount":0,"signInMethods":["email"],"settings":{}}"""
        fun error(code: String, extra: String = "") = """{"error":{"code":"$code","message":"server text"$extra}}"""
    }
}

/** Wires the real repository + HTTP client (with the auth plugin) to a FakeApi. */
class AuthHarness {
    val api = FakeApi()
    val secure = InMemorySecureStore()
    val sessions = SessionStore(secure)
    val local = FakeLocalData()
    lateinit var repository: AuthRepository
    val client = createHttpClient(
        "http://api.test/",
        api.engine,
        object : SessionHooks {
            override fun currentTokens() = sessions.load()?.let { BearerTokens(it.accessToken, it.refreshToken) }
            override fun tokensRefreshed(access: String, refresh: String) = sessions.updateTokens(access, refresh)
            override suspend fun sessionEnded() = repository.sessionEnded()
        },
    )
    val authApi = AuthApi(client)

    init {
        repository = AuthRepository(api = { authApi }, sessions = sessions, local = local, appVersion = "test")
    }
}
