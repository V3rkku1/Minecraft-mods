package dev.homemenu;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.sound.SoundCategory;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.nio.ByteBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Plays .ogg files from .minecraft/music on its own thread (javax.sound, outside Minecraft's sound engine,
 * so any file works without a resource pack). Volume follows the Master slider.
 * Skipped: mp3/flac, cover art, Spotify/system media control (needs native code per OS).
 */
public final class MusicPlayer {
    public static final Path DIR = FabricLoader.getInstance().getGameDir().resolve("music");
    public static List<Path> tracks = List.of();
    public static int index = -1;
    public static volatile boolean playing;
    public static volatile int pos, length, rate = 1; // in frames
    public static String error;
    static volatile int generation;

    public static void refresh() {
        try {
            Files.createDirectories(DIR);
            try (Stream<Path> s = Files.list(DIR)) { tracks = s.filter(p -> p.toString().toLowerCase().endsWith(".ogg")).sorted().toList(); }
        } catch (Exception e) { tracks = List.of(); }
    }

    public static String title() {
        if (tracks.isEmpty()) return "No music";
        String n = tracks.get(Math.max(0, Math.min(index, tracks.size() - 1))).getFileName().toString();
        return n.substring(0, n.length() - 4);
    }

    public static void toggle() {
        if (index < 0) skip(0); else playing = !playing;
    }

    public static void skip(int delta) {
        refresh();
        if (tracks.isEmpty()) return;
        int i = Math.floorMod((index < 0 ? 0 : index) + delta, tracks.size());
        // "Back" restarts the track first, like most players.
        if (delta < 0 && pos > rate * 3) { pos = 0; return; }
        play(i);
    }

    public static void seek(double fraction) { pos = (int) (Math.max(0, Math.min(1, fraction)) * length); }

    static void play(int i) {
        index = i; pos = 0; length = 0; error = null; playing = true;
        int gen = ++generation;
        Path file = tracks.get(i);
        Thread t = new Thread(() -> run(file, gen), "HomeMenu music");
        t.setDaemon(true);
        t.start();
    }

    private static void run(Path file, int gen) {
        ByteBuffer in = null; ShortBuffer pcm = null; long ogg = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            byte[] bytes = Files.readAllBytes(file);
            in = MemoryUtil.memAlloc(bytes.length).put(bytes).flip();
            ogg = STBVorbis.stb_vorbis_open_memory(in, stack.mallocInt(1), null);
            if (ogg == 0) throw new IllegalStateException("not a valid .ogg (Vorbis) file");
            STBVorbisInfo info = STBVorbisInfo.malloc(stack);
            STBVorbis.stb_vorbis_get_info(ogg, info);
            int channels = info.channels();
            rate = info.sample_rate();
            length = STBVorbis.stb_vorbis_stream_length_in_samples(ogg);
            AudioFormat fmt = new AudioFormat(rate, 16, channels, true, false);
            try (SourceDataLine line = AudioSystem.getSourceDataLine(fmt)) {
                line.open(fmt, rate / 10 * channels * 2); // ~100 ms buffer, so pause and seek react fast
                line.start();
                int chunk = 1024, at = 0;
                pcm = MemoryUtil.memAllocShort(chunk * channels);
                byte[] buf = new byte[chunk * channels * 2];
                while (gen == generation) {
                    if (!playing) { Thread.sleep(20); continue; }
                    if (pos != at) { at = pos; STBVorbis.stb_vorbis_seek(ogg, at); } // user dragged the bar
                    pcm.clear();
                    int frames = STBVorbis.stb_vorbis_get_samples_short_interleaved(ogg, channels, pcm);
                    if (frames <= 0) { MinecraftClient.getInstance().execute(() -> { if (gen == generation) skip(1); }); break; }
                    float vol = MinecraftClient.getInstance().options.getSoundVolume(SoundCategory.MASTER);
                    for (int i = 0, n = frames * channels; i < n; i++) {
                        int v = (int) (pcm.get(i) * vol);
                        buf[i * 2] = (byte) v; buf[i * 2 + 1] = (byte) (v >> 8);
                    }
                    line.write(buf, 0, frames * channels * 2);
                    at += frames;
                    if (gen == generation && pos == at - frames) pos = at; // a seek during write wins
                }
                line.stop(); line.flush();
            }
        } catch (Exception e) {
            if (gen == generation) { error = e instanceof IllegalArgumentException ? "No audio output device" : e.getMessage(); playing = false; }
        } finally {
            if (ogg != 0) STBVorbis.stb_vorbis_close(ogg);
            MemoryUtil.memFree(in);
            MemoryUtil.memFree(pcm);
        }
    }
}
