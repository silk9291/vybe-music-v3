package com.vybe.music
import org.junit.Assert.assertEquals
import org.junit.Test
class SearchTest {
    @Test fun findsByTitle() = assertEquals(1, demoTracks.search("song 3").size)
}
