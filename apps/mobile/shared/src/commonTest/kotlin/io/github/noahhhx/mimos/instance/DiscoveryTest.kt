package io.github.noahhhx.mimos.instance

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

private const val WEB = "https://mimos.example.com"
private const val API = "https://api.mimos.example.com"

private val runtimeConfigJson =
    """
    {"apiUrl":"$API/","oidcAuthority":"https://id.mimos.example.com/realms/mimos",
     "oidcClientId":"mimos-web","appUrl":"$WEB","signup":"closed","addedLater":true}
    """

private fun instanceJson(version: String = "1.4.0", minAppVersion: String = "0.0.0") =
    """{"version":"$version","minAppVersion":"$minAppVersion","addedLater":1}"""

private val goodInstance =
    Instance(
        InstanceConfig(
            webUrl = WebAddress(WEB),
            apiUrl = API,
            oidcAuthority = "https://id.mimos.example.com/realms/mimos",
            oidcClientId = "mimos-web",
            signup = SignupPolicy.CLOSED,
        ),
        serverVersion = Version(1, 4, 0),
    )

private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
    respond(
        body,
        status,
        headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
    )

private fun MockRequestHandleScope.html() =
    respond(
        "<!doctype html><title>Hi</title>",
        HttpStatusCode.OK,
        headersOf(HttpHeaders.ContentType, "text/html"),
    )

private val problem404 = """{"title":"Not Found","status":404}"""

private suspend fun discoverInRelease(
    input: String,
    engine: MockEngine,
    appVersion: Version = APP_VERSION,
    minServerVersion: Version = MIN_SERVER_VERSION,
) = discover(input, engine, allowLocalhostHttp = false, appVersion, minServerVersion)

/** A site answering at its web address and at its API, by default as a Mimos instance. */
private fun site(
    runtimeConfig: MockRequestHandleScope.() -> HttpResponseData = { json(runtimeConfigJson) },
    instance: MockRequestHandleScope.() -> HttpResponseData = { json(instanceJson()) },
) = MockEngine { request ->
    when (request.url.toString()) {
        "$WEB/runtime-config.json" -> runtimeConfig()
        "$API/api/v1/public/instance" -> instance()
        else -> json(problem404, HttpStatusCode.NotFound)
    }
}

class DiscoveryTest {
    @Test
    fun `a Mimos instance connects, reading only the fields the app knows`() = runTest {
        assertEquals(
            Discovery.Connected(goodInstance),
            discoverInRelease("mimos.example.com", site()),
        )
    }

