package com.osler.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure-JVM tests: no Android classes are touched, only the checksum helper. */
class StudyBackupTest {

    @Test
    fun sha256_matchesKnownVectors() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            StudyBackup.sha256(""),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            StudyBackup.sha256("abc"),
        )
    }

    @Test
    fun sha256_isDeterministicAndLengthPrefixesHex() {
        val first = StudyBackup.sha256("osler-backup")
        assertEquals(64, first.length)
        assertEquals(first, StudyBackup.sha256("osler-backup"))
        assert(first.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun legacyAndCurrentFormatsAreAccepted_butFutureAndInvalidAreNot() {
        // v1 files have no "backupFormat" field and default to 1; v2 is the current writer.
        assert(StudyBackup.isSupportedFormat(1))
        assert(StudyBackup.isSupportedFormat(StudyBackup.FORMAT_VERSION))
        assert(!StudyBackup.isSupportedFormat(StudyBackup.FORMAT_VERSION + 1))
        assert(!StudyBackup.isSupportedFormat(0))
        assert(!StudyBackup.isSupportedFormat(-1))
    }
}
