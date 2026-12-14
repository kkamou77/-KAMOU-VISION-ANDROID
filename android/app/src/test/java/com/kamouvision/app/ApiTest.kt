package com.kamouvision.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class ApiTest {
    @Test
    fun normalizesHttpsOrigin() {
        assertEquals("https://example.org", Api.normalizeBase("  https://example.org/  "))
    }

    @Test
    fun acceptsOnlySafeHttpsUrls() {
        assertTrue(Api.isSafeHttpsUrl("https://example.org/jobs/123"))
        assertFalse(Api.isSafeHttpsUrl("http://example.org/jobs/123"))
        assertFalse(Api.isSafeHttpsUrl("javascript:alert(1)"))
        assertFalse(Api.isSafeHttpsUrl("https://user:pass@example.org/jobs"))
        assertFalse(Api.isSafeHttpsUrl("https://example.org:8443/jobs"))
        assertFalse(Api.isSafeHttpsUrl("https:///missing-host"))
    }

    @Test
    fun rejectsNonHttpsApiOrigins() {
        assertThrows(IllegalArgumentException::class.java) {
            Api.normalizeBase("http://example.org")
        }
    }

    @Test
    fun rejectsApiOriginsWithCredentialsOrQuery() {
        assertThrows(IllegalArgumentException::class.java) {
            Api.normalizeBase("https://user:pass@example.org")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Api.normalizeBase("https://example.org?token=secret")
        }
    }

    @Test
    fun rejectsNonStandardApiPorts() {
        assertThrows(IllegalArgumentException::class.java) {
            Api.normalizeBase("https://example.org:8443")
        }
    }
}
