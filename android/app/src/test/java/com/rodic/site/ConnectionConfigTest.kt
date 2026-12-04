package com.rodic.site

import org.junit.Assert.*
import org.junit.Test

class ConnectionConfigTest {
    @Test
    fun acceptsServerOriginsAndRejectsAmbiguousDestinations() {
        assertEquals(
            "https://inspections.example.org",
            ConnectionConfig.normalize(" https://inspections.example.org/ "),
        )
        assertEquals(
            "http://192.168.1.10:8080",
            ConnectionConfig.normalize("http://192.168.1.10:8080"),
        )
        for (value in
            listOf(
                "file:///tmp/server",
                "https://user:password@example.org",
                "https://example.org/api",
                "https://example.org?token=x",
                "https://example.org:70000",
            )) {
            assertThrows(IllegalArgumentException::class.java) { ConnectionConfig.normalize(value) }
        }
    }
}
