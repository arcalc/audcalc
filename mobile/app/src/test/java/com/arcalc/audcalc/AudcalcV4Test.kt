package com.arcalc.audcalc

import com.arcalc.audcalc.model.AbLoopRange
import com.arcalc.audcalc.model.AudioRepositoryConfig
import com.arcalc.audcalc.model.LibraryTab
import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.providers.QuranApiProvider
import com.arcalc.audcalc.providers.SuggestionsSyncManager
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AudcalcV4Test {

    @Test
    fun parseQuranAndLecturesSuggestionsJson() {
        val quranFile = listOf(File("src/main/assets/quran_suggestions.json"), File("app/src/main/assets/quran_suggestions.json")).first { it.exists() }
        assertTrue("quran_suggestions.json asset must exist", quranFile.exists())
        val qBundle = SuggestionsSyncManager.parseBundle(quranFile.readText(Charsets.UTF_8))
        assertEquals(2, qBundle.playlists.size)
        assertTrue(qBundle.playlists.any { it.id == "PLywzwjEKA0dLL51jgl9YBkKcQ26s-Jyfu" })
        assertTrue(qBundle.playlists.any { it.id == "PLCbNqMB0sRYY" })
        assertTrue(qBundle.items.isNotEmpty())

        val lecFile = listOf(File("src/main/assets/lectures_suggestions.json"), File("app/src/main/assets/lectures_suggestions.json")).first { it.exists() }
        assertTrue("lectures_suggestions.json asset must exist", lecFile.exists())
        val lBundle = SuggestionsSyncManager.parseBundle(lecFile.readText(Charsets.UTF_8))
        assertEquals(1, lBundle.playlists.size)
        assertEquals("PLWywt1VgUZE2teVLKFMigstzJ2GepP9wD", lBundle.playlists.first().id)
        assertTrue(lBundle.items.isNotEmpty())
    }

    @Test
    fun quranAudioSearchAndSurahTrack() {
        val matches = QuranApiProvider.searchReciters(QuranApiProvider.featuredReciters, "المنشاوي", "Hafs")
        assertTrue(matches.isNotEmpty())
        val surah18 = QuranApiProvider.all114Surahs[17]
        val track = QuranApiProvider.surahTrack(matches.first(), surah18)
        assertEquals(Source.MP3Quran, track.source)
        assertTrue(track.webUrl.endsWith("/018.mp3"))
    }

    @Test
    fun repositoryConfigRoundTrip() {
        val defaults = AudioRepositoryConfig.defaults()
        assertTrue(defaults.any { it.type == "archiveorg" })
        val json = defaults.first().toJson()
        val parsed = AudioRepositoryConfig.fromJson(json)
        assertEquals(defaults.first().id, parsed.id)
        assertEquals(defaults.first().preferredFormats, parsed.preferredFormats)
    }

    @Test
    fun abLoopAndLibraryTabsValidation() {
        assertFalse(AbLoopRange(5000L, 2000L, true).isValid)
        assertTrue(AbLoopRange(1000L, 9000L, true).isValid)
        assertEquals(10, LibraryTab.defaultOrder.size)
    }
}
