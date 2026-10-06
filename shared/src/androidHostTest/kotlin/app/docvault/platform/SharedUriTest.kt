package app.docvault.platform

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Share target input validation (Stage 11): only content URIs other apps grant are read. */
class SharedUriTest {
    @Test fun acceptsContentFromOtherApps() {
        assertTrue(acceptsSharedUri("content", "com.google.android.apps.docs.storage", "app.docvault"))
        assertTrue(acceptsSharedUri("content", "media", "app.docvault"))
    }

    @Test fun refusesFilesAndOurOwnProvider() {
        // file:///data/data/app.docvault/... would let another app make us read our private storage.
        assertFalse(acceptsSharedUri("file", null, "app.docvault"))
        assertFalse(acceptsSharedUri("content", "app.docvault.files", "app.docvault"))
        assertFalse(acceptsSharedUri(null, null, "app.docvault"))
        assertFalse(acceptsSharedUri("http", "evil.example", "app.docvault"))
    }
}
