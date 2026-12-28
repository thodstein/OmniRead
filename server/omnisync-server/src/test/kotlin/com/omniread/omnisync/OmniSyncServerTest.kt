package com.omniread.omnisync

import io.ktor.client.request.delete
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OmniSyncServerTest {
    private val proofA = "a".repeat(64)
    private val proofB = "b".repeat(64)

    @Test fun `health and full zero-knowledge auth and vault flow`() =
        testApplication {
            application { module() }
            val health = client.get("/api/v1/health")
            assertEquals(HttpStatusCode.OK, health.status)
            assertTrue(health.bodyAsText().contains("omnisync-server"))

            // register Alice (wrong proof lengths rejected)
            assertEquals(
                HttpStatusCode.BadRequest,
                client
                    .post("/api/v1/auth/register") {
                        contentType(ContentType.Application.Json)
                        setBody("{\"login\":\"alice\",\"salt\":\"s\",\"authProof\":\"short\"}")
                    }.status,
            )
            val reg =
                client.post("/api/v1/auth/register") {
                    contentType(ContentType.Application.Json)
                    setBody("{\"login\":\"Alice\",\"salt\":\"00112233445566778899aabbccddeeff\",\"authProof\":\"$proofA\"}")
                }
            assertEquals(HttpStatusCode.Created, reg.status)
            // duplicate login
            assertEquals(
                HttpStatusCode.Conflict,
                client
                    .post("/api/v1/auth/register") {
                        contentType(ContentType.Application.Json)
                        setBody("{\"login\":\"alice\",\"salt\":\"x\",\"authProof\":\"$proofA\"}")
                    }.status,
            )

            // login with wrong proof fails
            assertEquals(
                HttpStatusCode.Unauthorized,
                client
                    .post("/api/v1/auth/login") {
                        contentType(ContentType.Application.Json)
                        setBody("{\"login\":\"alice\",\"authProof\":\"$proofB\"}")
                    }.status,
            )
            val login =
                client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("{\"login\":\"alice\",\"authProof\":\"$proofA\",\"device\":\"phone\"}")
                }
            assertEquals(HttpStatusCode.OK, login.status)
            val body = login.bodyAsText()
            val access = Regex("\"accessToken\":\"([^\"]+)\"").find(body)!!.groupValues[1]
            val refresh = Regex("\"refreshToken\":\"([^\"]+)\"").find(body)!!.groupValues[1]
            assertFalse(body.contains(proofA)) // server never echoes secrets

            // vault requires auth
            assertEquals(HttpStatusCode.Unauthorized, client.put("/api/v1/vault/profile.enc") { setBody("{}") }.status)
            val envelope = "{\"v\":1,\"login\":\"alice\",\"deviceId\":\"phone\",\"hlc\":\"1:0:phone\",\"nonce24\":\"bm9uY2U\",\"ciphertext\":\"Y2lwaGVy\"}"
            val put =
                client.put("/api/v1/vault/profile.enc") {
                    header("Authorization", "Bearer $access")
                    contentType(ContentType.Application.Json)
                    setBody(envelope)
                }
            assertEquals(HttpStatusCode.OK, put.status)
            // mismatching envelope.login rejected
            assertEquals(
                HttpStatusCode.BadRequest,
                client
                    .put("/api/v1/vault/profile.enc") {
                        header("Authorization", "Bearer $access")
                        contentType(ContentType.Application.Json)
                        setBody(envelope.replace("alice", "bob"))
                    }.status,
            )
            // nested delta key
            val putDelta =
                client.put("/api/v1/vault/deltas/001.enc") {
                    header("Authorization", "Bearer $access")
                    contentType(ContentType.Application.Json)
                    setBody(envelope)
                }
            assertEquals(HttpStatusCode.OK, putDelta.status)
            val got = client.get("/api/v1/vault/profile.enc") { header("Authorization", "Bearer $access") }
            assertEquals(HttpStatusCode.OK, got.status)
            assertEquals(envelope, got.bodyAsText())
            val list = client.get("/api/v1/vault?prefix=deltas/") { header("Authorization", "Bearer $access") }.bodyAsText()
            assertTrue(list.contains("deltas/001.enc"))
            assertFalse(list.contains("profile.enc"))
            // second device (eink) sees sessions and refresh rotates tokens
            val login2 =
                client
                    .post("/api/v1/auth/login") {
                        contentType(ContentType.Application.Json)
                        setBody("{\"login\":\"alice\",\"authProof\":\"$proofA\",\"device\":\"eink\"}")
                    }.bodyAsText()
            val access2 = Regex("\"accessToken\":\"([^\"]+)\"").find(login2)!!.groupValues[1]
            val sessions = client.get("/api/v1/sessions") { header("Authorization", "Bearer $access2") }.bodyAsText()
            assertTrue(sessions.contains("phone"))
            assertTrue(sessions.contains("eink"))
            val sessionId = Regex("\"id\":\"([^\"]+)\",\"device\":\"eink\"").find(sessions)!!.groupValues[1]
            assertEquals(
                HttpStatusCode.OK,
                client.delete("/api/v1/sessions/$sessionId") { header("Authorization", "Bearer $access2") }.status,
            )
            val refreshed =
                client.post("/api/v1/auth/refresh") {
                    contentType(ContentType.Application.Json)
                    setBody("{\"login\":\"alice\",\"refreshToken\":\"$refresh\"}")
                }
            assertEquals(HttpStatusCode.OK, refreshed.status)
            assertTrue(refreshed.bodyAsText().contains("accessToken"))
            // old refresh token no longer valid after rotation
            assertEquals(
                HttpStatusCode.Unauthorized,
                client
                    .post("/api/v1/auth/refresh") {
                        contentType(ContentType.Application.Json)
                        setBody("{\"login\":\"alice\",\"refreshToken\":\"$refresh\"}")
                    }.status,
            )
        }

    @Test fun `kosync gateway and lan web reader endpoints`() =
        testApplication {
            application { module() }
            val key = "5f4dcc3b5aa765d61d8327deb882cf99"
            assertEquals(
                HttpStatusCode.Created,
                client
                    .post("/kosync/users/create") {
                        contentType(ContentType.Application.Json)
                        setBody("{\"username\":\"reader\",\"password\":\"$key\"}")
                    }.status,
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client
                    .get("/kosync/users/auth") {
                        header("x-auth-user", "reader")
                        header("x-auth-key", "bad")
                    }.status,
            )
            assertEquals(
                HttpStatusCode.OK,
                client
                    .get("/kosync/users/auth") {
                        header("x-auth-user", "reader")
                        header("x-auth-key", key)
                    }.status,
            )
            val put =
                client.put("/kosync/sync") {
                    header("x-auth-user", "reader")
                    header("x-auth-key", key)
                    contentType(ContentType.Application.Json)
                    setBody("{\"document\":\"doc-1\",\"progress\":\"cfi/4\",\"percentage\":0.42,\"device\":\"eink\",\"device_id\":\"d1\"}")
                }
            assertEquals(HttpStatusCode.OK, put.status)
            val got =
                client.get("/kosync/sync?document=doc-1") {
                    header("x-auth-user", "reader")
                    header("x-auth-key", key)
                }
            assertEquals(HttpStatusCode.OK, got.status)
            val text = got.bodyAsText()
            assertTrue(text.contains("\"percentage\":0.42"))
            assertTrue(text.contains("\"device_id\":\"d1\""))

            // LAN Web-Reader: login with the same OmniID proof, upload, list, download, progress
            client.post("/api/v1/auth/register") {
                contentType(ContentType.Application.Json)
                setBody("{\"login\":\"alice\",\"salt\":\"s\",\"authProof\":\"$proofA\"}")
            }
            val token =
                Regex("\"token\":\"([^\"]+)\"")
                    .find(
                        client
                            .post("/api/auth/login") {
                                contentType(ContentType.Application.Json)
                                setBody("{\"login\":\"alice\",\"authProof\":\"$proofA\"}")
                            }.bodyAsText(),
                    )!!
                    .groupValues[1]
            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/books").status)
            val upload =
                client.post("/api/upload") {
                    header("Authorization", "Bearer $token")
                    header("X-Book-Title", "sample.epub")
                    setBody("PK-fake-epub-bytes")
                }
            assertEquals(HttpStatusCode.Created, upload.status)
            val id = Regex("\"id\":\"([^\"]+)\"").find(upload.bodyAsText())!!.groupValues[1]
            assertTrue(client.get("/api/books") { header("Authorization", "Bearer $token") }.bodyAsText().contains("sample"))
            assertEquals("PK-fake-epub-bytes", client.get("/api/books/$id/file") { header("Authorization", "Bearer $token") }.bodyAsText())
            assertEquals(
                HttpStatusCode.OK,
                client
                    .put("/api/progress/$id") {
                        header("Authorization", "Bearer $token")
                        setBody("{\"percent\":0.5}")
                    }.status,
            )
            assertTrue(client.get("/api/notes?bookId=$id") { header("Authorization", "Bearer $token") }.bodyAsText().contains("notes"))
        }
}
