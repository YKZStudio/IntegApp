package io.integapp.android

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogUrlTest {
    @Test fun acceptsDefaultAndCustomHttpsPorts() {
        assertEquals(-1, catalogUrl("https://example.org/app").port)
        assertEquals(8443, catalogUrl("https://example.org:8443/app").port)
    }

    @Test(expected = PackageError::class)
    fun rejectsZeroPort() {
        catalogUrl("https://example.org:0/app")
    }

    @Test(expected = PackageError::class)
    fun rejectsOutOfRangePort() {
        catalogUrl("https://example.org:65536/app")
    }
}
