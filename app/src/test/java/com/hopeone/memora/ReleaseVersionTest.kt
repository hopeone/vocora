package com.hopeone.memora

import com.hopeone.memora.backup.isNewerVersion
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {
    @Test
    fun comparesNumericVersionParts() {
        assertTrue(isNewerVersion("v1.10", "1.9"))
        assertTrue(isNewerVersion("v1.6.1", "1.6"))
        assertFalse(isNewerVersion("v1.6.0", "1.6"))
        assertFalse(isNewerVersion("v1.5", "1.6"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnrecognizedReleaseTags() {
        isNewerVersion("v1.7-beta", "1.6")
    }
}
