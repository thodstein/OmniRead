package com.omniread.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncContractTest {
    @Test fun `hlc is monotonic and absorbs remote clocks`() {
        var wall = 1000L
        val a = HlcClock("A", wallClock = { wall })
        val b = HlcClock("B", wallClock = { wall })
        val a1 = a.now()
        val a2 = a.now()
        assertTrue(a2 > a1)
        assertEquals(1000L, a2.ts)
        assertEquals(1, a2.counter)
        wall = 2000L
        val b1 = b.now()
        val received = a.receive(b1)
        assertTrue(received > b1)
        assertEquals(2000L, received.ts)
        assertEquals(1, received.counter)
        wall = 500L
        val a3 = a.now()
        assertTrue(a3 > received)
        assertEquals(2000L, a3.ts)
        assertEquals(a3, Hlc.parse(a3.toString()))
        assertNull(Hlc.parse("nope"))
        assertTrue(Hlc(10, 0, "B") > Hlc(10, 0, "A"))
    }

    @Test fun `lww register keeps newer hlc and is commutative`() {
        val l = LwwRegister("old", Hlc(1, 0, "A"))
        val r = LwwRegister("new", Hlc(2, 0, "B"))
        assertEquals("new", l.merge(r).value)
        assertEquals("new", r.merge(l).value)
        assertEquals(l.merge(r), r.merge(l))
        assertEquals(l, l.merge(l))
    }

    @Test fun `or-set is add-wins and merge is commutative idempotent associative`() {
        val a = OrSet<String>().add("note1", Hlc(1, 0, "A")).add("note2", Hlc(2, 0, "A"))
        // B syncs A's notes, then removes note2 (observed-remove) and adds note3
        val b =
            OrSet<String>()
                .add(
                    "note1",
                    Hlc(1, 0, "A"),
                ).add("note2", Hlc(2, 0, "A"))
                .add("note1", Hlc(1, 5, "B"))
                .add("note3", Hlc(3, 0, "B"))
                .remove("note2")
        val ab = a.merge(b)
        val ba = b.merge(a)
        assertEquals(setOf("note1", "note3"), ab.elements())
        assertEquals(ab, ba)
        assertEquals(ab, ab.merge(ab))
        assertEquals(ab, a.merge(b).merge(a))
        // b no longer has note1 tag (1,0,A)? it does: b contains both tags, removal of specific tag (1,5,B) leaves (1,0,A)
        val seen = b.merge(OrSet<String>().remove("note1", Hlc(1, 5, "B")))
        assertTrue(seen.contains("note1"))
        // removing all observed tags cancels the element
        assertFalse(b.remove("note1").contains("note1"))
        // concurrent add with a different tag survives another device's observed remove
        val c = OrSet<String>().add("x", Hlc(1, 0, "A")).add("x", Hlc(3, 0, "C"))
        val d = OrSet<String>().add("x", Hlc(1, 0, "A")).remove("x")
        assertTrue(c.merge(d).contains("x"))
    }

    @Test fun `progress merger auto-advances, keeps history and asks on offline conflict`() {
        val local = ReadingPosition("book1", 0.12f, "cfi(local)", 10, "anchorA", updatedAt = 1_000_000, deviceId = "phone")
        val remote = ReadingPosition("book1", 0.30f, "cfi(remote)", 42, "anchorB", updatedAt = 4_600_000, deviceId = "eink")
        // Timestamps far apart (not concurrent) -> auto advance to the forward position, old kept in history
        val res = ProgressMerger.merge(local, remote, emptyList())
        assertTrue(res.autoAdvanced)
        assertEquals(remote, res.chosen)
        assertNull(res.conflict)
        assertEquals(local, res.history.last())
        // Same time window, different places -> conflict banner, local stays active
        val remoteActive = remote.copy(updatedAt = local.updatedAt + 60_000)
        val conflict = ProgressMerger.merge(local, remoteActive)
        assertNotNull(conflict.conflict)
        assertEquals(local, conflict.chosen)
        assertTrue(conflict.conflict!!.message.contains("30%"))
        // Tiny delta (<0.5%) -> no auto advance
        val tiny = remote.copy(percent = 0.121f, cfi = local.cfi, updatedAt = local.updatedAt + 5)
        assertFalse(ProgressMerger.merge(local, tiny).autoAdvanced)
        // Time machine: jump back restores the old position and pushes current onto stack
        val (target, hist) = ProgressMerger.jumpBack(remote, res.history, 0)
        assertEquals(local, target)
        assertEquals(remote, hist.last())
        // Empty history index is a no-op
        assertEquals(remote, ProgressMerger.jumpBack(remote, res.history, 9).first)
    }

    @Test fun `kosync protocol helpers produce expected hashes and json`() {
        assertEquals("5f4dcc3b5aa765d61d8327deb882cf99", KosyncProtocol.md5Hex("password"))
        val json = KosyncProtocol.toJson(KosyncProtocol.ProgressBody("doc\"1", "cfi/2", 0.42, "eink", "dev-1"))
        assertTrue(json.contains("\"document\":\"doc\\\"1\""))
        assertTrue(json.contains("\"percentage\":0.42"))
        assertTrue(json.contains("\"device_id\":\"dev-1\""))
        assertEquals("/sync", KosyncProtocol.PATH_SYNC)
    }

    @Test fun `webdav client performs propfind get put mkcol delete with basic auth`() {
        val calls = ArrayList<Triple<String, String, String?>>()
        val t =
            object : HttpTransport {
                override fun request(
                    method: String,
                    url: String,
                    headers: Map<String, String>,
                    body: ByteArray?,
                ): HttpResult {
                    calls += Triple(method, url, headers["Authorization"])
                    return when (method) {
                        "PROPFIND" ->
                            HttpResult(
                                207,
                                "<d:multistatus><d:response><d:href>/dav/a.enc</d:href></d:response></d:multistatus>".toByteArray(),
                            )
                        "GET" -> if (url.endsWith("missing")) HttpResult(404) else HttpResult(200, "hi".toByteArray())
                        "PUT", "MKCOL", "DELETE" -> HttpResult(201)
                        else -> HttpResult(405)
                    }
                }
            }
        val dav = WebDavClient("https://dav.example/root/", "alice", "s3cret", t)
        assertEquals(listOf("/dav/a.enc"), dav.propfind("vault"))
        assertEquals("hi", String(dav.get("a.enc")!!))
        assertNull(dav.get("missing"))
        assertTrue(dav.put("a.enc", byteArrayOf(1)))
        assertTrue(dav.mkcol("dir"))
        assertTrue(dav.delete("a.enc"))
        assertEquals("PROPFIND", calls[0].first)
        assertEquals("https://dav.example/root/vault", calls[0].second)
        assertEquals(
            "Basic " +
                java.util.Base64
                    .getEncoder()
                    .encodeToString("alice:s3cret".toByteArray()),
            calls[0].third,
        )
    }

    @Test fun `sync outbox retries with exponential backoff and survives restore`() {
        val ob = SyncOutbox()
        val a = ob.enqueue(OutboxOp.PROGRESS, "{}", 0)
        val b = ob.enqueue(OutboxOp.NOTE_UPSERT, "{}", 0)
        assertEquals(2, ob.due(0).size)
        val failed = ob.markFailure(a.id, 0)!!
        assertEquals(1, failed.attempts)
        assertEquals(1000L, failed.nextAttemptAt)
        assertEquals(listOf(b.id), ob.due(10).map { it.id })
        val failed2 = ob.markFailure(a.id, 1000)!!
        assertEquals(3000L, failed2.nextAttemptAt)
        val failed3 = ob.markFailure(a.id, 3000)!!
        assertEquals(7000L, failed3.nextAttemptAt)
        ob.markSuccess(b.id)
        assertEquals(1, ob.size())
        val snap = ob.snapshot()
        val restored = SyncOutbox()
        restored.restore(snap)
        val c = restored.enqueue(OutboxOp.BOOK_UPLOAD, "{}", 5000)
        assertEquals(2, restored.size())
        assertTrue(c.id > a.id)
    }

    @Test fun `session store issues validates expires and revokes tokens`() {
        var now = 0L
        val store = SessionStore(ttlMs = 1000, clock = { now })
        val t1 = store.issue("alice")
        val t2 = store.issue("alice")
        val t3 = store.issue("bob")
        assertEquals("alice", store.validate(t1))
        assertEquals(3, store.activeCount())
        now = 500
        store.revoke(t2)
        assertNull(store.validate(t2))
        assertEquals("bob", store.validate(t3))
        now = 1001
        assertNull(store.validate(t1)) // expired
        assertNull(store.validate(t3)) // expired too
        val t4 = store.issue("bob")
        assertEquals("bob", store.validate(t4))
        store.revokeAll("bob")
        assertNull(store.validate(t4))
        assertEquals(0, store.activeCount())
        assertEquals("/api/books/x/file", LanApi.bookFile("x"))
        assertEquals("/api/progress/x", LanApi.progress("x"))
    }
}
