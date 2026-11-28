package com.ren42377.bimalaunch.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlSanitizerTest {

    @Test
    fun normalizesMissingSchemeToHttps() {
        assertEquals("https://cbt-sekolah.sch.id", UrlSanitizer.normalizeBaseUrl("cbt-sekolah.sch.id"))
        assertEquals("http://192.168.1.10", UrlSanitizer.normalizeBaseUrl("http://192.168.1.10"))
        assertEquals("https://cbt.my.id/", UrlSanitizer.normalizeBaseUrl("  https://cbt.my.id/  "))
    }

    @Test
    fun validatesWebUrlsProperly() {
        assertTrue(UrlSanitizer.isValidWebUrl("cbt-sekolah.sch.id"))
        assertTrue(UrlSanitizer.isValidWebUrl("https://ujian.sekolah.sch.id/login"))
        assertTrue(UrlSanitizer.isValidWebUrl("localhost:8080/cbt"))
        assertFalse(UrlSanitizer.isValidWebUrl(""))
        assertFalse(UrlSanitizer.isValidWebUrl("not a url"))
        assertFalse(UrlSanitizer.isValidWebUrl("ftp://example.com"))
        assertFalse(UrlSanitizer.isValidWebUrl("javascript:alert(1)"))
    }

    @Test
    fun buildsLaunchUrlWithOptionalExamKeyBeforeFragment() {
        assertEquals(
            "https://cbt-sekolah.sch.id",
            UrlSanitizer.buildExamLaunchUrl("cbt-sekolah.sch.id", "")
        )
        assertEquals(
            "https://cbt-sekolah.sch.id?examkey=12345",
            UrlSanitizer.buildExamLaunchUrl("cbt-sekolah.sch.id", "12345")
        )
        assertEquals(
            "https://cbt-sekolah.sch.id/?examkey=12345#/login",
            UrlSanitizer.buildExamLaunchUrl("https://cbt-sekolah.sch.id/#/login", "12345")
        )
        assertEquals(
            "https://cbt.my.id/?w=sekolah.sch.id&examkey=abc+def#/konfirmasi",
            UrlSanitizer.buildExamLaunchUrl(
                "https://cbt.my.id/?w=sekolah.sch.id#/konfirmasi",
                "abc def"
            )
        )
        assertEquals(
            "https://cbt.my.id/?examkey=existing#/login",
            UrlSanitizer.buildExamLaunchUrl("https://cbt.my.id/?examkey=existing#/login", "ignored")
        )
    }

    @Test
    fun extractsHostForCompactDisplay() {
        assertEquals("cbt-sekolah.sch.id", UrlSanitizer.extractDisplayHost("https://cbt-sekolah.sch.id/"))
        assertEquals("192.168.1.10", UrlSanitizer.extractDisplayHost("http://192.168.1.10:8080"))
    }
}
