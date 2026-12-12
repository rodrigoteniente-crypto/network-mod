package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * RADIO → ARMAR RADIOS (0.73), the owner's: a station is made here instead of by hand in the server's files. Drop MP3s
 * and a picture on the game's window: the songs go in a list (to order, to take out), the picture becomes the logo (cut
 * to a part of it, its background taken off). Nothing goes to the server until SUBIR RADIO / ACTUALIZAR RADIO.
 */
final class RadioMaker extends DeckScreen {
    static final class Song { String file, title; Path local; long size; }

    final long openedAt = Util.getMillis();
    /** A station is open on the right: `id` is its folder, or null for one not yet on the server. */
    boolean open;
    String id, name = "";
    final List<Song> songs = new ArrayList<>();
    final Set<String> gone = new HashSet<>();
    int listAt, songAt;
    long delAt;
    String said = "";
    long saidAt;
    boolean saidOk;

    // the logo being made: null while the server's own (if any) is untouched
    BufferedImage logo;
    final ArrayDeque<BufferedImage> undo = new ArrayDeque<>();
    int tool;   // 0 nothing, 1 cutting, 2 taking the background off by touching it
    double tol = 30;
    int[] cutA, cutB;
    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("network", "radio_maker_logo");
    static DynamicTexture tex;

    static final int LX = 16, LW = 134, MX = 160, MW = 240, RX = 412, RW = 172, PV = 140, PVX = RX + (RW - PV) / 2, PVY = 62, ROWS = 10, SROWS = 10;

    RadioMaker() { super(Component.literal("ARMAR RADIOS")); NetClient.send("radioGet", null); }
    @Override int tabIndex() { return RoomScreen.RADIO; }

    void rebuild() { rebuildWidgets(); }
    void say(String s, boolean ok) { said = s; saidOk = ok; saidAt = Util.getMillis(); }

    // ------------------------------------------------------------------ what is open

    void fresh() { open = true; id = null; name = ""; songs.clear(); gone.clear(); logo = null; undo.clear(); tool = 0; songAt = 0; delAt = 0; }

    void load(RadioClient.St s) {
        fresh();
        id = s.id; name = s.name;
        for (RadioClient.Tr t : s.tr) { Song g = new Song(); g.file = t.file; g.title = t.name; g.size = -1; songs.add(g); }
    }

    RadioClient.St station() { if (id != null) for (RadioClient.St s : RadioClient.stations) if (s.id.equals(id)) return s; return null; }

    /** The server's list changed (ours went up, most likely): what is open is read again, unless something is still to go. */
    void listed() {
        boolean dirty = logo != null || !gone.isEmpty() || songs.stream().anyMatch(g -> g.local != null);
        if (open && id != null && !busy() && !dirty) { RadioClient.St s = station(); if (s == null) open = false; else load(s); }   // (with something still to go up, it is left as you have it)
        rebuildWidgets();
    }

    // ------------------------------------------------------------------ the widgets

