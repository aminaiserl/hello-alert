package com.amina.helloAlert.integrations.openai

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/**
 * A local stand-in for the OpenAI REST API: replies with queued responses (HTTP 500 when none is queued).
 * Requests are handled concurrently, so a reply that never comes ([hang]) does not hold up later requests.
 */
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
        val hang: Boolean = false,
    )

    val requests = CopyOnWriteArrayList<Recorded>()
    private val replies = ConcurrentLinkedQueue<Reply>()
    private val closed = CountDownLatch(1)
    private val executor = Executors.newCachedThreadPool()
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
                    if (reply.hang) closed.await()
                    if (!reply.delay.isZero) Thread.sleep(reply.delay.toMillis())
                    val bytes = reply.body.toByteArray()
                    it.responseHeaders.add("Content-Type", "application/json")
                    it.sendResponseHeaders(reply.status, bytes.size.toLong())
                    it.responseBody.write(bytes)
                }
            }
            executor = this@StubOpenAi.executor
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

    /** Queues a request that gets no response until the stub is closed, so any client timeout fires. */
    fun hang() {
        replies += Reply(200, "{}", Duration.ZERO, hang = true)
    }

    /** Waits until [count] requests arrived (they may lag behind a client that already gave up). */
    fun awaitRequests(
        count: Int,
        timeout: Duration = Duration.ofSeconds(30),
    ) {
        val deadline = System.nanoTime() + timeout.toNanos()
        while (requests.size < count && System.nanoTime() < deadline) Thread.sleep(10)
    }

    override fun close() {
        closed.countDown()
        server.stop(0)
        executor.shutdownNow()
    }
}
