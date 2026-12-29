package com.omniread.omnisync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ServerPersistenceTest {
    @Test fun `store persists users vaults sessions kosync books notes and progress`() {
        val file = File.createTempFile("omniread-store-", ".json")
        file.delete()
        try {
            val store = OmniSyncStore(dataFile = file)
            assertTrue(store.register("alice", "salt-1234567890ab", "a".repeat(64)))
            val pair = store.login("alice", "a".repeat(64), "phone")!!
            store.putVault("alice", "meta", "{\"v\":1}")
            store.kosyncUsers["u"] = "hash"
            store.kosyncProgress["u:d"] = KosyncProgress("d", "p", 0.5, "dev", "did", 7L)
            store.books["b"] = LanBook("b", "T", "A", "fb2", "text".toByteArray())
            store.progress["b"] = "{\"percent\":0.3}"
            store.notes["b"] = mutableListOf("{\"t\":\"n\"}")
            store.persist()
            assertTrue(file.isFile && file.length() > 10)

            val loaded = OmniSyncStore(dataFile = file)
            assertEquals("a".repeat(64), loaded.users["alice"]?.authProof)
            assertEquals("{\"v\":1}", loaded.getVault("alice", "meta"))
            assertTrue(loaded.login("alice", "a".repeat(64)) != null)
            assertEquals(
                pair.second,
                loaded.sessions.values
                    .first { it.login == "alice" }
                    .refreshToken,
            )
            assertEquals("text", String(loaded.books["b"]!!.bytes))
            assertEquals("{\"percent\":0.3}", loaded.progress["b"])
            assertEquals(listOf("{\"t\":\"n\"}"), loaded.notes["b"])
            assertEquals(0.5, loaded.kosyncProgress["u:d"]!!.percentage, 0.0001)
            assertEquals("hash", loaded.kosyncUsers["u"])

            file.writeText("{broken")
            assertTrue(OmniSyncStore(dataFile = file).users.isEmpty())
        } finally {
            file.delete()
        }
    }
}