    @Override
    void build() {
        tabs(tabIndex());
        addRenderableWidget(new NButton(16, 304, 80, 16, ClientEvents.vt("◀ RADIO"), b -> { RoomScreen.tab = RoomScreen.RADIO; RoomScreen.warm = true; NetClient.send("roomPc", Map.of("quiet", 1)); }, false));
        addRenderableWidget(new NButton(LX, 276, LW, 18, ClientEvents.vt("+ NUEVA RADIO"), b -> { fresh(); rebuildWidgets(); }, false).accent(YELLOW));
        if (!open) return;
        EditBox nb = addRenderableWidget(new EditBox(font, MX, 64, MW, 14, Component.literal("nombre")));
        nb.setMaxLength(40); nb.setValue(name); nb.setHint(Component.literal("nombre de la radio")); nb.setResponder(v -> name = v);
        if (id == null && name.isEmpty()) setInitialFocus(nb);
        for (int r = 0; r < SROWS; r++) {
            int i = songAt + r, y = 86 + r * 17;
            if (i >= songs.size()) break;
            addRenderableWidget(new NButton(MX + MW - 50, y + 1, 15, 14, ClientEvents.vt("▲"), b -> move(i, -1), false));
            addRenderableWidget(new NButton(MX + MW - 33, y + 1, 15, 14, ClientEvents.vt("▼"), b -> move(i, 1), false));
            addRenderableWidget(new NButton(MX + MW - 16, y + 1, 16, 14, ClientEvents.vt("X"), b -> { Song g = songs.remove(i); if (g.local == null) gone.add(g.file); songAt = Math.max(0, Math.min(songAt, songs.size() - SROWS)); rebuildWidgets(); }, false).accent(RED));
        }
        addRenderableWidget(new NButton(MX, 262, 116, 16, ClientEvents.vt("+ AGREGAR MP3"), b -> { for (Path p : Pick.files("NETWORK · elegí las canciones", new String[]{"*.mp3"}, "Canciones (MP3)", true)) addSong(p); rebuildWidgets(); }, false).accent(YELLOW));
        addRenderableWidget(new NButton(RX, 208, 84, 16, ClientEvents.vt("ELEGIR LOGO"), b -> { List<Path> l = Pick.files("NETWORK · elegí el logo", new String[]{"*.png", "*.jpg", "*.jpeg", "*.bmp", "*.gif"}, "Imágenes (PNG, JPG)", false); if (!l.isEmpty()) openLogo(l.get(0)); rebuildWidgets(); }, false).accent(YELLOW));
        addRenderableWidget(new NButton(RX + 88, 208, 84, 16, ClientEvents.vt("DESHACER"), b -> { if (logo != null) { logo = undo.pollLast(); tool = logo == null ? 0 : tool; show(); } rebuildWidgets(); }, false));
        addRenderableWidget(new NButton(RX, 228, 84, 16, ClientEvents.vt("RECORTAR"), b -> { if (logo == null) say("Primero elegí o arrastrá el logo.", false); else tool = tool == 1 ? 0 : 1; cutA = cutB = null; rebuildWidgets(); }, tool == 1));
        addRenderableWidget(new NButton(RX + 88, 228, 84, 16, ClientEvents.vt("SACAR FONDO"), b -> {
            if (logo == null) say("Primero elegí o arrastrá el logo.", false);
            else if (tool == 2) tool = 0;
            else bg();
            rebuildWidgets();
        }, tool == 2));
        if (tool == 2) addRenderableWidget(new Slider(RX, 250, RW, "CUÁNTO BORRA", 5, 100, tol, v -> Math.round(v) + "%", v -> tol = v));
        addRenderableWidget(new NButton(MX, 290, 300, 26, ClientEvents.vt(id == null ? "SUBIR RADIO" : "ACTUALIZAR RADIO"), b -> apply(), false).primary(RED).big(1.4f));
        if (id != null) {
            boolean sure = Util.getMillis() - delAt < 4000;
            NButton del = new NButton(474, 295, 110, 16, ClientEvents.vt(sure ? "¿SEGURO? TOCÁ DE NUEVO" : "BORRAR RADIO"), b -> {
                if (busy()) return;
                if (Util.getMillis() - delAt < 4000) { NetClient.send("rmDel", Map.of("st", id)); open = false; delAt = 0; say("Radio borrada.", true); }
                else delAt = Util.getMillis();
                rebuildWidgets();
            }, false);
            addRenderableWidget(sure ? del.primary(RED) : del.accent(RED));
        }
    }

    void move(int i, int d) {
        int j = i + d;
        if (j < 0 || j >= songs.size()) return;
        Song g = songs.get(i); songs.set(i, songs.get(j)); songs.set(j, g);
        rebuildWidgets();
    }

    // ------------------------------------------------------------------ files in

