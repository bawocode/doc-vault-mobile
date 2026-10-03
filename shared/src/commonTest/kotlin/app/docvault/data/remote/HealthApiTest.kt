package app.docvault.data.remote

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class HealthApiTest {
    private fun api(engine: MockEngine) = HealthApi(createHttpClient("http://api.test/", engine))
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test fun readyWhen200() = runTest {
        val engine = MockEngine { req ->
            assertEquals("/health/ready", req.url.encodedPath)
            respond("""{"status":"ready","checks":{"database":"ok","redis":"ok","storage":"ok"}}""", HttpStatusCode.OK, json)
        }
        assertEquals(ServerStatus.Ready, api(engine).ready())
    }

    @Test fun degradedNamesFailingDependencies() = runTest {
        val engine = MockEngine {
            respond(
                """{"status":"unavailable","checks":{"database":"ok","redis":"fail","storage":"fail"},"extra":1}""",
                HttpStatusCode.ServiceUnavailable,
                json,
            )
        }
        assertEquals(ServerStatus.Degraded(listOf("redis", "storage")), api(engine).ready())
    }

    @Test fun unreachableOnNetworkErrorOrUnexpectedStatus() = runTest {
        assertEquals(ServerStatus.Unreachable, api(MockEngine { error("connection refused") }).ready())
        assertEquals(ServerStatus.Unreachable, api(MockEngine { respondError(HttpStatusCode.BadGateway) }).ready())
    }
}
