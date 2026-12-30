package com.chronova.app.data

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList

/**
 * With a custom server configured, no request (and so no API key or password) may go to
 * another host, whatever the order in which the repository is built and the URL is set.
 *
 * Nothing here reaches the internet: [BlockingProxySelector] records the host of every
 * request the app's HTTP client makes and lets only the local test server be reached.
 */
class CustomServerRequestTest {

    private class Request(val path: String, val authorization: String?)

    private val received = CopyOnWriteArrayList<Request>()
    private lateinit var server: HttpServer
    private lateinit var serverUrl: String

    @Before
    fun setUp() {
        ProxySelector.setDefault(BlockingProxySelector)
        BlockingProxySelector.hosts.clear()

        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            received += Request(
                exchange.requestURI.path,
                exchange.requestHeaders.getFirst("Authorization")
            )
            val body = """{"data":{"has_premium_features":true},"message":"ok"}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        serverUrl = "http://127.0.0.1:${server.address.port}/"
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun cold_start_sends_the_key_only_to_the_saved_server() = runBlocking {
        val context = FakeContext()
        context.preferences("chronova_prefs")["server_url"] = serverUrl
        val repository = ChronovaRepository(context)
        repository.saveApiKey("dummy-key")

        val isPro = withTimeout(TIMEOUT_MS) { repository.checkProSubscription() }

        assertEquals(setOf(URI(serverUrl).authority), BlockingProxySelector.hosts.toSet())
        assertEquals(listOf("Bearer dummy-key"), received.map { it.authorization })
        assertTrue("PRO state must survive a cold start", isPro.getOrThrow())
    }

    @Test
    fun login_goes_to_the_server_entered_after_the_repository_was_built() = runBlocking {
        val repository = ChronovaRepository(FakeContext())

        repository.saveServerUrl(serverUrl)
        withTimeout(TIMEOUT_MS) { repository.login("user@example.com", "dummy-password") }

        assertEquals(setOf(URI(serverUrl).authority), BlockingProxySelector.hosts.toSet())
        assertEquals(listOf("/api/auth/login"), received.map { it.path })
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }

    private object BlockingProxySelector : ProxySelector() {
        val hosts = CopyOnWriteArrayList<String>()

        // Port 1 on this machine: nothing listens there, so the connection is refused
        private val NOWHERE = java.net.Proxy(
            java.net.Proxy.Type.HTTP,
            InetSocketAddress(InetAddress.getLoopbackAddress(), 1)
        )

        override fun select(uri: URI): List<java.net.Proxy> {
            // The JDK also asks for the raw socket it opens; only the app's requests count
            if (uri.scheme.startsWith("http")) hosts += uri.authority
            return listOf(if (uri.host == "127.0.0.1") java.net.Proxy.NO_PROXY else NOWHERE)
        }

        override fun connectFailed(uri: URI?, address: SocketAddress?, error: IOException?) = Unit
    }

    /** Just enough Context for the repository: preferences kept in memory. */
    private class FakeContext : ContextWrapper(null) {
        private val files = mutableMapOf<String, MutableMap<String, String?>>()

        fun preferences(name: String) = files.getOrPut(name) { mutableMapOf() }

        override fun getApplicationContext(): Context = this

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val values = preferences(name)
            return fake { method, args ->
                when (method) {
                    "getString" -> values[args[0]] ?: args[1]
                    "edit" -> editor(values)
                    else -> throw UnsupportedOperationException(method)
                }
            }
        }

        private fun editor(values: MutableMap<String, String?>): SharedPreferences.Editor {
            lateinit var editor: SharedPreferences.Editor
            editor = fake { method, args ->
                when (method) {
                    "putString" -> editor.also { values[args[0] as String] = args[1] as String? }
                    "remove" -> editor.also { values.remove(args[0]) }
                    "apply" -> null
                    else -> throw UnsupportedOperationException(method)
                }
            }
            return editor
        }

        private inline fun <reified T> fake(crossinline call: (String, Array<Any?>) -> Any?): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
                call(method.name, args ?: emptyArray())
            } as T
    }
}