    @Override
    public void onFilesDrop(List<Path> files) {
        if (!open) fresh();
        for (Path p : files) {
            String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
            if (n.endsWith(".mp3")) addSong(p);
            else if (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".bmp") || n.endsWith(".gif")) openLogo(p);
            else say("Eso no es un MP3 ni una imagen: " + p.getFileName(), false);
        }
        rebuildWidgets();
    }

    void addSong(Path p) {
        try {
            String n = p.getFileName().toString();
            if (!n.toLowerCase(Locale.ROOT).endsWith(".mp3")) { say("Solo MP3: " + n, false); return; }
            long size = Files.size(p);
            if (size > RadioAdmin.MAX_SONG) { say("Pesa más de 40 MB: " + n, false); return; }
            String stem = RadioAdmin.clean(n.substring(0, n.length() - 4), 80);
            if (stem.isEmpty()) stem = "cancion " + (songs.size() + 1);
            Song g = new Song();
            g.file = stem + ".mp3"; g.title = stem; g.local = p; g.size = size;
            for (int i = 0; i < songs.size(); i++) if (songs.get(i).file.equalsIgnoreCase(g.file)) { songs.set(i, g); gone.remove(g.file); return; }   // the same name: it takes that one's place
            songs.add(g);
            gone.remove(g.file);
            songAt = Math.max(0, songs.size() - SROWS);
        } catch (Exception e) { say("No pude leer " + p.getFileName(), false); }
    }

    void openLogo(Path p) {
        try {
            BufferedImage in = javax.imageio.ImageIO.read(p.toFile());
            if (in == null) { say("No pude abrir esa imagen: usá PNG o JPG.", false); return; }
            float k = Math.min(1, 512f / Math.max(in.getWidth(), in.getHeight()));
            int w = Math.max(1, Math.round(in.getWidth() * k)), h = Math.max(1, Math.round(in.getHeight() * k));
            BufferedImage n = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            var g2 = n.createGraphics();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(in, 0, 0, w, h, null);
            g2.dispose();
            set(n);
            tool = 0;
        } catch (Exception e) { say("No pude abrir esa imagen.", false); }
    }

    // ------------------------------------------------------------------ the logo's tools

    static BufferedImage copy(BufferedImage b) { BufferedImage n = new BufferedImage(b.getWidth(), b.getHeight(), BufferedImage.TYPE_INT_ARGB); n.setRGB(0, 0, b.getWidth(), b.getHeight(), b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth()), 0, b.getWidth()); return n; }

    void set(BufferedImage n) {
        if (logo != null) { undo.addLast(logo); while (undo.size() > 12) undo.pollFirst(); }
        logo = n;
        show();
    }

    /** The picture as it is now, to the texture the screen draws. */
    void show() {
        if (logo == null) return;
        int w = logo.getWidth(), h = logo.getHeight();
        NativeImage img = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int c = logo.getRGB(x, y); img.setPixelRGBA(x, y, (c & 0xFF00FF00) | (c >> 16 & 255) | (c & 255) << 16); }
        tex = new DynamicTexture(img);
        Minecraft.getInstance().getTextureManager().register(TEX, tex);   // (the one before is closed by the manager)
    }

    /** SACAR FONDO: from the four corners; what is left of it, by touching it. */
    void bg() {
        BufferedImage n = copy(logo);
        int w = n.getWidth() - 1, h = n.getHeight() - 1;
        for (int[] c : new int[][]{{0, 0}, {w, 0}, {0, h}, {w, h}}) wipe(n, c[0], c[1], tol);
        set(n);
        tool = 2;
    }

    static int dist(int a, int b) { int r = (a >> 16 & 255) - (b >> 16 & 255), g = (a >> 8 & 255) - (b >> 8 & 255), bl = (a & 255) - (b & 255); return (int) Math.sqrt(r * r + g * g + bl * bl); }

    /**
     * Takes off the colour at (x, y) and all that touches it and looks like it (how alike: tol, 5..100). The edge left is
     * softened where it is still close to that colour, so no rim of the background stays round the logo.
     */
    static void wipe(BufferedImage b, int x, int y, double tol) {
        int w = b.getWidth(), h = b.getHeight();
        if (x < 0 || y < 0 || x >= w || y >= h) return;
        int[] px = b.getRGB(0, 0, w, h, null, 0, w);
        int seed = px[y * w + x];
        if ((seed >>> 24) < 16) return;   // already gone there
        int lim = (int) Math.round(tol * 1.8);
        boolean[] out = new boolean[w * h];
        int[] stack = new int[w * h];
        int n = 0;
        stack[n++] = y * w + x; out[y * w + x] = true;
        while (n > 0) {
            int i = stack[--n], ix = i % w, iy = i / w;
            for (int k = 0; k < 4; k++) {
                int jx = ix + (k == 0 ? 1 : k == 1 ? -1 : 0), jy = iy + (k == 2 ? 1 : k == 3 ? -1 : 0);
                if (jx < 0 || jy < 0 || jx >= w || jy >= h) continue;
                int j = jy * w + jx;
                if (out[j] || (px[j] >>> 24) >= 16 && dist(px[j], seed) > lim) continue;
                out[j] = true; stack[n++] = j;
            }
        }
        for (int i = 0; i < px.length; i++) {
            if (out[i]) { px[i] = 0; continue; }
            int ix = i % w, iy = i / w;
            boolean edge = ix > 0 && out[i - 1] || ix < w - 1 && out[i + 1] || iy > 0 && out[i - w] || iy < h - 1 && out[i + w];
            if (!edge) continue;
            int d = dist(px[i], seed);
            if (d < lim * 2) px[i] = (int) ((px[i] >>> 24) * Math.max(0.15f, (d - lim) / (float) Math.max(1, lim))) << 24 | px[i] & 0xFFFFFF;
        }
        b.setRGB(0, 0, w, h, px, 0, w);
    }

    /** Where the picture is drawn in its square: {x, y, w, h}, whole and not stretched. */
    int[] fit() {
        if (logo == null) return new int[]{PVX, PVY, PV, PV};
        float k = Math.min(PV / (float) logo.getWidth(), PV / (float) logo.getHeight());
        int w = Math.max(1, Math.round(logo.getWidth() * k)), h = Math.max(1, Math.round(logo.getHeight() * k));
        return new int[]{PVX + (PV - w) / 2, PVY + (PV - h) / 2, w, h};
    }
    /** The picture's dot under the mouse (kept inside it). */
    int[] dot(double mx, double my) {
        int[] f = fit();
        return new int[]{Math.max(0, Math.min(logo.getWidth() - 1, (int) ((mx - f[0]) * logo.getWidth() / f[2]))), Math.max(0, Math.min(logo.getHeight() - 1, (int) ((my - f[1]) * logo.getHeight() / f[3])))};
    }
    boolean overLogo(double mx, double my) { return open && logo != null && mx >= PVX && mx < PVX + PV && my >= PVY && my < PVY + PV; }

    /** The logo as it goes up: in a square (the rest clear), 256 a side, a PNG. */
    byte[] png() throws Exception {
        for (int side : new int[]{256, 192, 128}) {
            BufferedImage n = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
            float k = Math.min(side / (float) logo.getWidth(), side / (float) logo.getHeight());
            int w = Math.max(1, Math.round(logo.getWidth() * k)), h = Math.max(1, Math.round(logo.getHeight() * k));
            var g2 = n.createGraphics();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(logo, (side - w) / 2, (side - h) / 2, w, h, null);
            g2.dispose();
            var bo = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(n, "png", bo);
            if (bo.size() <= RadioAdmin.MAX_LOGO) return bo.toByteArray();
        }
        throw new IllegalStateException("logo");
    }

    // ------------------------------------------------------------------ the mouse

    @Override
    boolean down(double mx, double my, int b) {
        if (b == 0 && mx >= LX && mx < LX + LW && my >= 62 && my < 62 + ROWS * 21) {   // a station of the list
            int i = listAt + (int) ((my - 62) / 21);
            if (i < RadioClient.stations.size()) { if (busy()) say("Esperá a que termine de subir.", false); else load(RadioClient.stations.get(i)); rebuildWidgets(); return true; }
        }
        if (b == 0 && overLogo(mx, my) && tool == 1) { cutA = dot(mx, my); cutB = cutA; return true; }
        if (b == 0 && overLogo(mx, my) && tool == 2) { int[] d = dot(mx, my); BufferedImage n = copy(logo); wipe(n, d[0], d[1], tol); set(n); return true; }
        return super.down(mx, my, b);
    }
    @Override
    boolean dragged(double mx, double my, int b, double dx, double dy) {
        if (cutA != null && logo != null) { cutB = dot(mx, my); return true; }
        return super.dragged(mx, my, b, dx, dy);
    }
    @Override
    boolean up(double mx, double my, int b) {
        if (cutA != null && logo != null) {
            int x0 = Math.min(cutA[0], cutB[0]), y0 = Math.min(cutA[1], cutB[1]), w = Math.abs(cutA[0] - cutB[0]) + 1, h = Math.abs(cutA[1] - cutB[1]) + 1;
            cutA = cutB = null;
            if (w >= 8 && h >= 8) { set(copy(logo.getSubimage(x0, y0, w, h))); tool = 0; rebuildWidgets(); }
            return true;
        }
        return super.up(mx, my, b);
    }
    @Override
    boolean wheeled(double mx, double my, double sx, double sy) {
        int d = sy > 0 ? -1 : 1;
        if (mx < MX - 4) { listAt = Math.max(0, Math.min(RadioClient.stations.size() - ROWS, listAt + d)); return true; }
        if (open && mx < RX - 4) { songAt = Math.max(0, Math.min(songs.size() - SROWS, songAt + d)); rebuildWidgets(); return true; }
        return super.wheeled(mx, my, sx, sy);
    }

    // ------------------------------------------------------------------ up to the server

    /** What goes up, in order: a file ({key, path or bytes}) or a message to send once the ones before it are there. */
    static final ArrayDeque<Object[]> QUEUE = new ArrayDeque<>();
    static byte[] now;
    static int part;
    static long waitingAt, sent, all;
    static String failed = "";
    static boolean busy() { return !QUEUE.isEmpty(); }

    void apply() {
        if (busy()) return;
        String nm = RadioAdmin.clean(name, 40);
        if (nm.isEmpty()) { say("Ponele un nombre a la radio.", false); return; }
        if (songs.isEmpty()) { say("Le falta al menos una canción: arrastrá un MP3.", false); return; }
        String sid = id;
        if (sid == null) {
            sid = nm;
            for (RadioClient.St s : RadioClient.stations) if (s.id.equalsIgnoreCase(nm)) { say("Ya hay una radio con ese nombre: elegila en la lista.", false); return; }
            if (songs.stream().noneMatch(g -> g.local != null)) { say("Le falta al menos una canción: arrastrá un MP3.", false); return; }
        }
        try {
            String st = sid;
            all = 0; sent = 0; failed = "";
            for (String f : gone) QUEUE.add(new Object[]{"rmDel", Map.of("st", st, "f", f)});
            for (Song g : songs) if (g.local != null) { QUEUE.add(new Object[]{"ru:" + st + "|" + g.file, g.local}); all += g.size; }
            if (logo != null) { byte[] p = png(); QUEUE.add(new Object[]{"ru:" + st + "|logo", p}); all += p.length; }
            RadioClient.St was = station();
            if (was == null ? !nm.equals(st) : !nm.equals(was.name)) QUEUE.add(new Object[]{"rmName", Map.of("st", st, "name", nm)});
            List<String> order = new ArrayList<>();
            for (Song g : songs) order.add(g.file);
            QUEUE.add(new Object[]{"rmOrder", Map.of("st", st, "order", order)});
            id = st; name = nm;   // from here on it is that station (what is new stays marked until all of it is up: if it fails, nothing is lost)
            say("Subiendo…", true);
            rebuildWidgets();
        } catch (Exception e) { QUEUE.clear(); say("No se pudo preparar el logo.", false); }
    }

    /** Every tick of the game, the notebook open or not: four slices of the file that is going, or the message whose turn it is. */
    static void pump() {
        if (QUEUE.isEmpty()) return;
        if (Minecraft.getInstance().getConnection() == null) { QUEUE.clear(); now = null; return; }
        Object[] q = QUEUE.peek();
        String key = (String) q[0];
        if (!key.startsWith("ru:")) {
            NetClient.send(key, q[1]); QUEUE.poll();
            if (QUEUE.isEmpty() && Minecraft.getInstance().screen instanceof RadioMaker rm) rm.done();
            return;
        }
        try {
            if (now == null) { now = q[1] instanceof byte[] b ? b : Files.readAllBytes((Path) q[1]); part = 0; waitingAt = 0; }
            int total = Math.max(1, (now.length + Media.CHUNK - 1) / Media.CHUNK);
            if (part >= total) {   // all sent: the server says when it is in its place
                if (Util.getMillis() - waitingAt > 30000) fail("El server no contestó. Probá de nuevo.");
                return;
            }
            for (int n = 0; n < 4 && part < total; n++, part++) {
                int from = part * Media.CHUNK, to = Math.min(now.length, from + Media.CHUNK);
                PacketDistributor.sendToServer(new NetworkMod.Blob(key, part, total, java.util.Arrays.copyOfRange(now, from, to)));
                sent += to - from;
            }
            if (part >= total) waitingAt = Util.getMillis();
        } catch (Exception e) { fail("No pude leer el archivo."); }
    }

    static void fail(String why) {
        QUEUE.clear(); now = null; failed = why;
        if (Minecraft.getInstance().screen instanceof RadioMaker rm) { rm.say(why, false); rm.rebuildWidgets(); }
    }

    /** The server on a file of ours: in its place, or why not. */
    static void answered(JsonObject o) {
        Object[] q = QUEUE.peek();
        if (q == null || !q[0].equals(NetClient.s(o, "key", ""))) return;
        if (!NetClient.b(o, "ok")) { fail(NetClient.s(o, "err", "No se pudo subir.")); return; }
        QUEUE.poll(); now = null;
    }

    /** All of it went: nothing is "new" any more; the server's list, when it comes, is what shows. */
    void done() {
        gone.clear(); logo = null; undo.clear(); tool = 0;
        for (Song g : songs) g.local = null;
        say("Listo: la radio ya está en el server.", true);
        rebuildWidgets();
    }

    // ------------------------------------------------------------------ the picture

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        long t = Util.getMillis();
        float a = easeOut((t - openedAt) / 300f);
        g.fill(0, 0, VW, VH, 0xFF070707);
        header(g, 1);
        label(g, "ARMAR RADIOS  ·  ARRASTRÁ LOS MP3 Y EL LOGO A ESTA VENTANA", 16, 48, 0.8f, alpha(MUTED, a));

        // left: the stations there are
        var list = RadioClient.stations;
        for (int r = 0; r < ROWS; r++) {
            int i = listAt + r, y = 62 + r * 21;
            if (i >= list.size()) break;
            RadioClient.St s = list.get(i);
            boolean on = open && s.id.equals(id), hot = mx >= LX && mx < LX + LW && my >= y && my < y + 20;
            g.fill(LX, y, LX + LW, y + 20, alpha(on ? ACTIVE : hot ? 0xFF151515 : PANEL, a));
            g.renderOutline(LX, y, LW, 20, alpha(on ? YELLOW : hot ? TEXT : LINE, a));
            var lg = RadioClient.LOGOS.get(s.id);
            if (lg != null) g.blit(lg[0], LX + 2, y + 2, 0, 0, 16, 16, 16, 16); else g.fill(LX + 2, y + 2, LX + 18, y + 18, 0xFF050505);
            String n = s.name.toUpperCase(Locale.ROOT);
            float ns = Math.min(0.9f, (LW - 48) / (float) Math.max(1, width(n, 1f)));
            label(g, n, LX + 22, y + 6, ns, alpha(on ? TEXT : SOFT, a));
            String c = String.valueOf(s.tr.size());
            label(g, c, LX + LW - 4 - width(c, 0.8f), y + 7, 0.8f, alpha(MUTED, a));
        }
        if (list.isEmpty()) body(g, "Todavía no hay radios.", LX, 66, alpha(MUTED, a));

        if (!open) {
            g.renderOutline(MX, 62, RX + RW - MX, 210, alpha(LINE, a));
            String h1 = "ARRASTRÁ ACÁ UN MP3 PARA EMPEZAR UNA RADIO", h2 = "o elegí una de la lista para cambiarla";
            label(g, h1, MX + (RX + RW - MX - width(h1, 1.1f)) / 2, 150, 1.1f, alpha(TEXT, a));
            body(g, h2, MX + (RX + RW - MX - font.width(ClientEvents.mono(h2))) / 2, 170, alpha(MUTED, a));
        } else {
            // middle: its name, its songs
            label(g, id == null ? "RADIO NUEVA" : "NOMBRE", MX, 55, 0.7f, alpha(id == null ? YELLOW : MUTED, a));
            g.fill(MX, 84, MX + MW, 86 + SROWS * 17, alpha(0xFF0C0C0C, a));
            g.renderOutline(MX, 84, MW, 2 + SROWS * 17, alpha(LINE, a));
            for (int r = 0; r < SROWS; r++) {
                int i = songAt + r, y = 86 + r * 17;
                if (i >= songs.size()) break;
                Song s = songs.get(i);
                if (r % 2 == 1) g.fill(MX + 1, y, MX + MW - 1, y + 16, alpha(0xFF111111, a));
                label(g, String.valueOf(i + 1), MX + 4, y + 5, 0.75f, alpha(MUTED, a));
                String ti = s.title.toUpperCase(Locale.ROOT);
                int room = MW - 78 - (s.local != null ? 34 : 0);
                while (ti.length() > 4 && width(ti, 0.8f) > room) ti = ti.substring(0, ti.length() - 2);
                if (ti.length() < s.title.length()) ti += "…";
                label(g, ti, MX + 20, y + 5, 0.8f, alpha(TEXT, a));
                if (s.local != null) label(g, "NUEVA", MX + MW - 84, y + 6, 0.65f, alpha(GREEN, a));
            }
            if (songs.isEmpty()) { String h = "ARRASTRÁ ACÁ LOS MP3"; label(g, h, MX + (MW - width(h, 1f)) / 2, 160, 1f, alpha(SOFT, a)); }
            if (songs.size() > SROWS) body(g, (songAt + 1) + "–" + Math.min(songs.size(), songAt + SROWS) + " de " + songs.size() + " · rueda", MX + 124, 266, alpha(MUTED, a));
            else body(g, songs.size() + (songs.size() == 1 ? " canción" : " canciones"), MX + 124, 266, alpha(MUTED, a));

            // right: its logo
            label(g, "LOGO", RX, 55, 0.7f, alpha(MUTED, a));
            for (int cy = 0; cy < PV; cy += 10) for (int cx = 0; cx < PV; cx += 10) g.fill(PVX + cx, PVY + cy, PVX + cx + 10, PVY + cy + 10, alpha((cx / 10 + cy / 10) % 2 == 0 ? 0xFF242424 : 0xFF181818, a));
            var lg = id == null ? null : RadioClient.LOGOS.get(id);
            if (logo != null && tex != null) { int[] f = fit(); g.blit(TEX, f[0], f[1], 0, 0, f[2], f[3], f[2], f[3]); }
            else if (lg != null) g.blit(lg[0], PVX, PVY, 0, 0, PV, PV, PV, PV);
            else { String h = "SIN LOGO"; label(g, h, PVX + (PV - width(h, 1f)) / 2, PVY + 60, 1f, alpha(MUTED, a)); String h2 = "arrastrá una imagen"; body(g, h2, PVX + (PV - font.width(ClientEvents.mono(h2))) / 2, PVY + 76, alpha(MUTED, a)); }
            g.renderOutline(PVX - 1, PVY - 1, PV + 2, PV + 2, alpha(tool != 0 ? YELLOW : LINE, a));
            if (cutA != null && logo != null) {   // what stays, as it is being marked
                int[] f = fit();
                int x0 = f[0] + Math.min(cutA[0], cutB[0]) * f[2] / logo.getWidth(), y0 = f[1] + Math.min(cutA[1], cutB[1]) * f[3] / logo.getHeight();
                int x1 = f[0] + (Math.max(cutA[0], cutB[0]) + 1) * f[2] / logo.getWidth(), y1 = f[1] + (Math.max(cutA[1], cutB[1]) + 1) * f[3] / logo.getHeight();
                g.fill(PVX, PVY, PVX + PV, y0, 0xB0000000); g.fill(PVX, y1, PVX + PV, PVY + PV, 0xB0000000);
                g.fill(PVX, y0, x0, y1, 0xB0000000); g.fill(x1, y0, PVX + PV, y1, 0xB0000000);
                g.renderOutline(x0, y0, x1 - x0, y1 - y0, YELLOW);
            }
            String hint = tool == 1 ? "Marcá la parte que queda." : tool == 2 ? "Tocá el fondo que quedó." : logo != null ? "Recortalo o sacale el fondo." : "";
            if (tool != 2) body(g, hint, RX, 252, alpha(tool != 0 ? YELLOW : MUTED, a));
            else body(g, hint, RX, 274, alpha(YELLOW, a));
        }

        // below: what is going up, or what was said last
        if (busy() && all > 0) {
            float k = Math.min(1, sent / (float) all);
            g.fill(MX, 282, MX + 300, 286, alpha(LINE, a));
            g.fill(MX, 282, MX + Math.round(300 * k), 286, alpha(GREEN, a));
            body(g, "SUBIENDO " + Math.round(k * 100) + "% · " + QUEUE.stream().filter(x -> ((String) x[0]).startsWith("ru:")).count() + " por subir · podés cerrar la notebook", MX, 320, alpha(GREEN, a));
        } else if (t - saidAt < 7000 && !said.isEmpty()) body(g, said, MX, 320, alpha(saidOk ? GREEN : RED, a));
    }
}
