package dev.rusty.app

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject

class CompanionLyricsMatchingTest {
    private val track=CompanionTrack("test","Writing on the Wall (feat. Post Malone, Cardi B & Rvssian)",
        "French Montana, Post Malone, Cardi B, Rvssian • From Smart Shuffle","MONTANA",201000)
    private fun candidate(title:String="Writing on the Wall",artist:String="French Montana",
        duration:Double=201.0,album:String="MONTANA",text:String="[00:02.00] Example line") =
        JSONObject().put("trackName",title).put("artistName",artist).put("duration",duration)
            .put("albumName",album).put("syncedLyrics",text)
    @Test fun featuredCreditsAndShuffleSuffixMatch() {
        val result=CompanionLyricsRepository.selectMatch(JSONArray().put(candidate()).toString(),track)
        assertEquals(LyricsKind.SYNCED,result.kind)
    }
    @Test fun rejectsWrongArtistRecordingAndDuration() {
        val results=JSONArray().put(candidate(artist="Will Stetson"))
            .put(candidate(title="Writing on the Wall (Live)")).put(candidate(duration=211.0))
        assertEquals(LyricsKind.NONE,CompanionLyricsRepository.selectMatch(results.toString(),track).kind)
    }
    @Test fun prefersMatchingAlbum() {
        val results=JSONArray().put(candidate(album="Single",text="[00:02.00] Other"))
            .put(candidate(text="[00:02.00] Correct"))
        assertEquals("Correct",CompanionLyricsRepository.selectMatch(results.toString(),track).lines.first().words)
    }
    @Test fun requiresKnownDurationForFallback() {
        assertEquals(LyricsKind.NONE,CompanionLyricsRepository.selectMatch(JSONArray().put(candidate()).toString(),track.copy(durationMs=0)).kind)
    }
}
