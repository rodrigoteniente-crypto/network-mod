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
    static final int W = 640, H = 360, FPS = 24, PART = 30000;

    /** What a TV shows: its texture and when its last picture came. */
    static final class Scr { DynamicTexture tex; ResourceLocation rl; long at; int w, h; }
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

    static Scr screen(BlockPos pos) { Scr s = SCREENS.get(pos.asLong()); return s != null && Util.getMillis() - s.at < 4000 ? s : null; }
    static JsonObject liveAt(BlockPos pos) { for (JsonObject o : live) if (NetClient.i(o, "x", 0) == pos.getX() && NetClient.i(o, "y", 0) == pos.getY() && NetClient.i(o, "z", 0) == pos.getZ()) return o; return null; }

    /** A piece of someone's picture (main thread): when all its pieces are here, decoded aside and shown. */
    static void frame(NetworkMod.TvFrame f) {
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
    }

    static void msg(String kind, JsonObject o) {
        BlockPos pos = o == null ? null : new BlockPos(NetClient.i(o, "x", 0), NetClient.i(o, "y", 0), NetClient.i(o, "z", 0));
        switch (kind) {
            case "tvOpen" -> Minecraft.getInstance().setScreen(new TvScreen(pos));
            case "tvGo" -> go(pos, NetClient.b(o, "a"));
            case "tvEnd" -> { streaming = false; String why = NetClient.s(o, "why", ""); if (!why.isEmpty()) NetworkMod.toasts.add(new NetworkMod.Toast(0xFF00E5FF, "TELEVISIÓN", why)); }
            case "tvLive" -> { List<JsonObject> l = new ArrayList<>(); for (var e : NetClient.arr(o, "l")) l.add(e.getAsJsonObject()); live = l; }
            default -> { }
        }
    }

    /** TRANSMITIR: asked to the server; it answers tvGo. */
    static void start(BlockPos pos, int mon, boolean audio) {
        monitor = mon; wantAudio = audio;
        NetClient.send("tvStart", Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "a", audio && Tv.SVC));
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
        int frame = 0;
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
                    Minecraft.getInstance().execute(() -> show(pos.asLong(), px, W, H));
                    Thread.sleep(Math.max(5, 1000 / FPS - (System.currentTimeMillis() - t0)));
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
        // only what the PC plays with the game left out: never the game, nor the voices (they play inside it). Where Windows cannot, no sound at all.
        if (Wasapi.canExclude()) try { w0 = new Wasapi(true); } catch (Throwable t) { NetworkMod.LOG.warn("tele, sonido sin el juego: {}", t.toString()); }
        if (w0 == null) {
            Minecraft.getInstance().execute(() -> { soundOn = false; NetworkMod.toasts.add(new NetworkMod.Toast(0xFF00E5FF, "TELEVISIÓN", "Tu Windows no deja separar el sonido del juego: se comparte solo la imagen (hace falta Windows 11).")); });
            return;
        }
        Minecraft.getInstance().execute(() -> NetClient.send("tvSelf", Map.of("on", true)));   // the game is left out: you can hear your TV too
        TvFx fx = new TvFx();
        try (Wasapi w = w0) {
            enc = TvVoice.encoder();
            if (enc == null) throw new Exception("sin chat de voz");
            double step = w.rate / 48000.0, at = 0;
            float last = 0;
            short[] fr = new short[960];
            int n = 0;
            while (streaming && pos.equals(streamPos)) {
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
            g.fill(sw / 2 - w / 2, y, sw / 2 + w / 2, y + 13, 0xE6E11D3A);
            g.drawString(mc.font, ClientEvents.vt(t), sw / 2 - w / 2 + 7, y + 3, 0xFFFFFFFF, false);
            y += 16;
        }
        if ("RodSquare_".equalsIgnoreCase(mc.player.getGameProfile().getName())) for (JsonObject o : live) {
            String t = "EN VIVO · " + NetClient.s(o, "n", "?") + " · " + NetClient.i(o, "x", 0) + ", " + NetClient.i(o, "z", 0) + (NetClient.b(o, "a") ? " · CON SONIDO" : "");
            int w = mc.font.width(ClientEvents.vt(t)) + 10;
            g.fill(sw / 2 - w / 2, y, sw / 2 + w / 2, y + 11, 0xC0080808);
            g.fill(sw / 2 - w / 2, y, sw / 2 - w / 2 + 2, y + 11, 0xFFE11D3A);
            g.drawString(mc.font, ClientEvents.vt(t), sw / 2 - w / 2 + 6, y + 2, 0xFFF2F4F4, false);
            y += 13;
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
            double cx = NetClient.i(o, "x", 0) + 0.5, cy = NetClient.i(o, "y", 0) + 0.06, cz = NetClient.i(o, "z", 0) + 0.5;
            if (cam.distanceToSqr(cx, cy, cz) > 96 * 96) continue;
            float r = (float) Tv.HEAR, w = 0.16f;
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
        buf.endBatch(net.minecraft.client.renderer.RenderType.lightning());
        ps.popPose();
    }

    @SubscribeEvent
    static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        streaming = false;
        live = List.of();
        ASM.clear();
        var tm = Minecraft.getInstance().getTextureManager();
        for (Scr s : SCREENS.values()) tm.release(s.rl);
        SCREENS.clear();
    }

    /** For the test pictures: bars of colour on a TV, as if someone were showing them. */
    static void testPattern(BlockPos pos) {
        int[] px = new int[W * H];
        int[] bars = {0xFFF2F2F2, 0xFFFFD23F, 0xFF00E5FF, 0xFF53FC18, 0xFF9B4DFF, 0xFFE11D3A, 0xFF2F7BFF};
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) px[y * W + x] = y < H * 2 / 3 ? bars[x * bars.length / W] : (x / 40 + y / 40) % 2 == 0 ? 0xFF141414 : 0xFF2A2A2A;
        for (int y = 150; y < 210; y++) for (int x = 290; x < 350; x++) px[y * W + x] = (x < 300 || x >= 340 || y < 160 || y >= 200) ? 0xFFF2F2F2 : (x >= 312 && x < 328 && y >= 172 && y < 188) ? 0xFFE11D3A : 0xFF050505;
        show(pos.asLong(), px, W, H);
    }
}
