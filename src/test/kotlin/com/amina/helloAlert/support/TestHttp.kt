package com.amina.helloAlert.support

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Base64

/** Minimal HTTP client for integration tests against the random-port server. */
class TestHttp(
    private val port: Int,
) {
    private val client = HttpClient.newHttpClient()

    fun get(
        path: String,
        auth: Credentials? = null,
    ): HttpResponse<String> = send("GET", path, null, auth)

    fun post(
        path: String,
        json: String?,
        auth: Credentials? = null,
    ): HttpResponse<String> = send("POST", path, json, auth)

    fun put(
        path: String,
        json: String?,
        auth: Credentials? = null,
    ): HttpResponse<String> = send("PUT", path, json, auth)

    fun patch(
        path: String,
        json: String?,
        auth: Credentials? = null,
    ): HttpResponse<String> = send("PATCH", path, json, auth)

    fun delete(
        path: String,
        auth: Credentials? = null,
    ): HttpResponse<String> = send("DELETE", path, null, auth)

    fun send(
        method: String,
        path: String,
        json: String?,
        auth: Credentials?,
    ): HttpResponse<String> {
        val builder = HttpRequest.newBuilder(URI("http://localhost:$port$path"))
        auth?.let { builder.header("Authorization", it.header()) }
        val body =
            if (json == null) {
                HttpRequest.BodyPublishers.noBody()
            } else {
                builder.header("Content-Type", "application/json")
                HttpRequest.BodyPublishers.ofString(json)
            }
        return client.send(builder.method(method, body).build(), HttpResponse.BodyHandlers.ofString())
    }
}

data class Credentials(
    val username: String,
    val password: String,
) {
    fun header(): String = "Basic " + Base64.getEncoder().encodeToString("$username:$password".toByteArray())

    companion object {
        val ADMIN = Credentials("admin", "admin")
    }
}
