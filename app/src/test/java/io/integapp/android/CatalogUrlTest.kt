package io.integapp.android

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogUrlTest {
    @Test fun acceptsDefaultAndCustomHttpsPorts() {
        assertEquals(-1, catalogUrl("https://example.org/app").port)
        assertEquals(8443, catalogUrl("https://example.org:8443/app").port)
    }

    @Test fun acceptsEncodedBracketsInPathsAndLiteralBracketsInIpv6Hosts() {
        assertEquals("/dict%5B1%5D.txt", catalogUrl("https://example.org/dict%5B1%5D.txt").path)
        assertEquals("/a", catalogUrl("https://[2001:db8::1]/a").path)
    }

    @Test(expected = PackageError::class)
    fun rejectsUnescapedBracketsInPaths() {
        catalogUrl("https://example.org/dict[1].txt")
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
