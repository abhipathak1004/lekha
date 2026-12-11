package app.lekha.core.backup

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupTest {
    @Test
    fun onlyOurOwnFilesMayBeRestored() {
        assertTrue(isSafeBackupEntry("lekha.db"))
        assertTrue(isSafeBackupEntry("transcripts/2026-12-08_210819.txt"))
        assertTrue(isSafeBackupEntry("transcripts/2026-12-08_210819.json"))
        listOf(
            "../lekha.db", "transcripts/../lekha.db", "transcripts/a/b.txt", "transcripts/", "transcripts/x.wav",
            "/etc/passwd", "recordings/a.wav", "transcripts\\x.txt", "shared_prefs/settings.xml"
        ).forEach { assertFalse(isSafeBackupEntry(it), it) }
    }
}
