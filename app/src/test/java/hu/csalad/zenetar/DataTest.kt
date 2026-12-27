package hu.csalad.zenetar

import hu.csalad.zenetar.data.Group
import hu.csalad.zenetar.data.HomeTile
import hu.csalad.zenetar.data.Jamendo
import hu.csalad.zenetar.data.LibraryData
import hu.csalad.zenetar.data.LimitedStream
import hu.csalad.zenetar.data.Playlist
import hu.csalad.zenetar.data.Radio
import hu.csalad.zenetar.data.SavedVideo
import hu.csalad.zenetar.data.Station
import hu.csalad.zenetar.data.Track
import hu.csalad.zenetar.data.Video
import hu.csalad.zenetar.data.WifiServer
import hu.csalad.zenetar.data.YouTube
import hu.csalad.zenetar.data.audioType
import hu.csalad.zenetar.data.formatTime
import hu.csalad.zenetar.data.group
import hu.csalad.zenetar.data.matches
import hu.csalad.zenetar.data.moved
import hu.csalad.zenetar.data.namesFromFile
import hu.csalad.zenetar.data.parseYear
import hu.csalad.zenetar.data.realName
import hu.csalad.zenetar.data.safeFileName
import hu.csalad.zenetar.data.unescaped
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class DataTest {
    private fun track(title: String, artist: String = "", year: Int? = null, key: String = title) =
        Track(id = 0, uri = "x", fileKey = key, title = title, artist = artist, year = year)

    @Test fun mentesEsVisszatoltes() {
        val data = LibraryData(
            listOf(
                Track(1, "content://a", "a.mp3|5", "Cím", "Előadó", "Album", 1998, 1000, 7, true, Group.HU_RETRO),
                Track(2, "content://b", "b.mp3|6", "Másik", "")
            ),
            listOf(Playlist(1, "Buli", listOf(2, 1))),
            listOf(Station("u", "Adó", "http://x", "pop", true)),
            listOf(HomeTile("lista:1", true), HomeTile(HomeTile.FRESH)),
            listOf(SavedVideo(Video("dQw4w9WgXcQ", "Dal", "Csatorna"), 5)),
            listOf(2, 1)
        )
        assertEquals(data, LibraryData.fromJson(data.toJson()))
    }

    @Test fun ugyanazAFajlEgyszerKerulBe() {
        val once = LibraryData().withNew(listOf(track("A"), track("A"), track("B")))
        assertEquals(listOf(1L, 2L), once.tracks.map { it.id })
        assertEquals(once, once.withNew(listOf(track("B"))))
    }

    @Test fun torlesAListakbolIs() {
        val data = LibraryData().withNew(listOf(track("A"), track("B")))
            .copy(playlists = listOf(Playlist(1, "L", listOf(1, 2)))).withoutTrack(1)
        assertEquals(listOf(2L), data.playlists[0].trackIds)
    }

    @Test fun csoportok() {
        assertEquals(Group.FRESH, track("Valami", year = 2025).group(2026))
        assertEquals(Group.HU_RETRO, track("Gyöngyhajú lány", "Omega", 1969).group(2026))
        assertEquals(Group.HU_RETRO, track("Nem kell más", "Valaki", 2001).group(2026))
        assertEquals(Group.INT_RETRO, track("Some Song", "Some Band", 1985).group(2026))
        assertEquals(Group.NONE, track("Some Song", year = 2015).group(2026))
        assertEquals(Group.NONE, track("Év nélkül").group(2026))
        assertEquals(Group.FRESH, track("X", year = 1970).copy(manualGroup = Group.FRESH).group(2026))
    }

    @Test fun nevAFajlbol() {
        assertEquals("Előadó" to "Dal", namesFromFile("03. Előadó - Dal.mp3"))
        assertEquals("" to "Csak cím", namesFromFile("Csak_cím.mp3"))
        assertEquals("" to "99 dal", namesFromFile("99 dal.mp3"))
    }

    @Test fun kereses() {
        val t = track("Gyöngyhajú lány", "Omega")
        assertTrue(t.matches("gyongy omega"))
        assertFalse(t.matches("edda"))
    }

    @Test fun apropsagok() {
        assertEquals(1998, parseYear("1998-05-01"))
        assertNull(parseYear("0"))
        assertEquals("", "<unknown>".realName())
        assertEquals("audio/mpeg", audioType("A.MP3"))
        assertNull(audioType("kep.jpg"))
        assertEquals("a_b.mp3", safeFileName("../x/a:b.mp3"))
        assertEquals("3:05", formatTime(185_000))
        assertEquals("1:00:01", formatTime(3_601_000))
    }

    @Test fun radiolista() {
        val stations = Radio.parse(
            """[{"stationuuid":"1","name":" Adó ","url_resolved":"http://a","tags":"pop,retro","hls":0},
               {"stationuuid":"2","name":"Üres","url_resolved":"","url":""}]"""
        )
        assertEquals(listOf(Station("1", "Adó", "http://a", "pop, retro")), stations)
    }

    @Test fun regiMentesbenAlapCsempek() {
        assertEquals(HomeTile.builtIn, LibraryData.fromJson("""{"tracks":[]}""").tiles.map { it.key })
    }

    @Test fun csempek() {
        val data = LibraryData().withNew(listOf(track("A"), track("B"))).copy(
            playlists = listOf(Playlist(7, "Autóba", listOf(2, 1))),
            tiles = listOf(HomeTile("lista:7"), HomeTile("lista:99"), HomeTile(HomeTile.HU_RETRO))
        )
        assertEquals(listOf("lista:7", HomeTile.HU_RETRO), data.visibleTiles().map { it.key })
        assertEquals("Autóba", data.tileTitle("lista:7"))
        assertEquals("Magyar retró", data.tileTitle(HomeTile.HU_RETRO))
        assertEquals(listOf("B", "A"), data.tileTracks("lista:7", 2026).map { it.title })
        assertEquals(listOf(HomeTile.FRESH, HomeTile.INT_RETRO, HomeTile.FAVORITES), data.missingTiles())
    }

    @Test fun kedvencekSorrendje() {
        val data = LibraryData().withNew(listOf(track("A"), track("B"), track("C")))
        val all = data.copy(tracks = data.tracks.map { it.copy(favorite = true) }, favoriteOrder = listOf(3, 1))
        assertEquals(listOf("C", "A", "B"), all.favorites().map { it.title })
    }

    @Test fun athelyezes() {
        assertEquals(listOf(2, 3, 1), listOf(1, 2, 3).moved(0, 2))
        assertEquals(listOf(3, 1, 2), listOf(1, 2, 3).moved(2, 0))
        assertEquals(listOf(1, 2), listOf(1, 2).moved(-1, 0))
    }

    @Test fun kodoltJelek() {
        assertEquals("Pop & Deep House", "Pop &amp; Deep House".unescaped())
        assertEquals("Don't \"x\" &foo;", "Don&#039;t &quot;x&#x22; &foo;".unescaped())
    }

    @Test fun youtubeTalalatok() {
        val text = """{"items":[{"id":{"videoId":"dQw4w9WgXcQ"},"snippet":{"title":"Dal","channelTitle":"Csatorna"}},
            {"id":{"videoId":"rossz id"},"snippet":{"title":"X"}},{"id":{"channelId":"c"},"snippet":{}}]}"""
        assertEquals(listOf(Video("dQw4w9WgXcQ", "Dal", "Csatorna")), YouTube.parse(text))
        assertEquals("dQw4w9WgXcQ", YouTube.parse("""{"items":[{"id":"dQw4w9WgXcQ","snippet":{}}]}""")[0].id)
        assertTrue(YouTube.explain(403, "quotaExceeded").contains("elfogyott"))
        assertTrue(YouTube.explain(400, "API key not valid").contains("kulcs"))
    }

    @Test fun jamendoTalalatok() {
        val tracks = Jamendo.parse(
            """{"headers":{"code":0},"results":[
              {"id":"1","name":"Dal/2","artist_name":"AC","duration":61,"audio":"https://a","audiodownload":"https://d","audiodownload_allowed":true,"shareurl":"https://s"},
              {"id":"2","name":"Tiltott","audiodownload":"","audiodownload_allowed":false}]}"""
        )
        assertEquals(1, tracks.size)
        assertEquals("AC - Dal 2.mp3", tracks[0].fileName)
        assertThrows(IOException::class.java) { Jamendo.parse("""{"headers":{"code":5,"error_message":"x"},"results":[]}""") }
    }

    @Test fun feltoltes() {
        assertEquals(
            mapOf("kod" to "12", "nev" to "Szép dal.mp3"),
            WifiServer.parseQuery("kod=12&nev=Sz%C3%A9p%20dal.mp3")
        )
        assertEquals("GET / HTTP/1.1", WifiServer.readLine("GET / HTTP/1.1\r\nX".byteInputStream()))
        assertEquals("abc", LimitedStream("abcdef".byteInputStream(), 3).readBytes().decodeToString())
        assertThrows(IOException::class.java) { LimitedStream("ab".byteInputStream(), 3).readBytes() }
    }
}
