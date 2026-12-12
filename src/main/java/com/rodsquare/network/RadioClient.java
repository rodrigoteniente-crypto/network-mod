package com.rodsquare.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL10;

/**
 * The radio on your side: the list of stations, the files that come from the server, a thread that decodes the MP3 at
 * the second the shared clock says, and an OpenAL source of its own that plays it. Up to 80% it sounds like a radio
 * behind you (narrow band, quieter, an echo in caves and a short one in woods); above that, full and loud.
 */
final class RadioClient {
    private RadioClient() { }

    static final class Tr { String name, file; long ms; }
    static final class St { String id, name; boolean logo; final List<Tr> tr = new ArrayList<>(); long total, bytes; }

    record Chunk(short[] pcm, int ch, int rate, float level, float bass, float treble) { }

    static volatile List<St> stations = List.of();
    static volatile long offset;   // server clock minus ours
    static int stamp;
    static String lastSig = "";
    static volatile String current = "";
    static volatile boolean on;
    static volatile int vol = 50;
    /** How loud you hear other people's radios (the ones they carry or leave on the floor): yours to choose, 0 is silence. */
    static volatile int others = 70;
    static volatile float level;   // the live meter, 0..1
    static volatile float bass, treble;   // the same, for the low and the high end: the notebook's keys follow them
    static float lowZ, highZ, shownBass, shownTreble;
    static volatile String status = "";
    static volatile int env;       // 0 open air, 1 woods, 2 cave
    static volatile int trackIdx = -1;
    static long cardAt;

    static long clock() { return System.currentTimeMillis() + offset; }

    // ---------------------------------------------------------------- what comes from the server

    static void onList(JsonObject o) {
        if (o == null) return;
        offset = NetClient.l(o, "now", System.currentTimeMillis()) - System.currentTimeMillis();
        List<St> out = new ArrayList<>();
        for (JsonElement e : NetClient.arr(o, "st")) {
            JsonObject so = e.getAsJsonObject();
            St s = new St();
            s.id = NetClient.s(so, "id", "?");
            s.name = NetClient.s(so, "name", s.id);
            s.logo = NetClient.b(so, "logo");
            s.bytes = NetClient.l(so, "bytes", 0);
            for (JsonElement t : NetClient.arr(so, "tracks")) {
                Tr tr = new Tr();
                tr.name = NetClient.s(t.getAsJsonObject(), "n", "?");
                tr.file = NetClient.s(t.getAsJsonObject(), "f", tr.name + ".mp3");
                tr.ms = NetClient.l(t.getAsJsonObject(), "ms", 0);
                s.tr.add(tr);
                s.total += tr.ms;
            }
            out.add(s);
        }
        String sig = String.valueOf(o.get("st"));
        if (!sig.equals(lastSig)) {
            if (!lastSig.isEmpty()) synchronized (FILES) { FILES.clear(); ASKED.clear(); STALE.addAll(PART.keySet()); }   // (0.73: the stations changed: a song held by its number may be another one now)
            lastSig = sig; stamp++;
        }   // (a rebuild on every answer made the buttons click without end)
        stations = out;
        if (!prefsLoaded) loadPrefs();
        if (st() == null && !out.isEmpty()) current = out.get(0).id;
        for (St s : out) if (s.logo) want("r:" + s.id + "|logo");
        if (Minecraft.getInstance().screen instanceof RadioMaker rm) rm.listed();
    }

    /** The station chosen on your radio (the screen shows it, on or off). */
    static St st() { for (St s : stations) if (s.id.equals(current)) return s; return null; }
    /** What sounds: yours if it is on, else the one you hear from someone near. */
    static St playing() { String id = playId(); for (St s : stations) if (s.id.equals(id)) return s; return null; }

    // ---------------------------------------------------------------- other people's radios, in EL POZO

    /** Who has a radio on and which station (the server tells everybody). */
    static final Map<java.util.UUID, String> OTHERS = new HashMap<>();
    static final double NEAR = 16;   // blocks; it is loud only right beside them
    /** Where the radio you hear is (it sounds from there, in 3D). */
    static volatile double hx, hy, hz;
    /** The station you hear from someone near you (your own off), and how loud by the distance. */
    static volatile String heard = "";
    static float heardGain;
    static String playId() { return on ? current : heard; }

