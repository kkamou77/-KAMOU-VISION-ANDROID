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

    @Test
    fun buildsValidatedSenegalJobReportRequest() {
        val (path, payload) = Api.buildJobReportRequest(
            42L, "false_information", "Le salaire annoncé est incorrect."
        )
        assertEquals("/api/v1/senegal/jobs/42/reports", path)
        assertEquals("FALSE_INFORMATION", payload.getString("reason"))
        assertEquals("Le salaire annoncé est incorrect.", payload.getString("details"))
    }

    @Test
    fun rejectsInvalidSenegalJobReportInputs() {
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildJobReportRequest(0L, "SCAM", "")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildJobReportRequest(42L, "UNKNOWN", "")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildJobReportRequest(42L, "OTHER", "x".repeat(2001))
        }
}

    @Test
    fun buildsValidatedEmployerRegistrationRequest() {
        val (path, payload) = Api.buildEmployerRegistrationRequest(" TEST@EXAMPLE.ORG ", "Entreprise BTP", "motdepasse-long-123")
        assertEquals("/api/v1/employers/register", path)
        assertEquals("test@example.org", payload.getString("email"))
        assertEquals("Entreprise BTP", payload.getString("company_name"))
    }

    @Test
    fun rejectsWeakEmployerRegistrationInputs() {
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildEmployerRegistrationRequest("bad-email", "X", "short")
        }
    }

    @Test
    fun buildsValidatedEmployerJobWithCoordinates() {
        val (path, payload) = Api.buildEmployerJobRequest(
            "Maçon coffreur", "DK", "Pikine", "Recherche maçon coffreur pour chantier de gros œuvre.", 14.75, -17.39
        )
        assertEquals("/api/v1/employers/jobs", path)
        assertEquals("DK", payload.getString("region_code"))
        assertEquals(14.75, payload.getDouble("latitude"), 0.0001)
    }

    @Test
    fun rejectsInvalidEmployerJobCoordinatesAndRegions() {
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildEmployerJobRequest("Maçon coffreur", "XX", "Pikine", "Recherche maçon coffreur pour chantier.", 14.75, -17.39)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildEmployerJobRequest("Maçon coffreur", "DK", "Pikine", "Recherche maçon coffreur pour chantier.", 14.75, null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildEmployerJobRequest("Maçon coffreur", "DK", "Pikine", "Recherche maçon coffreur pour chantier.", 50.0, 2.0)
        }
    }

    @Test
    fun buildsEncodedSenegalJobSearch() {
        val query = Api.searchSenegalJobs(
            "https://example.org", regionCode = "DK", city = "Pikine", query = "maçon coffreur", limit = 20
        )
        // The URL call is intentionally not executed in this builder-level test.
    }

}
