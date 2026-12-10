package com.rodsquare.network;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Televisions, your side: the pictures that reach you put together and shown on their TV; and when you show yours,
 * a monitor grabbed 8 times a second (360p JPEG) and what your PC plays (through the voice chat), sent to the server.
 */
@EventBusSubscriber(modid = "network", value = Dist.CLIENT)
public final class TvClient {
    static final int W = 640, H = 360, PART = 30000;
    /** The small copy for the screens down the ways (0.69): this size, about 6 a second. */
    static final int TW = 256, TH = 144;
    /** Pictures a second, as the server says (the staff choose it); and what the next ones start with. */
    static volatile int fps = 24;
    static int fpsDef = 24;
    /** The staff's settings: next pictures a second, sound and picture distance, transmissions at once, TVs each. */
    static int[] cfg = Tv.CFG_DEF.clone();
    /** A TV and the others showing the same (its owner's near it). */
    static List<BlockPos> at(JsonObject o) {
        List<BlockPos> l = new ArrayList<>();
        l.add(new BlockPos(NetClient.i(o, "x", 0), NetClient.i(o, "y", 0), NetClient.i(o, "z", 0)));
        for (var e : NetClient.arr(o, "m")) { var a = e.getAsJsonArray(); l.add(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt())); }
        return l;
    }
    /** Your transmission's title (what you are watching), kept for the next time. */
    static String title = "";
    /** AISLAR SONIDO: what you share is heard only from Minecraft (the other programs muted on your PC while you show). */
    static volatile boolean isolate;
    /** MANDAR A LA TELE: the program (by its process) sent to the virtual cable while you show; 0 none. */
    static volatile int sendPid;
    /** MODO JUEGO for yours: 0 off, else how many play (2-4). */
    static volatile int game;
    static volatile String sendName = "";

    /** What a TV shows: its texture and when its last picture came. */
    static final class Scr { DynamicTexture tex; ResourceLocation rl; long at; int w, h, avg = 0xFFFFFF; }
    static final Map<Long, Scr> SCREENS = new HashMap<>();
    static final class Asm { int frame = Integer.MIN_VALUE; byte[][] parts = new byte[0][]; int got; }
    static final Map<Long, Asm> ASM = new HashMap<>();
    static final ExecutorService DECODE = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "network-tele"); t.setDaemon(true); return t; });
    static final AtomicInteger pending = new AtomicInteger();
    /** The TVs on now: {x, y, z, n (who), a (sound), d (dimension)}. */
    static List<JsonObject> live = List.of();

    /** Yours: on, where, which monitor, with sound. */
    static volatile boolean streaming, soundOn;
    static volatile BlockPos streamPos;
    static int monitor;
    static boolean wantAudio = true;

    static Scr screen(BlockPos pos) {
        Scr s = SCREENS.get(pos.asLong());
        if (s == null) { JsonObject o = liveAt(pos); if (o != null) s = SCREENS.get(BlockPos.asLong(NetClient.i(o, "x", 0), NetClient.i(o, "y", 0), NetClient.i(o, "z", 0))); }   // (another of its TVs: the same picture)
        return s != null && Util.getMillis() - s.at < 4000 ? s : null;
    }
    /** For the screens down the ways: a live's whole picture when it is here (yours, or you are near its TV), else its small copy; null when neither is fresh. */
    static Scr hall(BlockPos pos) {
        Scr s = screen(pos);
        if (s != null) return s;
        Scr t = SCREENS.get(~pos.asLong());
        return t != null && Util.getMillis() - t.at < 4000 ? t : null;
    }

    /** The small copy: every 4 pixels of the picture made one, 2.5 times smaller each way. */
    static int[] small(int[] px) {
        int[] o = new int[TW * TH];
        for (int y = 0; y < TH; y++) for (int x = 0; x < TW; x++) {
            int sx = x * W / TW, sy = y * H / TH, r = 0, g = 0, b = 0;
            for (int k = 0; k < 4; k++) { int c = px[Math.min(H - 1, sy + (k >> 1)) * W + Math.min(W - 1, sx + (k & 1))]; r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; }
            o[y * TW + x] = (r / 4) << 16 | (g / 4) << 8 | b / 4;
        }
        return o;
    }

    static JsonObject liveAt(BlockPos pos) { for (JsonObject o : live) if (at(o).contains(pos)) return o; return null; }

    /** A piece of someone's picture (main thread): when all its pieces are here, decoded aside and shown. */
    static void frame(NetworkMod.TvFrame f) {
        if (f.frame() < 0) { frame(new NetworkMod.TvFrame(~f.pos(), -f.frame() - 1, f.part(), f.parts(), f.data())); return; }   // a small copy: kept apart, under its own key
        Asm a = ASM.computeIfAbsent(f.pos(), k -> new Asm());
        if (f.frame() != a.frame) {
            if (a.frame != Integer.MIN_VALUE && f.frame() - a.frame < 0 && a.frame - f.frame() < 1000) return;   // an older one, late
            a.frame = f.frame(); a.parts = new byte[Math.max(1, Math.min(64, f.parts()))][]; a.got = 0;
        }
        if (f.part() < 0 || f.part() >= a.parts.length || a.parts[f.part()] != null) return;
        a.parts[f.part()] = f.data();
        if (++a.got < a.parts.length) return;
        int n = 0;
        for (byte[] b : a.parts) n += b.length;
        byte[] all = new byte[n];
        int o = 0;
        for (byte[] b : a.parts) { System.arraycopy(b, 0, all, o, b.length); o += b.length; }
        a.parts = new byte[0][];
        if (pending.get() > 2) return;   // falling behind: this one is skipped
        pending.incrementAndGet();
        long key = f.pos();
        DECODE.execute(() -> {
            try {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(all));
                if (img != null) { int w = img.getWidth(), h = img.getHeight(); int[] px = img.getRGB(0, 0, w, h, null, 0, w); Minecraft.getInstance().execute(() -> show(key, px, w, h)); }
            } catch (Exception ignored) {
            } finally { pending.decrementAndGet(); }
        });
    }

    /** A picture onto its TV's texture (render thread). px: ARGB (the alpha is not looked at). */
    static void show(long key, int[] px, int w, int h) {
        Scr s = SCREENS.get(key);
        var tm = Minecraft.getInstance().getTextureManager();
        if (s == null || s.w != w || s.h != h) {
            if (s != null) tm.release(s.rl);
            s = new Scr();
            s.w = w; s.h = h;
            s.tex = new DynamicTexture(new NativeImage(w, h, false));
            s.rl = ResourceLocation.fromNamespaceAndPath("network", "tele/" + Long.toHexString(key));
            tm.register(s.rl, s.tex);
            SCREENS.put(key, s);
        }
        NativeImage im = s.tex.getPixels();
        if (im == null) return;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int c = px[y * w + x]; im.setPixelRGBA(x, y, 0xFF000000 | (c & 0xFF) << 16 | (c & 0xFF00) | (c >> 16 & 0xFF)); }
        s.tex.upload();
        s.at = Util.getMillis();
        long r = 0, g = 0, b = 0;   // its colour (8 by 8 points), brightened keeping the hue: what it throws on the corridor
        for (int gy = 0; gy < 8; gy++) for (int gx = 0; gx < 8; gx++) { int c = px[Math.min(h - 1, gy * h / 8 + h / 16) * w + Math.min(w - 1, gx * w / 8 + w / 16)]; r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; }
        int rr = (int) (r / 64), gg = (int) (g / 64), bb = (int) (b / 64), mx = Math.max(1, Math.max(rr, Math.max(gg, bb)));
        float up = Math.min(2.2f, 200f / mx);
        s.avg = Math.min(255, Math.round(rr * up)) << 16 | Math.min(255, Math.round(gg * up)) << 8 | Math.min(255, Math.round(bb * up));
    }

    static void msg(String kind, JsonObject o) {
        BlockPos pos = o == null ? null : new BlockPos(NetClient.i(o, "x", 0), NetClient.i(o, "y", 0), NetClient.i(o, "z", 0));
        switch (kind) {
            case "tvOpen" -> Minecraft.getInstance().setScreen(new TvScreen(pos));
            case "tvGo" -> { fps = Math.max(1, NetClient.i(o, "f", 24)); go(pos, NetClient.b(o, "a")); }
            case "tvFps" -> fps = Math.max(1, NetClient.i(o, "f", 24));
            case "tvSeat" -> Minecraft.getInstance().setScreen(new TvPlayScreen(pos, NetClient.i(o, "seat", 2)));
            case "tvUnseat" -> { if (Minecraft.getInstance().screen instanceof TvPlayScreen) Minecraft.getInstance().setScreen(null); }
            case "tvHouse" -> TvLiveScreen.house(o);
            case "tvEnd" -> { TvPadIn.release(); streaming = false; String why = NetClient.s(o, "why", ""); if (!why.isEmpty()) NetworkMod.toasts.add(new NetworkMod.Toast(0xFF00E5FF, "TELEVISIÓN", why)); }
            case "tvLive" -> { List<JsonObject> l = new ArrayList<>(); for (var e : NetClient.arr(o, "l")) { JsonObject j = e.getAsJsonObject(); j.addProperty("got", Util.getMillis()); l.add(j); } live = l; fpsDef = NetClient.i(o, "fd", 24); var c = NetClient.arr(o, "cfg"); if (c.size() == cfg.length) for (int i = 0; i < cfg.length; i++) cfg[i] = c.get(i).getAsInt(); }
            default -> { }
        }
    }

    /** TRANSMITIR: asked to the server; it answers tvGo. */
    static void start(BlockPos pos, int mon, boolean audio) {
        monitor = mon; wantAudio = audio;
        NetClient.send("tvStart", Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "a", audio && Tv.SVC, "t", title, "g", game));
    }
    static void stop() { streaming = false; NetClient.send("tvStop", Map.of()); }

    static void go(BlockPos pos, boolean audioOk) {
        if (!com.sun.jna.Platform.isWindows()) { stop(); NetworkMod.toasts.add(new NetworkMod.Toast(0xFF00E5FF, "TELEVISIÓN", "Compartir la pantalla funciona en Windows.")); return; }
        streaming = true; streamPos = pos; soundOn = audioOk && wantAudio;
        Thread v = new Thread(TvClient::videoLoop, "network-tele-imagen");
        v.setDaemon(true); v.start();
        if (soundOn) { Thread a = new Thread(TvClient::audioLoop, "network-tele-sonido"); a.setDaemon(true); a.start(); }
    }

    static byte[] jpeg(int[] px, int w, int h, float q) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        img.getRaster().setDataElements(0, 0, w, h, px);
        ImageWriter wr = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam pa = wr.getDefaultWriteParam();
        pa.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        pa.setCompressionQuality(q);
        ByteArrayOutputStream bo = new ByteArrayOutputStream(48_000);
        try (MemoryCacheImageOutputStream io = new MemoryCacheImageOutputStream(bo)) { wr.setOutput(io); wr.write(null, new IIOImage(img, null, null), pa); }
        finally { wr.dispose(); }
        return bo.toByteArray();
    }

    /** Your monitor, 8 times a second: to the server in pieces, and onto your own TV straight. */
    static void videoLoop() {
        BlockPos pos = streamPos;
        int frame = 0, copies = 0;
        try {
            List<Gdi.Mon> ms = Gdi.monitors();
            if (ms.isEmpty()) throw new Exception("sin monitores");
            Gdi.Mon m = ms.get(Math.max(0, Math.min(ms.size() - 1, monitor)));
            try (Gdi.Grab g = new Gdi.Grab(m, W, H)) {
                while (streaming && pos.equals(streamPos)) {
                    long t0 = System.currentTimeMillis();
                    int[] px = g.grab();
                    byte[] jpg = jpeg(px, W, H, 0.6f);
                    int parts = (jpg.length + PART - 1) / PART, id = frame++;
                    for (int i = 0; i < parts; i++) {
                        byte[] b = java.util.Arrays.copyOfRange(jpg, i * PART, Math.min(jpg.length, (i + 1) * PART));
                        int pi = i;
                        Minecraft.getInstance().execute(() -> { if (streaming && Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(new NetworkMod.TvFrame(pos.asLong(), id, pi, parts, b)); });
                    }
                    if (id % Math.max(1, Math.round(fps / 6f)) == 0) {   // and the small copy, about 6 a second, for the screens down the ways
                        byte[] sj = jpeg(small(px), TW, TH, 0.55f);
                        int sid = -(1 + copies++);
                        if (sj.length < PART) Minecraft.getInstance().execute(() -> { if (streaming && Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(new NetworkMod.TvFrame(pos.asLong(), sid, 0, 1, sj)); });
                    }
                    Minecraft.getInstance().execute(() -> show(pos.asLong(), px, W, H));
                    Thread.sleep(Math.max(5, 1000 / fps - (System.currentTimeMillis() - t0)));
                }
            }
        } catch (Throwable t) {
            NetworkMod.LOG.warn("tele, imagen: {}", t.toString());
            Minecraft.getInstance().execute(() -> { if (streaming) { stop(); NetworkMod.toasts.add(new NetworkMod.Toast(0xFF00E5FF, "TELEVISIÓN", "No se pudo tomar la pantalla.")); } });
        }
    }

    /** What your PC plays: mono, 48 kHz, 20 ms at a time, Opus through the voice chat's encoder, to the server. */
    static void audioLoop() {
        BlockPos pos = streamPos;
        Object enc = null;
        Wasapi w0 = null;
        // Windows 11: what the PC plays with the game left out (not the game, not the voices). Windows 10 cannot: all it plays.
        if (Wasapi.canExclude()) try { w0 = new Wasapi(true); } catch (Throwable t) { NetworkMod.LOG.warn("tele, sonido sin el juego: {}", t.toString()); }
        boolean apart = w0 != null;   // Windows 11: the game left out (you hear your TV too); Windows 10: all the PC plays (you do not: it would come round again)
        Minecraft.getInstance().execute(() -> NetClient.send("tvSelf", Map.of("on", apart)));
        TvFx fx = new TvFx();
        try (Wasapi w = w0 != null ? w0 : new Wasapi(false)) {
            enc = TvVoice.encoder();
            if (enc == null) throw new Exception("sin chat de voz");
            double step = w.rate / 48000.0, at = 0;
            float last = 0;
            short[] fr = new short[960];
            int n = 0;
            long isoAt = 0;
            boolean iso = false;
            int routed = 0;
            if (apart && sendPid > 0) {   // that program to the cable: out of your speakers, still taken for the TV
                String cab = Wasapi.cable();
                String nm = sendName;
                if (cab == null) Minecraft.getInstance().execute(() -> NetworkMod.toasts.add(new NetworkMod.Toast(0xFF00E5FF, "TELEVISIÓN", "Para MANDAR A LA TELE hace falta un cable de audio virtual (por ejemplo VB-CABLE).")));
                else if (Wasapi.route(sendPid, cab)) routed = sendPid;
                else Minecraft.getInstance().execute(() -> NetworkMod.toasts.add(new NetworkMod.Toast(0xFF00E5FF, "TELEVISIÓN", "Windows no dejó mover " + nm + ": ponelo en el cable desde el mezclador de volumen.")));
            }
            try {
            while (streaming && pos.equals(streamPos)) {
                long nowIso = System.currentTimeMillis();
                if (apart && (isolate != iso || isolate && nowIso - isoAt > 3000)) { iso = isolate; isoAt = nowIso; Wasapi.isolate(iso); }   // (again every few seconds: a program opened meanwhile is muted too)
                float[] in = w.read();
                if (in.length == 0) { w.idle(); continue; }
                while (at <= in.length - 1) {   // to 48 kHz, in a straight line between samples
                    int i = (int) Math.floor(at);
                    double f = at - i;
                    float a = i < 0 ? last : in[i], b = in[Math.min(in.length - 1, i + 1)];
                    float v = fx.run((float) (a + (b - a) * f) * TvFx.gain) * 0.85f;   // (as from a TV in a room)
                    fr[n++] = (short) Math.round(Math.max(-1, Math.min(1, v)) * 32767);
                    if (n == fr.length) {
                        byte[] op = TvVoice.encode(enc, fr.clone());
                        n = 0;
                        Minecraft.getInstance().execute(() -> { if (streaming && Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(new NetworkMod.TvAudio(pos.asLong(), op)); });
                    }
                    at += step;
                }
                at -= in.length;
                last = in[in.length - 1];
            }
            } finally { if (iso) Wasapi.isolate(false); if (routed > 0) Wasapi.route(routed, null); }   // their sound back as you stop
        } catch (Throwable t) {
            NetworkMod.LOG.warn("tele, sonido: {}", t.toString());
            Minecraft.getInstance().execute(() -> { soundOn = false; NetworkMod.toasts.add(new NetworkMod.Toast(0xFF00E5FF, "TELEVISIÓN", "El sonido no se pudo compartir: sigue solo la imagen.")); });
        } finally { if (enc != null) try { TvVoice.close(enc); } catch (Throwable ignored) { } }
    }

    /** EN VIVO: yours (so you always know your screen is being seen), and every TV on for the server's owner. */
    static void hud(GuiGraphics g) {   // (a layer of its own over the HUD: TvRenderer.Hook)
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null) return;
        int sw = g.guiWidth(), y = 4;
        if (streaming) {
            String t = (Util.getMillis() / 600 % 2 == 0 ? "● " : "  ") + "EN VIVO · LOS DE CERCA VEN TU PANTALLA" + (soundOn ? " Y ESCUCHAN TU PC" : "");
            int w = mc.font.width(ClientEvents.vt(t)) + 14;
            g.fill(sw / 2 - w / 2, y, sw / 2 + w / 2, y + 13, 0xE6E00000);
            g.drawString(mc.font, ClientEvents.vt(t), sw / 2 - w / 2 + 7, y + 3, 0xFFFFFFFF, false);
            y += 16;
        }
        if (!live.isEmpty() && (mc.player.hasPermissions(2) || "RodSquare_".equalsIgnoreCase(mc.player.getGameProfile().getName()))) {   // the staff: how many, no more (who and what: TVS EN VIVO)
            String t = "OP · ● EN VIVO · " + live.size() + (live.size() == 1 ? " TRANSMITIENDO" : " TRANSMITIENDO");
            int w = mc.font.width(ClientEvents.vt(t)) + 10;
            g.fill(sw / 2 - w / 2, y, sw / 2 + w / 2, y + 11, 0xC0080808);
            g.fill(sw / 2 - w / 2, y, sw / 2 - w / 2 + 2, y + 11, 0xFFE00000);
            g.drawString(mc.font, ClientEvents.vt(t), sw / 2 - w / 2 + 6, y + 2, 0xFFF2F4F4, false);
        }
    }

    /** How far a TV is heard: a red ring on the ground round it, marching, while it is on with sound. */
    @SubscribeEvent
    static void ring(net.neoforged.neoforge.client.event.RenderLevelStageEvent e) {
        if (e.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || live.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        String dim = mc.level.dimension().location().toString();
        var cam = e.getCamera().getPosition();
        var ps = e.getPoseStack();
        var buf = mc.renderBuffers().bufferSource();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        org.joml.Matrix4f m = ps.last().pose();
        var vc = buf.getBuffer(net.minecraft.client.renderer.RenderType.lightning());
        int march = (int) (Util.getMillis() / 120);
        for (JsonObject o : live) {
            if (!NetClient.b(o, "a") || !dim.equals(NetClient.s(o, "d", ""))) continue;
            for (BlockPos tb : at(o)) {
            double cx = tb.getX() + 0.5, cy = tb.getY() + 0.06, cz = tb.getZ() + 0.5;
            if (cam.distanceToSqr(cx, cy, cz) > 96 * 96) continue;
            float r = cfg[1], w = 0.16f;
            int n = 192;
            for (int k = 0; k < n; k++) {
                if (((k + march) & 3) >= 2) continue;
                double a0 = k * 2 * Math.PI / n, a1 = (k + 1) * 2 * Math.PI / n;
                float[] p = {(float) (cx + Math.cos(a0) * (r - w)), (float) (cz + Math.sin(a0) * (r - w)), (float) (cx + Math.cos(a1) * (r - w)), (float) (cz + Math.sin(a1) * (r - w)),
                    (float) (cx + Math.cos(a1) * (r + w)), (float) (cz + Math.sin(a1) * (r + w)), (float) (cx + Math.cos(a0) * (r + w)), (float) (cz + Math.sin(a0) * (r + w))};
                float y = (float) cy;
                for (int q = 0; q < 4; q++) vc.addVertex(m, p[q * 2], y, p[q * 2 + 1]).setColor(0.88f, 0.11f, 0.23f, 0.55f);
                for (int q = 3; q >= 0; q--) vc.addVertex(m, p[q * 2], y, p[q * 2 + 1]).setColor(0.88f, 0.11f, 0.23f, 0.55f);
            }
        }
        }
        buf.endBatch(net.minecraft.client.renderer.RenderType.lightning());
        sign(ps, buf, cam, dim);
        ps.popPose();
    }

    static final java.util.Map<Long, long[]> ROOF = new java.util.HashMap<>();
    /** The top of the house around the TV (highest block within 8 of it, at most 48 up), looked again every 2 s. */
    static int roof(int x, int y, int z, long now) {
        long[] c = ROOF.computeIfAbsent(BlockPos.asLong(x, y, z), k -> new long[]{y + 3, 0});
        if (now - c[1] > 2000) {
            var l = Minecraft.getInstance().level;
            int top = y + 3;
            for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++)
                top = Math.max(top, Math.min(y + 48, l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x + dx, z + dz)));
            c[0] = top; c[1] = now;
        }
        return (int) c[0];
    }

    /** MODO JUEGO: over the house, a big sign turning and going up and down, "1/4 JUGADORES", lit by a beam from below. */
    static void sign(com.mojang.blaze3d.vertex.PoseStack ps, net.minecraft.client.renderer.MultiBufferSource.BufferSource buf, net.minecraft.world.phys.Vec3 cam, String dim) {
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        for (JsonObject o : live) {
            int n = NetClient.i(o, "g", 0);
            if (n < 2 || !dim.equals(NetClient.s(o, "d", ""))) continue;
            double x = NetClient.i(o, "x", 0) + 0.5, y0 = NetClient.i(o, "y", 0), z = NetClient.i(o, "z", 0) + 0.5;
            if (cam.distanceToSqr(x, y0, z) > 160 * 160) continue;
            int in = 1;
            for (var e : NetClient.arr(o, "seats")) if (!e.getAsString().isEmpty()) in++;
            int roof = roof(NetClient.i(o, "x", 0), (int) y0, NetClient.i(o, "z", 0), now);
            float bob = (float) Math.sin(now / 900.0) * 0.6f, y = roof + 12 + bob;
            org.joml.Matrix4f m = ps.last().pose();
            var vc = buf.getBuffer(net.minecraft.client.renderer.RenderType.lightning());
            for (int k = 0; k < 2; k++) {   // the beam: two crossed sheets, bright at the bottom, fading up to the sign
                float a = (float) (now / 2000.0 + k * Math.PI / 2), cx = (float) Math.cos(a) * 0.9f, cz = (float) Math.sin(a) * 0.9f;
                float yb = roof + 1, yt = y - 1.3f;
                vc.addVertex(m, (float) x - cx, yb, (float) z - cz).setColor(1f, 0.15f, 0.25f, 0.55f);
                vc.addVertex(m, (float) x + cx, yb, (float) z + cz).setColor(1f, 0.15f, 0.25f, 0.55f);
                vc.addVertex(m, (float) x + cx * 1.8f, yt, (float) z + cz * 1.8f).setColor(1f, 0.15f, 0.25f, 0f);
                vc.addVertex(m, (float) x - cx * 1.8f, yt, (float) z - cz * 1.8f).setColor(1f, 0.15f, 0.25f, 0f);
                vc.addVertex(m, (float) x - cx * 1.8f, yt, (float) z - cz * 1.8f).setColor(1f, 0.15f, 0.25f, 0f);
                vc.addVertex(m, (float) x + cx * 1.8f, yt, (float) z + cz * 1.8f).setColor(1f, 0.15f, 0.25f, 0f);
                vc.addVertex(m, (float) x + cx, yb, (float) z + cz).setColor(1f, 0.15f, 0.25f, 0.55f);
                vc.addVertex(m, (float) x - cx, yb, (float) z - cz).setColor(1f, 0.15f, 0.25f, 0.55f);
            }
            for (int k = 0; k < 6; k++) {   // sparks of light going up it
                float t = ((now / 1400f) + k / 6f) % 1f, sy = roof + 1 + t * (y - 2.3f - roof), s = 0.08f;
                float ang = k * 1.7f, sx = (float) x + (float) Math.cos(ang) * 0.5f, sz = (float) z + (float) Math.sin(ang) * 0.5f;
                for (int w = 0; w < 2; w++) {
                    float ex = w == 0 ? s : 0, ez = w == 0 ? 0 : s;
                    vc.addVertex(m, sx - ex, sy, sz - ez).setColor(1f, 1f, 1f, 0.9f * (1 - t)); vc.addVertex(m, sx + ex, sy, sz + ez).setColor(1f, 1f, 1f, 0.9f * (1 - t));
                    vc.addVertex(m, sx + ex, sy + 0.5f, sz + ez).setColor(1f, 1f, 1f, 0); vc.addVertex(m, sx - ex, sy + 0.5f, sz - ez).setColor(1f, 1f, 1f, 0);
                    vc.addVertex(m, sx - ex, sy + 0.5f, sz - ez).setColor(1f, 1f, 1f, 0); vc.addVertex(m, sx + ex, sy + 0.5f, sz + ez).setColor(1f, 1f, 1f, 0);
                    vc.addVertex(m, sx + ex, sy, sz + ez).setColor(1f, 1f, 1f, 0.9f * (1 - t)); vc.addVertex(m, sx - ex, sy, sz - ez).setColor(1f, 1f, 1f, 0.9f * (1 - t));
                }
            }
            buf.endBatch(net.minecraft.client.renderer.RenderType.lightning());
            ps.pushPose();   // the sign: a dark panel with a red edge, turning, its words on both sides
            ps.translate(x, y, z);
            ps.mulPose(com.mojang.math.Axis.YP.rotation(now / 2500f));
            var pv = buf.getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(Uniform.WHITE));
            Uniform.white();
            TvRenderer.box(pv, ps.last(), -3.6f, -1.25f, -0.08f, 3.6f, 1.25f, 0.08f, 0xFFE00000, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
            TvRenderer.box(pv, ps.last(), -3.45f, -1.1f, -0.1f, 3.45f, 1.1f, 0.1f, 0xFF0A0A0C, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
            buf.endBatch();
            var font = mc.font;
            String big = in + "/" + n + " JUGADORES", small = in < n ? "TOCÁ LA TELE PARA JUGAR" : "COMPLETO";
            for (int side = 0; side < 2; side++) {
                ps.pushPose();
                ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(side * 180));
                ps.translate(0, 0, 0.105f);
                ps.pushPose();
                ps.scale(0.09f, -0.09f, 0.09f);
                font.drawInBatch(ClientEvents.vt(big), -font.width(ClientEvents.vt(big)) / 2f, -9, 0xFFFFFFFF, false, ps.last().pose(), buf, net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
                ps.popPose();
                ps.pushPose();
                ps.scale(0.04f, -0.04f, 0.04f);
                font.drawInBatch(ClientEvents.vt(small), -font.width(ClientEvents.vt(small)) / 2f, 9, 0xFFE00000, false, ps.last().pose(), buf, net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
                ps.popPose();
                ps.popPose();
            }
            buf.endBatch();
            ps.popPose();
        }
    }

    /** A click anywhere on a TV (its screen is three blocks wide, its block one): the server says whose it is, or opens its menu to its owner. */
    @SubscribeEvent
    static void click(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered e) {
        if (!e.isUseItem()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null) return;
        BlockPos hit = tvAt(mc);
        if (hit == null) return;
        e.setCanceled(true);
        e.setSwingHand(false);
        NetClient.send("tvUse", Map.of("x", hit.getX(), "y", hit.getY(), "z", hit.getZ()));
    }

    /** The TV you look at, if one is nearer than what else you look at. Its shape: the screen with its frame, the neck and the foot (the same each way it faces). */
    static BlockPos tvAt(Minecraft mc) {
        var eye = mc.player.getEyePosition();
        var dir = mc.player.getViewVector(1);
        double reach = mc.player.blockInteractionRange(), best = mc.hitResult != null && mc.hitResult.getType() != net.minecraft.world.phys.HitResult.Type.MISS ? Math.min(reach, mc.hitResult.getLocation().distanceTo(eye) + 0.05) : reach;
        BlockPos out = null;
        int cx = mc.player.blockPosition().getX() >> 4, cz = mc.player.blockPosition().getZ() >> 4;
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            if (!mc.level.hasChunk(cx + i, cz + j)) continue;
            for (var be : mc.level.getChunk(cx + i, cz + j).getBlockEntities().values()) {
                if (!(be instanceof TvBlockEntity)) continue;
                BlockPos p = be.getBlockPos();
                double yr = Math.toRadians(be.getBlockState().getValue(TvBlock.FACING).toYRot()), c = Math.cos(yr), s = Math.sin(yr);
                double ox = eye.x - (p.getX() + 0.5), oy = eye.y - p.getY(), oz = eye.z - (p.getZ() + 0.5);
                double lx = ox * c + oz * s, lz = -ox * s + oz * c, dx = dir.x * c + dir.z * s, dz = -dir.x * s + dir.z * c;   // into the TV's own frame (its box is the same either way round)
                double hx = TvRenderer.SW / 2 + TvRenderer.RIM, top = TvRenderer.Y0 + TvRenderer.SH + TvRenderer.RIM * 2;
                double t0 = 0, t1 = best;
                double[][] slab = {{lx, dx, -hx, hx}, {oy, dir.y, 0, top}, {lz, dz, -0.25, 0.25}};
                boolean in = true;
                for (double[] sl : slab) {
                    if (Math.abs(sl[1]) < 1e-9) { if (sl[0] < sl[2] || sl[0] > sl[3]) { in = false; break; } continue; }
                    double a = (sl[2] - sl[0]) / sl[1], b = (sl[3] - sl[0]) / sl[1];
                    t0 = Math.max(t0, Math.min(a, b)); t1 = Math.min(t1, Math.max(a, b));
                    if (t0 > t1) { in = false; break; }
                }
                if (in && t0 < best) { best = t0; out = p; }
            }
        }
        return out;
    }

    @SubscribeEvent
    static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        streaming = false;
        live = List.of();
        ASM.clear();
        RadioSpeakers.clear();
        var tm = Minecraft.getInstance().getTextureManager();
        for (Scr s : SCREENS.values()) tm.release(s.rl);
        SCREENS.clear();
    }

    /** For the test pictures: bars of colour on a TV, as if someone were showing them. */
    static void testPattern(BlockPos pos) {
        int[] px = new int[W * H];
        int[] bars = {0xFFF2F2F2, 0xFFFFD23F, 0xFF00E5FF, 0xFF53FC18, 0xFF9B4DFF, 0xFFE00000, 0xFF2F7BFF};
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) px[y * W + x] = y < H * 2 / 3 ? bars[x * bars.length / W] : (x / 40 + y / 40) % 2 == 0 ? 0xFF141414 : 0xFF2A2A2A;
        for (int y = 150; y < 210; y++) for (int x = 290; x < 350; x++) px[y * W + x] = (x < 300 || x >= 340 || y < 160 || y >= 200) ? 0xFFF2F2F2 : (x >= 312 && x < 328 && y >= 172 && y < 188) ? 0xFFE00000 : 0xFF050505;
        show(pos.asLong(), px, W, H);
    }
}
