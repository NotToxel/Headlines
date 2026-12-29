package uk.headlines.app

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupTest {
    @Test fun acceptsExactLimit() {
        val value = "x".repeat(BACKUP_LIMIT)
        assertEquals(value, boundedBackup(value.byteInputStream()))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverflow() {
        boundedBackup(ByteArray(BACKUP_LIMIT + 1).inputStream())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyDocument() {
        boundedBackup(ByteArray(0).inputStream())
    }
}
