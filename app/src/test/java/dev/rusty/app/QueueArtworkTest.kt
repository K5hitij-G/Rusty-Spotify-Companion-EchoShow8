package dev.rusty.app

import org.junit.Assert.*
import org.junit.Test

class QueueArtworkTest {
    @Test fun referenceCacheIsBoundedAndExpiresFailuresEarlier() {
        var now=0L
        val cache=QueueArtwork.ReferenceCache(2){now}
        cache.put("a",listOf("cover-a"))
        cache.put("b",emptyList())
        assertEquals(emptyList<String>(),cache.get("b"))
        now=30_001
        assertNull(cache.get("b"))
        assertEquals(listOf("cover-a"),cache.get("a"))
        cache.put("c",listOf("cover-c"))
        cache.get("a")
        cache.put("d",listOf("cover-d"))
        assertNull(cache.get("c"))
        assertEquals(listOf("cover-a"),cache.get("a"))
        now=3_600_001
        assertNull(cache.get("a"))
    }
    private val id = "11dFghVXANMlKmJXsNCbNl"
    private val image = "ab67616d00001e02ff9ca10b55ce82ae553c8228"

    @Test fun exactTrackReferencesOnly() {
        val expected = "https://open.spotify.com/track/$id"
        assertEquals(expected, QueueArtwork.trackReference("spotify:track:$id"))
        assertEquals(expected, QueueArtwork.trackReference("$expected?si=ignored"))
        assertEquals(expected, QueueArtwork.trackReference(id))
        assertNull(QueueArtwork.trackReference("spotify:album:$id"))
        assertNull(QueueArtwork.trackReference("https://evil.example/track/$id"))
        assertNull(QueueArtwork.trackReference("https://open.spotify.com.evil.example/track/$id"))
        assertNull(QueueArtwork.trackReference("https://open.spotify.com@evil.example/track/$id"))
    }

    @Test fun prefersLargerSpotifyCoverWithOriginalFallback() {
        val larger = image.replaceRange(12,16,"b273")
        assertEquals(listOf("https://i.scdn.co/image/$larger","https://i.scdn.co/image/$image"),
            QueueArtwork.candidates("spotify:image:$image"))
        assertEquals(2, QueueArtwork.candidates("https://i.scdn.co/image/$image").size)
        assertTrue(QueueArtwork.candidates("http://i.scdn.co/image/$image").isEmpty())
        assertTrue(QueueArtwork.candidates("https://example.org/image/$image").isEmpty())
        assertTrue(QueueArtwork.candidates("https://i.scdn.co/image/$image?redirect=x").isEmpty())
        assertTrue(QueueArtwork.candidates("file:///sdcard/art.png").isEmpty())
    }
}
