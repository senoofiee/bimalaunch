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
}