    static void tell() {
        try { if (Minecraft.getInstance().getConnection() != null) NetClient.send("radioOn", Map.of("s", on ? current : "")); } catch (Exception ignored) { }
    }

    /** Your own radio off and you in EL POZO: the nearest player playing one, within NEAR, is what you hear. Your own on: only yours. In the city, only yours. */
    static void listen(Minecraft mc) {
        String want = "";
        float g = 0;
        if (!on && mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            double best = NEAR;
            for (var p : mc.level.players()) {
                if (p == mc.player) continue;
                String id = OTHERS.get(p.getUUID());
                if (id == null || id.isEmpty()) continue;
                boolean known = false;
                for (St s : stations) if (s.id.equals(id)) known = true;
                double d = p.distanceTo(mc.player);
                if (known && d < best) { best = d; want = id; hx = p.getX(); hy = p.getEyeY() - 0.4; hz = p.getZ(); }
            }
            float k = (float) (1 - best / NEAR);
            g = want.isEmpty() ? 0 : k * k * k;
        }
        heardGain += (g - heardGain) * 0.2f;
        if (!want.equals(heard)) {
            boolean was = !heard.isEmpty();
            heard = want;
            if (!want.isEmpty()) restart();
            else if (was && !on) { gen++; Q.clear(); level = 0; }
        }
    }

    static final Map<String, byte[]> FILES = new LinkedHashMap<>(4, 0.75f, true);   // the last few tracks, in memory
    static final Map<String, ByteArrayOutputStream> PART = new HashMap<>();
    static final Set<String> ASKED = new HashSet<>();
    /** On their way when the stations changed: what arrives is the old file, not kept. */
    static final Set<String> STALE = new HashSet<>();

    static void want(String key) {
        synchronized (FILES) { if (FILES.containsKey(key) || !ASKED.add(key)) return; }
        PacketDistributor.sendToServer(new NetworkMod.Blob(key, -1, 0, new byte[0]));
    }

    static void receive(NetworkMod.Blob b) {
        var out = PART.computeIfAbsent(b.key(), k -> new ByteArrayOutputStream());
        out.writeBytes(b.data());
        if (b.part() + 1 < b.total()) return;
        PART.remove(b.key());
        if (STALE.remove(b.key())) { synchronized (FILES) { ASKED.remove(b.key()); } if (b.key().endsWith("|logo")) want(b.key()); return; }
        byte[] all = out.toByteArray();
        if (b.key().endsWith("|logo")) { logo(b.key().substring(2, b.key().length() - 5), all); return; }
        synchronized (FILES) {
            FILES.put(b.key(), all);
            while (FILES.size() > 8) { var it = FILES.keySet().iterator(); String old = it.next(); it.remove(); ASKED.remove(old); }
        }
    }

    // ---------------------------------------------------------------- logos: one in colour, one in grey for the HUD card

    static final Map<String, ResourceLocation[]> LOGOS = new HashMap<>();

