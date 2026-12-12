package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.io.ByteArrayInputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL10;

/**
 * Portable radios, your side: every radio on near you (in a hand or on the floor) plays its station from where it is.
 * One speaker per station: two radios on the same one are one sound (louder, never twice as loud: 1 - (1-a)(1-b)), and
 * different stations mix. Each sounds through what is between you (muffled behind walls) and with the place's echo.
 */
final class RadioSpeakers {
    private RadioSpeakers() { }

    record Src(double x, double y, double z, String station, float vol) { }
    static volatile List<Src> SRC = List.of();
    static long srcAt;

    static void sources(JsonObject o) {
        List<Src> l = new ArrayList<>();
        for (var e : NetClient.arr(o, "l")) { var a = e.getAsJsonArray(); l.add(new Src(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble(), a.get(3).getAsString(), a.size() > 4 ? a.get(4).getAsInt() / 100f : 1)); }
        SRC = l;
        srcAt = net.minecraft.Util.getMillis();
    }

    static final class Speaker {
        final String id;
        volatile boolean alive = true;
        final LinkedBlockingQueue<short[]> q = new LinkedBlockingQueue<>(32);
        volatile int rate = 44100;
        volatile float muffle, echo, delay = 60;
        int src;
        int[] bufs;
        final ArrayDeque<Integer> free = new ArrayDeque<>();
        float gain;
        Speaker(String id) {
            this.id = id;
            Thread t = new Thread(() -> decode(this), "network-radio-" + id);
            t.setDaemon(true);
            t.start();
        }
    }
    static final Map<String, Speaker> ON = new HashMap<>();

    static RadioClient.St station(String id) { for (RadioClient.St s : RadioClient.stations) if (s.id.equals(id)) return s; return null; }

