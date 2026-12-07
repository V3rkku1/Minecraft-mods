package dev.homemenu;

import net.minecraft.util.Util;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * What the computer is playing (Spotify, browser, Apple Music...), read without native libraries:
 * Linux asks playerctl (MPRIS), Windows runs a PowerShell helper on the media session API,
 * macOS asks Spotify/Music through AppleScript. Polls once a second, only while a music card is on screen.
 */
public final class SystemMedia {
    public record Info(String player, String title, String artist, boolean playing, long positionMs, long lengthMs, long sampledAt, String artUrl) {
        public long position() {
            long p = positionMs + (playing ? System.currentTimeMillis() - sampledAt : 0);
            return lengthMs > 0 ? Math.min(p, lengthMs) : p;
        }

        /** "Spotify" from "spotify", "Spotify.exe", "SpotifyAB.SpotifyMusic_x!Spotify", "org.mpris.MediaPlayer2.spotify". */
        public String playerName() {
            String n = player.substring(player.lastIndexOf('!') + 1).replaceAll("(?i)\\.exe$", "");
            n = n.substring(n.lastIndexOf('.') + 1).replaceAll("\\.instance\\d+$", "");
            return n.isEmpty() ? "" : Character.toUpperCase(n.charAt(0)) + n.substring(1);
        }
    }

    public static volatile Info current;
    public static volatile byte[] art; // cover image bytes (PNG/JPEG), changes only with the cover
    static volatile long wantedUntil;
    static volatile boolean unsupported;
    static Thread thread;
    static Path winCmd;
    static String artFor;

    static final Util.OperatingSystem OS = Util.getOperatingSystem();

    /** Called every frame by a visible music card: keeps polling alive for 3 more seconds. */
    public static synchronized void touch() {
        wantedUntil = System.currentTimeMillis() + 3000;
        if (thread != null || unsupported) return;
        thread = new Thread(SystemMedia::run, "HomeMenu system media");
        thread.setDaemon(true);
        thread.start();
    }

    public static void send(String command) { // toggle, next, previous
        Info i = current;
        if (i == null) return;
        Util.getIoWorkerExecutor().execute(() -> {
            try {
                switch (OS) {
                    case WINDOWS -> Files.writeString(winCmd, command);
                    case OSX -> exec(List.of("osascript", "-e", "tell application \"" + i.player() + "\" to "
                        + (command.equals("toggle") ? "playpause" : command + " track")));
                    default -> exec(List.of("playerctl", "-p", i.player(), command.equals("toggle") ? "play-pause" : command));
                }
            } catch (Exception e) {
                HomeMenu.LOG.debug("Media command failed", e);
            }
        });
    }

    private static void run() {
        try {
            if (OS == Util.OperatingSystem.WINDOWS) runWindows();
            else while (true) {
                if (System.currentTimeMillis() > wantedUntil) { Thread.sleep(250); continue; }
                String out = OS == Util.OperatingSystem.OSX ? exec(List.of("osascript", "-e", resource("macos.applescript")))
                    : exec(List.of("playerctl", "-a", "metadata", "--format",
                        "{{playerName}}\t{{status}}\t{{title}}\t{{artist}}\t{{position}}\t{{mpris:length}}\t{{mpris:artUrl}}"));
                update(OS == Util.OperatingSystem.OSX ? parseMac(out, System.currentTimeMillis()) : parseLinux(out, System.currentTimeMillis()));
                Thread.sleep(1000);
            }
        } catch (Exception e) {
            // playerctl/osascript/powershell missing or broken: the card falls back to the local player.
            HomeMenu.LOG.info("System media unavailable: {}", e.toString());
            unsupported = true;
            current = null;
        }
    }

    private static void runWindows() throws Exception {
        Path script = Files.createTempFile("homemenu-media", ".ps1");
        winCmd = script.resolveSibling(script.getFileName() + ".cmd");
        Files.writeString(script, resource("windows.ps1"));
        Process p = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", script.toString(), winCmd.toString())
            .redirectErrorStream(true).start();
        Runtime.getRuntime().addShutdownHook(new Thread(p::destroy));
        try (var in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] f = line.split("\t", -1);
                if (f.length == 8 && !f[7].equals("-")) art = f[7].isEmpty() ? null : Base64.getDecoder().decode(f[7]);
                current = parseWindows(line, System.currentTimeMillis());
            }
        }
        throw new IllegalStateException("powershell exited: " + p.waitFor());
    }

    private static void update(Info info) {
        current = info;
        String url = info == null ? null : info.artUrl();
        if (url == null || url.equals(artFor)) { if (url == null) { art = null; artFor = null; } return; }
        artFor = url;
        try {
            byte[] bytes = url.startsWith("file://") ? Files.readAllBytes(Path.of(URI.create(url)))
                : HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(4)).build(),
                    HttpResponse.BodyHandlers.ofByteArray()).body();
            art = bytes.length < 4 << 20 ? bytes : null;
        } catch (Exception e) {
            art = null;
        }
    }

    /** playerctl -a lines; the first playing player wins, else the first one. */
    static Info parseLinux(String out, long now) {
        Info first = null;
        for (String line : out.split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length < 7 || f[2].isBlank()) continue;
            Info i = new Info(f[0], f[2], f[3], f[1].equals("Playing"), num(f[4]) / 1000, num(f[5]) / 1000, now, f[6].isBlank() ? null : f[6]);
            if (i.playing()) return i;
            if (first == null) first = i;
        }
        return first;
    }

    static Info parseMac(String out, long now) {
        String[] f = out.replaceAll("[\r\n]+$", "").split("\t", -1); // strip() would eat an empty last field
        if (f.length < 7 || f[2].isBlank()) return null;
        return new Info(f[0], f[2], f[3], f[1].equals("playing"), num(f[4]), num(f[5]), now, f[6].isBlank() ? null : f[6]);
    }

    static Info parseWindows(String line, long now) {
        String[] f = line.split("\t", -1);
        if (f.length < 7 || !f[0].equals("M") || f[3].isBlank()) return null;
        return new Info(f[1], f[3], f[4], f[2].equalsIgnoreCase("True"), num(f[5]), num(f[6]), now, null);
    }

    static long num(String s) {
        try { return (long) Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return 0; }
    }

    static String resource(String name) throws Exception {
        try (InputStream in = SystemMedia.class.getResourceAsStream("/assets/homemenu/media/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static String exec(List<String> cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(false).start();
        byte[] out = p.getInputStream().readAllBytes();
        if (!p.waitFor(3, TimeUnit.SECONDS)) p.destroyForcibly();
        return new String(out, StandardCharsets.UTF_8);
    }
}