    static void logo(String id, byte[] data) {
        try {
            var img = javax.imageio.ImageIO.read(new ByteArrayInputStream(data));
            if (img == null) return;
            int w = Math.min(256, img.getWidth()), h = Math.min(256, img.getHeight());
            NativeImage c = new NativeImage(w, h, true), g = new NativeImage(w, h, true);
            for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) {
                int argb = img.getRGB(x * img.getWidth() / w, y * img.getHeight() / h);
                int a = argb >>> 24, r = argb >> 16 & 255, gr = argb >> 8 & 255, bl = argb & 255, l = (int) (r * 0.3 + gr * 0.59 + bl * 0.11);
                c.setPixelRGBA(x, y, a << 24 | bl << 16 | gr << 8 | r);
                g.setPixelRGBA(x, y, a << 24 | l << 16 | l << 8 | l);
            }
            String n = Integer.toHexString(id.hashCode());
            ResourceLocation rc = ResourceLocation.fromNamespaceAndPath("network", "radio_c_" + n), rg = ResourceLocation.fromNamespaceAndPath("network", "radio_g_" + n);
            var tm = Minecraft.getInstance().getTextureManager();
            tm.register(rc, new DynamicTexture(c));
            tm.register(rg, new DynamicTexture(g));
            LOGOS.put(id, new ResourceLocation[]{rc, rg});
        } catch (Exception e) { NetworkMod.LOG.warn("radio logo failed: {}", e.toString()); }
    }

    // ---------------------------------------------------------------- what you set (kept between sessions; the first time it starts at 50%)

    static boolean prefsLoaded;
    static Path prefs() { return Minecraft.getInstance().gameDirectory.toPath().resolve("network-radio.txt"); }

    static void loadPrefs() {
        prefsLoaded = true;
        try {
            for (String l : Files.readAllLines(prefs())) {
                if (l.startsWith("vol=")) vol = Math.max(0, Math.min(100, Integer.parseInt(l.substring(4).trim())));
                if (l.startsWith("others=")) others = Math.max(0, Math.min(100, Integer.parseInt(l.substring(7).trim())));
                if (l.startsWith("station=")) current = l.substring(8).trim();
            }
        } catch (Exception ignored) { }
    }

    static void savePrefs() { try { Files.writeString(prefs(), "vol=" + vol + "\nothers=" + others + "\nstation=" + current + "\n"); } catch (Exception ignored) { } }

    static void setVol(double v) { vol = (int) Math.round(v); savePrefs(); }
    static void setOthers(double v) { others = (int) Math.round(v); savePrefs(); }

    static void toggle() { if (on) stop(); else start(); }

    static void select(String id) { current = id; savePrefs(); if (on) { restart(); tell(); } }

    static void step(int d) {
        var l = stations;
        if (l.isEmpty()) return;
        int i = 0;
        for (int k = 0; k < l.size(); k++) if (l.get(k).id.equals(current)) i = k;
        select(l.get(Math.floorMod(i + d, l.size())).id);
    }

    // ---------------------------------------------------------------- the decoder thread

    static volatile int gen;
    static final LinkedBlockingQueue<Chunk> Q = new LinkedBlockingQueue<>(6);
    static volatile String title = "", artist = "";
    static volatile long trackStart;   // on the shared clock

    static void start() {
        if (st() == null) return;
        on = true;
        heard = "";
        restart();
        tell();
    }

    static void restart() {
        int g = ++gen;
        Q.clear();
        flushAL = true;
        cardAt = Util.getMillis();
        Thread t = new Thread(() -> decode(g), "network-radio");
        t.setDaemon(true);
        t.start();
    }

    static void stop() { boolean was = on; on = false; gen++; Q.clear(); status = ""; level = 0; heard = ""; if (was) tell(); }

    static final class Biquad {
        float b0, b1, b2, a1, a2, z1, z2;
        static Biquad make(boolean low, double f, double fs) {
            Biquad q = new Biquad();
            double w = 2 * Math.PI * f / fs, c = Math.cos(w), al = Math.sin(w) / (2 * 0.707), a0 = 1 + al;
            if (low) { q.b0 = (float) ((1 - c) / 2 / a0); q.b1 = (float) ((1 - c) / a0); q.b2 = q.b0; }
            else { q.b0 = (float) ((1 + c) / 2 / a0); q.b1 = (float) (-(1 + c) / a0); q.b2 = q.b0; }
            q.a1 = (float) (-2 * c / a0); q.a2 = (float) ((1 - al) / a0);
            return q;
        }
        float p(float x) { float y = b0 * x + z1; z1 = b1 * x - a1 * y + z2; z2 = b2 * x - a2 * y; return y; }
    }

    static void decode(int g) {
        Biquad[][] hp = new Biquad[2][1], lp = new Biquad[2][1];
        float[][] echo = new float[2][1];
        int echoAt = 0, lastRate = 0, forced = -1;   // forced: the track that follows, so a track that ends goes straight into the next
        while (gen == g) {
            St s = playing();
            if (s == null || s.total <= 0) { status = "SIN SEÑAL"; sleep(300); continue; }
            long t = Math.floorMod(clock(), s.total), acc = 0;
            int idx = 0;
            for (int i = 0; i < s.tr.size(); i++) { if (t < acc + s.tr.get(i).ms) { idx = i; break; } acc += s.tr.get(i).ms; }
            long off = t - acc;
            if (forced >= 0 && forced < s.tr.size()) { idx = forced; off = 0; }
            forced = -1;
            String key = "r:" + s.id + "|" + idx;
            byte[] data;
            synchronized (FILES) { data = FILES.get(key); }
            if (data == null) { status = "DESCARGANDO"; want(key); sleep(150); continue; }
            if (gen != g) return;   // (0.74.2) another station was chosen meanwhile: its own thread says what plays, not this one
            status = "EN VIVO";
            String name = s.tr.get(idx).name;
            int dash = name.indexOf(" - ");
            artist = dash > 0 ? name.substring(0, dash) : s.name;
            title = dash > 0 ? name.substring(dash + 3) : name;
            trackIdx = idx;
            trackStart = clock() - off;
            forced = (idx + 1) % s.tr.size();
            want("r:" + s.id + "|" + forced);   // the next one comes while this plays
            cardAt = Util.getMillis();
            try {
                Bitstream bs = new Bitstream(new ByteArrayInputStream(data));
                Decoder dec = new Decoder();
                float skipped = 0;
                Header h;
                while (skipped < off && (h = bs.readFrame()) != null) { skipped += h.ms_per_frame(); bs.closeFrame(); }
                short[] buf = new short[0];
                int fill = 0, ch = 2, rate = 44100;
                while (gen == g && (h = bs.readFrame()) != null) {
                    SampleBuffer sb = (SampleBuffer) dec.decodeFrame(h, bs);
                    bs.closeFrame();
                    ch = sb.getChannelCount(); rate = sb.getSampleFrequency();
                    if (buf.length != 4608 * ch) { buf = new short[4608 * ch]; fill = 0; }
                    short[] src = sb.getBuffer();
                    int n = sb.getBufferLength();
                    for (int i = 0; i < n; i++) {
                        buf[fill++] = src[i];
                        if (fill == buf.length) {
                            if (rate != lastRate) { for (int c = 0; c < 2; c++) { hp[c][0] = Biquad.make(false, 260, rate); lp[c][0] = Biquad.make(true, 3400, rate); echo[c] = new float[rate]; } lastRate = rate; echoAt = 0; }
                            echoAt = push(g, buf, ch, rate, hp, lp, echo, echoAt);
                            fill = 0;
                        }
                    }
                }
            } catch (Exception e) { NetworkMod.LOG.warn("radio decode failed: {}", e.toString()); forced = -1; sleep(500); }
        }
    }

    /** Tunes one slice (radio band up to 80%, an echo by place) and hands it to the player. */
    static int push(int g, short[] in, int ch, int rate, Biquad[][] hp, Biquad[][] lp, float[][] echo, int at) {
        if (!on) return pushHeard(g, in, ch, rate, hp, lp, at);
        float wet = vol <= 80 ? 1 : Math.max(0, 1 - (vol - 80) / 10f);
        int e = env, delay = e == 2 ? (int) (0.23 * rate) : e == 1 ? (int) (0.09 * rate) : 0;
        float fb = e == 2 ? 0.5f : 0.25f, mix = e == 2 ? 0.38f : 0.2f;
        short[] out = new short[in.length];
        double sum = 0, sumLo = 0, sumHi = 0;
        int frames = in.length / ch;
        for (int f = 0; f < frames; f++) {
            for (int c = 0; c < ch; c++) {
                float x = in[f * ch + c] / 32768f, y = x;
                int k = Math.min(c, 1);
                if (wet > 0) { float r = lp[k][0].p(hp[k][0].p(x)) * 1.5f; y = x + (r - x) * wet; }
                if (delay > 0) {
                    float[] d = echo[k];
                    int ri = Math.floorMod(at - delay, d.length);
                    float dl = d[ri];
                    d[at % d.length] = y + dl * fb;
                    y += dl * mix;
                }
                sum += y * y;
                if (c == 0) { lowZ += (x - lowZ) * 0.02f; highZ += (x - highZ) * 0.45f; sumLo += lowZ * lowZ; sumHi += (x - highZ) * (x - highZ); }
                out[f * ch + c] = (short) Math.max(-32768, Math.min(32767, y * 32767));
            }
            at = (at + 1) % echo[0].length;
        }
        float rms = (float) Math.sqrt(sum / Math.max(1, in.length));
        try { while (gen == g && !Q.offer(new Chunk(out, ch, rate, Math.min(1, rms * 2.2f), (float) Math.min(1, Math.sqrt(sumLo / Math.max(1, frames)) * 5), (float) Math.min(1, Math.sqrt(sumHi / Math.max(1, frames)) * 9)), 100, TimeUnit.MILLISECONDS)) { } } catch (InterruptedException ignored) { }
        return at;
    }

    /** Someone else's radio: one small speaker over there. Mono (so it can come from where they are), the band of a cheap
     *  radio twice over, a little overdriven, with a hiss under it. */
    static int pushHeard(int g, short[] in, int ch, int rate, Biquad[][] hp, Biquad[][] lp, int at) {
        int frames = in.length / ch;
        short[] out = new short[frames];
        double sum = 0;
        java.util.concurrent.ThreadLocalRandom rnd = java.util.concurrent.ThreadLocalRandom.current();
        for (int f = 0; f < frames; f++) {
            float x = 0;
            for (int c = 0; c < ch; c++) x += in[f * ch + c] / 32768f;
            x /= ch;
            float y = lp[1][0].p(hp[1][0].p(lp[0][0].p(hp[0][0].p(x)))) * 2.4f;
            y = (float) (Math.tanh(y * 2.4) / Math.tanh(2.4)) * 0.8f + (float) (rnd.nextGaussian() * 0.012);
            sum += y * y;
            out[f] = (short) Math.max(-32768, Math.min(32767, y * 32767));
        }
        float rms = (float) Math.sqrt(sum / Math.max(1, frames));
        try { while (gen == g && !Q.offer(new Chunk(out, 1, rate, Math.min(1, rms * 2.2f), 0, 0), 100, TimeUnit.MILLISECONDS)) { } } catch (InterruptedException ignored) { }
        return at;
    }

    static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) { } }

    // ---------------------------------------------------------------- OpenAL, on the game's thread

    static int src;
    static final int NBUF = 10;
    static int[] bufs;
    static final java.util.ArrayDeque<Integer> free = new java.util.ArrayDeque<>();
    static volatile boolean flushAL, teardownSoon;
    static float shown;

    static void tick(Minecraft mc) {
        if (mc.level != null && mc.player != null) listen(mc);
        if (!on && heard.isEmpty()) { if (src != 0) teardown(); level *= 0.9f; bass *= 0.8f; treble *= 0.8f; return; }
        if (mc.level == null || mc.player == null) { if (src != 0) teardown(); return; }
        try {
            if (src == 0) {
                src = AL10.alGenSources();
                AL10.alSourcei(src, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
                AL10.alSource3f(src, AL10.AL_POSITION, 0, 0, 0);
                bufs = new int[NBUF];
                for (int i = 0; i < NBUF; i++) { bufs[i] = AL10.alGenBuffers(); free.add(bufs[i]); }
            }
            if (flushAL) {
                flushAL = false;
                AL10.alSourceStop(src);
                int q = AL10.alGetSourcei(src, AL10.AL_BUFFERS_QUEUED);
                while (q-- > 0) free.add(AL10.alSourceUnqueueBuffers(src));
            }
            int done = AL10.alGetSourcei(src, AL10.AL_BUFFERS_PROCESSED);
            while (done-- > 0) free.add(AL10.alSourceUnqueueBuffers(src));
            Chunk c;
            while (!free.isEmpty() && (c = Q.poll()) != null) {
                int b = free.poll();
                var sb = BufferUtils.createShortBuffer(c.pcm().length);
                sb.put(c.pcm()).flip();
                AL10.alBufferData(b, c.ch() == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16, sb, c.rate());
                AL10.alSourceQueueBuffers(src, b);
                shown = c.level(); shownBass = c.bass(); shownTreble = c.treble();
            }
            float v = vol / 100f, master = mc.options.getSoundSourceVolume(SoundSource.RECORDS);   // (the game's master volume already acts on everything that sounds)
            float gain = on ? v * v * (vol <= 80 ? 0.85f : 1f) * master : 0.7f * heardGain * master * others / 100f;   // someone else's: as loud as how near they are
            AL10.alSourcef(src, AL10.AL_GAIN, gain);
            if (on) { AL10.alSourcei(src, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE); AL10.alSource3f(src, AL10.AL_POSITION, 0, 0, 0); }
            else {   // from where that player is: left, right, behind (the distance is our own curve, so OpenAL only places it)
                AL10.alSourcei(src, AL10.AL_SOURCE_RELATIVE, AL10.AL_FALSE);
                AL10.alSourcef(src, AL10.AL_ROLLOFF_FACTOR, 0);
                AL10.alSource3f(src, AL10.AL_POSITION, (float) hx, (float) hy, (float) hz);
            }
            if (AL10.alGetSourcei(src, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING && AL10.alGetSourcei(src, AL10.AL_BUFFERS_QUEUED) > 0) AL10.alSourcePlay(src);
            level += (shown * Math.max(0.15f, v) - level) * 0.4f;
            bass += (shownBass * Math.max(0.3f, v) - bass) * 0.5f;
            treble += (shownTreble * Math.max(0.3f, v) - treble) * 0.5f;
            if (mc.player.tickCount % 20 == 0) env = place(mc);
        } catch (Throwable t) { NetworkMod.LOG.warn("radio audio failed: {}", t.toString()); on = false; teardown(); status = "SIN AUDIO"; }
    }

    static void teardown() {
        try {
            AL10.alSourceStop(src);
            AL10.alSourcei(src, AL10.AL_BUFFER, 0);
            AL10.alDeleteSources(src);
            if (bufs != null) for (int b : bufs) AL10.alDeleteBuffers(b);
        } catch (Throwable ignored) { }
        src = 0; bufs = null; free.clear();
    }

    /** Where you are, as sound sees it: 2 cave (no sky, low), 1 woods (leaves overhead), 0 open. */
    static int place(Minecraft mc) {
        var pos = mc.player.blockPosition();
        if (!mc.level.canSeeSky(pos) && pos.getY() < 58) return 2;
        for (int y = 2; y <= 9; y++) if (mc.level.getBlockState(pos.above(y)).is(net.minecraft.tags.BlockTags.LEAVES)) return 1;
        return 0;
    }

    // ---------------------------------------------------------------- the card at the top of the screen: grey, like a car radio's

    static boolean cardShown(long now) { return on && cardAt != 0 && !title.isEmpty() && now - cardAt >= 0 && now - cardAt <= 5200; }
    static void hud(GuiGraphics g, Minecraft mc, long now) {
        if (!on || mc.screen instanceof DeckScreen || cardAt == 0 || title.isEmpty()) return;
        long age = now - cardAt;
        if (age < 0 || age > 5200) return;
        float a = Math.min(1, age / 350f) * Math.min(1, (5200 - age) / 900f);
        int w = 230, h = 42, x = (g.guiWidth() - w) / 2, y = 10 - (int) ((1 - Math.min(1, age / 350f)) * 20);
        g.fill(x, y, x + w, y + h, Ui.alpha(0xFF0A0A0A, 0.85f * a));
        g.renderOutline(x, y, w, h, Ui.alpha(0xFFE8E8E8, 0.9f * a));
        var lg = LOGOS.get(current);
        int tx = x + 8;
        if (lg != null) { g.setColor(1, 1, 1, a); g.blit(lg[1], x + 5, y + 5, 0, 0, 32, 32, 32, 32); g.setColor(1, 1, 1, 1); tx = x + 44; }
        g.drawString(mc.font, ClientEvents.vt(title.toUpperCase()), tx, y + 9, Ui.alpha(0xFFFFFFFF, a), false);
        g.drawString(mc.font, ClientEvents.vt(artist.toUpperCase()), tx, y + 23, Ui.alpha(0xFF9A9A9A, a), false);
    }
}
