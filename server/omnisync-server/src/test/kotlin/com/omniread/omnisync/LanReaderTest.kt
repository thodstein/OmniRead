package com.omniread.omnisync

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanReaderTest {
    @Test fun `lan web reader static assets are served`() =
        testApplication {
            application { module() }
            val index = client.get("/")
            assertEquals(HttpStatusCode.OK, index.status)
            assertTrue(index.bodyAsText().contains("OMNIREAD"))
            assertTrue(client.get("/reader").bodyAsText().contains("/reader.js"))
            val js = client.get("/reader.js")
            assertEquals(HttpStatusCode.OK, js.status)
            assertTrue(js.bodyAsText().contains("/api/auth/login"))
            assertTrue(js.bodyAsText().contains("/api/progress/"))
            val css = client.get("/reader.css")
            assertEquals(HttpStatusCode.OK, css.status)
            assertTrue(css.bodyAsText().contains("--paper"))
            assertTrue(css.bodyAsText().contains("data-theme"))
        }

    @Test fun `web reader progress endpoint requires auth and roundtrips`() =
        testApplication {
            application { module() }
            val proof = "c".repeat(64)
            assertEquals(
                HttpStatusCode.Created,
                client
                    .post("/api/v1/auth/register") {
                        contentType(ContentType.Application.Json)
                        setBody("{\"login\":\"webuser\",\"salt\":\"1234567890abcdef\",\"authProof\":\"$proof\"}")
                    }.status,
            )
            val login =
                client.post("/api/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("{\"login\":\"webuser\",\"authProof\":\"$proof\"}")
                }
            assertEquals(HttpStatusCode.OK, login.status)
            val token = Regex("\"token\":\"([^\"]+)\"").find(login.bodyAsText())!!.groupValues[1]
            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/progress/b1").status)
            assertEquals(
                HttpStatusCode.OK,
                client
                    .put("/api/progress/b1") {
                        header("Authorization", "Bearer $token")
                        contentType(ContentType.Application.Json)
                        setBody("{\"percent\":0.42,\"page\":3}")
                    }.status,
            )
            val saved = client.get("/api/progress/b1") { header("Authorization", "Bearer $token") }
            assertEquals(HttpStatusCode.OK, saved.status)
            assertTrue(saved.bodyAsText().contains("\"page\":3"))
            assertEquals("{}", client.get("/api/progress/unknown") { header("Authorization", "Bearer $token") }.bodyAsText())
        }
}
