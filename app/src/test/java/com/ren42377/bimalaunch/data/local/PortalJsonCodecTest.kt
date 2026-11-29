package com.ren42377.bimalaunch.data.local

import com.ren42377.bimalaunch.data.model.SchoolPortal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalJsonCodecTest {

    @Test
    fun decodeReturnsEmptyListByDefaultOrMalformedInput() {
        assertTrue(PortalJsonCodec.decode(null).isEmpty())
        assertTrue(PortalJsonCodec.decode("").isEmpty())
        assertTrue(PortalJsonCodec.decode("invalid-json").isEmpty())
    }

    @Test
    fun roundTripsPortalsWithoutInjectingDefaults() {
        val input = listOf(
            SchoolPortal(
                id = "1",
                name = "Sekolah A",
                url = "https://cbt-a.sch.id",
                customUserAgent = "",
                examKey = "",
                customAppSignature = ""
            ),
            SchoolPortal(
                id = "2",
                name = "Sekolah B",
                url = "https://cbt-b.sch.id",
                customUserAgent = "custom-ua",
                examKey = "secret123",
                customAppSignature = "abc123signature"
            )
        )

        val encoded = PortalJsonCodec.encode(input)
        val decoded = PortalJsonCodec.decode(encoded)

        assertEquals(input, decoded)
    }

    @Test
    fun decodeForImportSupportsArraysObjectsWrappersAndNormalizesUrls() {
        val arrayJson = """
            [
              {"name": "SMAN 4", "url": "cbt.sman4.sch.id", "examKey": "KEY1"},
              {"name": "", "url": "https://invalid-no-name.sch.id"},
              {"name": "BadUrl", "url": "ftp://example.com"}
            ]
        """.trimIndent()
        val fromArray = PortalJsonCodec.decodeForImport(arrayJson)
        assertEquals(1, fromArray.size)
        assertEquals("SMAN 4", fromArray[0].name)
        assertEquals("https://cbt.sman4.sch.id", fromArray[0].url)
        assertEquals("KEY1", fromArray[0].examKey)
        assertTrue(fromArray[0].id.isNotBlank())

        val singleObjectJson = """{"name": "Single School", "url": "https://exam.school.id"}"""
        val fromSingle = PortalJsonCodec.decodeForImport(singleObjectJson)
        assertEquals(1, fromSingle.size)
        assertEquals("Single School", fromSingle[0].name)

        val wrapperJson = """{"portals": [{"schoolName": "Wrapped", "websiteUrl": "wrap.sch.id"}]}"""
        val fromWrapper = PortalJsonCodec.decodeForImport(wrapperJson)
        assertEquals(1, fromWrapper.size)
        assertEquals("Wrapped", fromWrapper[0].name)
        assertEquals("https://wrap.sch.id", fromWrapper[0].url)

        assertTrue(PortalJsonCodec.decodeForImport("not-json").isEmpty())
    }
}
