package com.amina.helloAlert.integrations.openai

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList

/** A local stand-in for the OpenAI REST API: replies with queued responses (HTTP 500 when none is queued). */
class StubOpenAi : AutoCloseable {
    data class Recorded(
        val method: String,
        val path: String,
        val authorization: String?,
        val body: String,
    )

    private data class Reply(
        val status: Int,
        val body: String,
        val delay: Duration,
    )

    val requests = CopyOnWriteArrayList<Recorded>()
    private val replies = ConcurrentLinkedQueue<Reply>()
    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                exchange.use {
                    requests +=
                        Recorded(
                            it.requestMethod,
                            it.requestURI.path,
                            it.requestHeaders.getFirst("Authorization"),
                            it.requestBody.readAllBytes().decodeToString(),
                        )
                    val reply = replies.poll() ?: Reply(500, """{"error":{"message":"no reply queued"}}""", Duration.ZERO)
                    if (!reply.delay.isZero) Thread.sleep(reply.delay.toMillis())
                    val bytes = reply.body.toByteArray()
                    it.responseHeaders.add("Content-Type", "application/json")
                    it.sendResponseHeaders(reply.status, bytes.size.toLong())
                    it.responseBody.write(bytes)
                }
            }
            start()
        }

    val baseUrl: String get() = "http://127.0.0.1:${server.address.port}/v1"

    fun reply(
        status: Int,
        body: String,
        delay: Duration = Duration.ZERO,
    ) {
        replies += Reply(status, body, delay)
    }

    override fun close() = server.stop(0)
}