    /** On the game's thread, every tick. */
    static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || net.minecraft.Util.getMillis() - srcAt > 3000) SRC = List.of();
        Map<String, float[]> want = new HashMap<>();   // station -> {gain, x, y, z, loudest}
        Vec3 ear = mc.player == null ? Vec3.ZERO : mc.player.getEyePosition();
        for (Src s : SRC) {
            if (station(s.station()) == null) continue;
            double d = ear.distanceTo(new Vec3(s.x(), s.y(), s.z()));
            float k = (float) Math.max(0, 1 - d / Radios.HEAR), g = k * k * s.vol * RadioClient.others / 100f;   // (its own volume, and how loud you chose to hear other people's)
            if (g <= 0) continue;
            float[] w = want.computeIfAbsent(s.station(), x -> new float[]{0, 0, 0, 0, 0});
            w[0] = 1 - (1 - w[0]) * (1 - g);   // more radios on it: louder, never twice
            if (g > w[4]) { w[1] = (float) s.x(); w[2] = (float) s.y(); w[3] = (float) s.z(); w[4] = g; }
        }
        for (var it = ON.entrySet().iterator(); it.hasNext(); ) {   // the ones no longer heard: off
            var en = it.next();
            if (!want.containsKey(en.getKey())) { en.getValue().alive = false; teardown(en.getValue()); it.remove(); }
        }
        if (mc.player == null) return;
        float master = mc.options.getSoundSourceVolume(SoundSource.RECORDS);
        boolean rays = mc.player.tickCount % 10 == 0;
        for (var en : want.entrySet()) {
            Speaker sp = ON.computeIfAbsent(en.getKey(), Speaker::new);
            float[] w = en.getValue();
            if (rays) { float[] r = SoundRays.at(mc.level, ear, new Vec3(w[1], w[2], w[3])); sp.muffle = r[0]; sp.echo = r[1]; sp.delay = r[2]; }
            try { feed(sp, w, master); } catch (Throwable t) { NetworkMod.LOG.warn("radio portátil: {}", t.toString()); }
        }
    }

    static void feed(Speaker sp, float[] w, float master) {
        if (sp.src == 0) {
            sp.src = AL10.alGenSources();
            AL10.alSourcei(sp.src, AL10.AL_SOURCE_RELATIVE, AL10.AL_FALSE);
            AL10.alSourcef(sp.src, AL10.AL_ROLLOFF_FACTOR, 0);   // (the distance is our own curve: OpenAL only places it)
            sp.bufs = new int[16];
            for (int i = 0; i < 16; i++) { sp.bufs[i] = AL10.alGenBuffers(); sp.free.add(sp.bufs[i]); }
        }
        int done = AL10.alGetSourcei(sp.src, AL10.AL_BUFFERS_PROCESSED);
        while (done-- > 0) sp.free.add(AL10.alSourceUnqueueBuffers(sp.src));
        short[] c;
        while (!sp.free.isEmpty() && (c = sp.q.poll()) != null) {
            int b = sp.free.poll();
            var sb = BufferUtils.createShortBuffer(c.length);
            sb.put(c).flip();
            AL10.alBufferData(b, AL10.AL_FORMAT_MONO16, sb, sp.rate);
            AL10.alSourceQueueBuffers(sp.src, b);
        }
        sp.gain += (w[0] - sp.gain) * 0.25f;
        AL10.alSourcef(sp.src, AL10.AL_GAIN, 0.9f * sp.gain * master);
        AL10.alSource3f(sp.src, AL10.AL_POSITION, w[1], w[2], w[3]);
        if (AL10.alGetSourcei(sp.src, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING && AL10.alGetSourcei(sp.src, AL10.AL_BUFFERS_QUEUED) > 0) AL10.alSourcePlay(sp.src);
    }

    static void teardown(Speaker sp) {
        try {
            if (sp.src != 0) { AL10.alSourceStop(sp.src); AL10.alSourcei(sp.src, AL10.AL_BUFFER, 0); AL10.alDeleteSources(sp.src); }
            if (sp.bufs != null) for (int b : sp.bufs) AL10.alDeleteBuffers(b);
        } catch (Throwable ignored) { }
        sp.src = 0; sp.bufs = null; sp.free.clear();
    }

    /** The station, in time with its clock, as a small radio's speaker sounds: mono, its band, a little overdriven; then the walls and the room. */
    static void decode(Speaker sp) {
        SoundRays.Fx fx = new SoundRays.Fx();
        RadioClient.Biquad hp = null, lp = null;
        int forced = -1;
        while (sp.alive) {
            RadioClient.St s = station(sp.id);
            if (s == null || s.total <= 0) { RadioClient.sleep(300); continue; }
            long t = Math.floorMod(RadioClient.clock(), s.total), acc = 0;
            int idx = 0;
            for (int i = 0; i < s.tr.size(); i++) { if (t < acc + s.tr.get(i).ms) { idx = i; break; } acc += s.tr.get(i).ms; }
            long off = t - acc;
            if (forced >= 0 && forced < s.tr.size()) { idx = forced; off = 0; }
            forced = -1;
            String key = "r:" + s.id + "|" + idx;
            byte[] data;
            synchronized (RadioClient.FILES) { data = RadioClient.FILES.get(key); }
            if (data == null) { RadioClient.want(key); RadioClient.sleep(150); continue; }
            forced = (idx + 1) % s.tr.size();
            RadioClient.want("r:" + s.id + "|" + forced);
            try {
                Bitstream bs = new Bitstream(new ByteArrayInputStream(data));
                Decoder dec = new Decoder();
                float skipped = 0;
                Header h;
                while (skipped < off && (h = bs.readFrame()) != null) { skipped += h.ms_per_frame(); bs.closeFrame(); }
                while (sp.alive && (h = bs.readFrame()) != null) {
                    SampleBuffer sb = (SampleBuffer) dec.decodeFrame(h, bs);
                    bs.closeFrame();
                    int ch = sb.getChannelCount(), rate = sb.getSampleFrequency(), n = sb.getBufferLength() / ch;
                    if (rate != sp.rate || hp == null) { sp.rate = rate; fx.rate = rate; hp = RadioClient.Biquad.make(false, 180, rate); lp = RadioClient.Biquad.make(true, 5200, rate); }
                    short[] in = sb.getBuffer();
                    float[] x = new float[n];
                    for (int f = 0; f < n; f++) {
                        float v = 0;
                        for (int c = 0; c < ch; c++) v += in[f * ch + c] / 32768f;
                        x[f] = (float) Math.tanh(lp.p(hp.p(v / ch)) * 1.6f) * 0.85f;
                    }
                    fx.run(x, sp.muffle, sp.echo, sp.delay);
                    short[] out = new short[n];
                    for (int f = 0; f < n; f++) out[f] = (short) Math.max(-32768, Math.min(32767, x[f] * 32767));
                    while (sp.alive && !sp.q.offer(out, 100, TimeUnit.MILLISECONDS)) { }
                }
            } catch (Exception e) { NetworkMod.LOG.warn("radio portátil, decodificar: {}", e.toString()); forced = -1; RadioClient.sleep(500); }
        }
    }

    static void clear() { for (Speaker sp : ON.values()) { sp.alive = false; teardown(sp); } ON.clear(); SRC = List.of(); }
}
