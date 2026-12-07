package dev.homemenu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SystemMediaTest {
    @Test
    void linuxPrefersPlayingPlayer() {
        String out = "firefox\tPaused\tSome video\t\t0\t0\t\n"
            + "spotify\tPlaying\tJane!\tThe Long Faces\t153000000\t180000000\thttps://i.scdn.co/image/x\n";
        var i = SystemMedia.parseLinux(out, 1000);
        assertEquals("Jane!", i.title());
        assertEquals(153_000, i.positionMs());
        assertEquals(180_000, i.lengthMs());
        assertTrue(i.playing());
        assertEquals("Spotify", i.playerName());
        assertNull(SystemMedia.parseLinux("", 0));
    }

    @Test
    void windowsLine() {
        var i = SystemMedia.parseWindows("M\tSpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify\tTrue\tJane!\tThe Long Faces\t2500\t180000\t-", 0);
        assertEquals("Spotify", i.playerName());
        assertTrue(i.playing());
        assertEquals(2500, i.positionMs());
        assertNull(SystemMedia.parseWindows("N", 0));
        assertEquals("Chrome", SystemMedia.parseWindows("M\tchrome.exe\tFalse\tX\tY\t0\t0\t", 0).playerName());
    }

    @Test
    void macLineAndLivePosition() {
        var i = SystemMedia.parseMac("Spotify\tplaying\tJane!\tThe Long Faces\t1000\t180000\thttps://x\n", 0);
        assertEquals("Spotify", i.player());
        assertTrue(i.position() >= 1000);
        var paused = SystemMedia.parseMac("Music\tpaused\tSong\tArtist\t5000\t6000\t", System.currentTimeMillis() - 10_000);
        assertEquals(5000, paused.position()); // paused: no extrapolation
        assertNull(paused.artUrl());
    }
}