    @Test
    fun `the local stack connects over plain http in a debug build`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.toString()) {
                "http://localhost:3000/runtime-config.json" ->
                    json(
                        """{"apiUrl":"http://localhost:8080","oidcAuthority":"http://localhost:8081/realms/mimos",
                           "oidcClientId":"mimos-web","appUrl":"http://localhost:3000","signup":"open"}"""
                    )
                "http://localhost:8080/api/v1/public/instance" ->
                    json(instanceJson("0.1.0-SNAPSHOT"))
                else -> respondError(HttpStatusCode.NotFound)
            }
        }
        val outcome = discover("http://localhost:3000", engine, allowLocalhostHttp = true)
        val instance = (outcome as Discovery.Connected).instance
        assertEquals("http://localhost:3000", instance.config.webUrl.origin)
        assertEquals(SignupPolicy.OPEN, instance.config.signup)
        assertEquals(Version(0, 1, 0), instance.serverVersion)
    }

    @Test
    fun `a release build refuses the local stack before any request is made`() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val engine = MockEngine { request ->
            requests += request
            json(runtimeConfigJson)
        }
        assertEquals(InsecureAddress, discoverInRelease("http://localhost:3000", engine))
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `a site without a runtime config is not Mimos`() = runTest {
        assertEquals(
            Discovery.NotMimos,
            discoverInRelease(WEB, site(runtimeConfig = { respondError(HttpStatusCode.NotFound) })),
        )
    }

    @Test
    fun `JSON that is not a runtime config is not Mimos`() = runTest {
        val notMimos =
            listOf(
                """{"name":"blog"}""",
                """{"apiUrl":5,"oidcAuthority":"a","oidcClientId":"b","appUrl":"c","signup":"open"}""",
                "[]",
            )
        for (body in notMimos) {
            assertEquals(
                Discovery.NotMimos,
                discoverInRelease(WEB, site(runtimeConfig = { json(body) })),
                body,
            )
        }
    }

    @Test
    fun `a runtime config needs only what the app uses`() = runTest {
        val minimal =
            """{"apiUrl":"$API","oidcAuthority":"https://id.mimos.example.com/realms/mimos","oidcClientId":"mimos-web"}"""
        val outcome = discoverInRelease(WEB, site(runtimeConfig = { json(minimal) }))
        assertEquals(
            Discovery.Connected(
                goodInstance.copy(config = goodInstance.config.copy(signup = SignupPolicy.OPEN))
            ),
            outcome,
        )
    }

    @Test
    fun `an instance's error-report address is read, and absent when the operator set none`() =
        runTest {
            val dsn = "https://publickey@errors.example.com/7"
            val withDsn =
                """{"apiUrl":"$API","oidcAuthority":"https://id.mimos.example.com/realms/mimos",
                |"oidcClientId":"mimos-web","sentryDsn":" $dsn "}"""
                    .trimMargin()
            val connected =
                discoverInRelease(WEB, site(runtimeConfig = { json(withDsn) }))
                    as Discovery.Connected
            assertEquals(dsn, connected.instance.config.sentryDsn)
            assertNull(
                (discoverInRelease(WEB, site()) as Discovery.Connected).instance.config.sentryDsn
            )
            for (blank in listOf("", "  ", "null")) {
                val body = withDsn.replace(" $dsn ", blank)
                val outcome = discoverInRelease(WEB, site(runtimeConfig = { json(body) }))
                assertNull((outcome as Discovery.Connected).instance.config.sentryDsn, blank)
            }
        }

    @Test
    fun `an error-report address the app may not use reads as none`() = runTest {
        val insecure =
            listOf(
                "http://key@errors.example.com/1",
                "https://errors.example.com/1",
                "key@errors.example.com/1",
                "not an address",
            )
        for (dsn in insecure) {
            val body =
                """{"apiUrl":"$API","oidcAuthority":"https://id.mimos.example.com/realms/mimos",
                |"oidcClientId":"mimos-web","sentryDsn":"$dsn"}"""
                    .trimMargin()
            val outcome = discoverInRelease(WEB, site(runtimeConfig = { json(body) }))
            assertNull((outcome as Discovery.Connected).instance.config.sentryDsn, dsn)
        }
    }

    @Test
    fun `the local stack may report to a local tracker over plain http in a debug build`() =
        runTest {
            val engine = MockEngine { request ->
                when (request.url.toString()) {
                    "http://localhost:3000/runtime-config.json" ->
                        json(
                            """{"apiUrl":"http://localhost:8080","oidcAuthority":"http://localhost:8081/realms/mimos",
                               "oidcClientId":"mimos-web","sentryDsn":"http://key@localhost:9000/1"}"""
                        )
                    "http://localhost:8080/api/v1/public/instance" -> json(instanceJson())
                    else -> respondError(HttpStatusCode.NotFound)
                }
            }
            val outcome = discover("http://localhost:3000", engine, allowLocalhostHttp = true)
            assertEquals(
                "http://key@localhost:9000/1",
                (outcome as Discovery.Connected).instance.config.sentryDsn,
            )
        }

    @Test
    fun `an HTML page is not Mimos`() = runTest {
        assertEquals(Discovery.NotMimos, discoverInRelease(WEB, site(runtimeConfig = { html() })))
        assertEquals(Discovery.NotMimos, discoverInRelease(WEB, site(instance = { html() })))
    }

    @Test
    fun `a site that cannot be reached or fails is unreachable`() = runTest {
        val refused = MockEngine { throw IOException("Connection refused") }
        assertEquals(Discovery.Unreachable, discoverInRelease(WEB, refused))
        assertEquals(
            Discovery.Unreachable,
            discoverInRelease(
                WEB,
                site(runtimeConfig = { respondError(HttpStatusCode.BadGateway) }),
            ),
        )
        assertEquals(
            Discovery.Unreachable,
            discoverInRelease(
                WEB,
                site(instance = { respondError(HttpStatusCode.ServiceUnavailable) }),
            ),
        )
    }

    @Test
    fun `a server without getInstance is too old`() = runTest {
        assertEquals(
            Discovery.ServerTooOld(null),
            discoverInRelease(WEB, site(instance = { json(problem404, HttpStatusCode.NotFound) })),
        )
    }

    @Test
    fun `a server older than the app supports is too old`() = runTest {
        assertEquals(
            Discovery.ServerTooOld(Version(0, 9, 2)),
            discoverInRelease(
                WEB,
                site(instance = { json(instanceJson("0.9.2")) }),
                minServerVersion = Version(1, 0, 0),
            ),
        )
    }

    @Test
    fun `an app older than the server supports is too old`() = runTest {
        assertEquals(
            Discovery.AppTooOld(Version(2, 0, 0)),
            discoverInRelease(
                WEB,
                site(instance = { json(instanceJson(minAppVersion = "2.0.0")) }),
                appVersion = Version(1, 9, 9),
            ),
        )
    }

    @Test
    fun `an http address is refused before any request is made`() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val engine = MockEngine { request ->
            requests += request
            json(runtimeConfigJson)
        }
        assertEquals(InsecureAddress, discoverInRelease("http://mimos.example.com", engine))
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `an instance whose API is plain http is a misconfigured server`() = runTest {
        val insecureApi = runtimeConfigJson.replace("\"$API/\"", "\"http://api.mimos.example.com\"")
        assertEquals(
            Discovery.InsecureServer,
            discoverInRelease(WEB, site(runtimeConfig = { json(insecureApi) })),
        )
    }

    @Test
    fun `an instance whose API is plain localhost http is a misconfigured server in a release build`() =
        runTest {
            val localApi = runtimeConfigJson.replace("\"$API/\"", "\"http://localhost:8080\"")
            val engine = site(runtimeConfig = { json(localApi) })
            assertEquals(Discovery.InsecureServer, discoverInRelease(WEB, engine))
        }

    @Test
    fun `something that is not a web address is refused`() = runTest {
        assertEquals(InvalidAddress, discoverInRelease("not a web address", site()))
    }
}
