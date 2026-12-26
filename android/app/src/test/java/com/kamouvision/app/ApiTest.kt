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
    fun buildsValidatedEmployerLoginRequest() {
        val (path, payload) = Api.buildEmployerLoginRequest(" EMPLOYER@EXAMPLE.ORG ", "secret")
        assertEquals("/api/v1/employers/login", path)
        assertEquals("employer@example.org", payload.getString("email"))
        assertEquals("secret", payload.getString("password"))
    }

    @Test
    fun rejectsInvalidEmployerLoginInputs() {
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildEmployerLoginRequest("invalid", "secret")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildEmployerLoginRequest("employer@example.org", "")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildEmployerLoginRequest("employer@example.org", "x".repeat(129))
        }
    }

    @Test
    fun buildsEncodedSenegalJobSearchPath() {
        val path = Api.buildSenegalJobsPath(
            regionCode = "DK", city = "Pikine Nord", query = "maçon coffreur",
            latitude = 14.75, longitude = -17.39, radiusKm = 15, limit = 20
        )
        assertTrue(path.startsWith("/api/v1/senegal/jobs?"))
        assertTrue(path.contains("region_code=DK"))
        assertTrue(path.contains("city=Pikine+Nord"))
        assertTrue(path.contains("q=ma%C3%A7on+coffreur"))
        assertTrue(path.contains("radius_km=15"))
        assertTrue(path.endsWith("limit=20"))
    }

    @Test
    fun rejectsInvalidSenegalJobSearchParameters() {
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildSenegalJobsPath(latitude = 14.75)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildSenegalJobsPath(regionCode = "XX")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildSenegalJobsPath(city = "P")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Api.buildSenegalJobsPath(latitude = 14.75, longitude = -17.39, radiusKm = 101)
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



}
