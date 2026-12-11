package com.rodsquare.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * What players add on top of the map: images/GIFs (moved, rotated, stretched, tinted) and pixel ink.
 * Two layers: YO (private, only on this PC) and CLAN (kept by the server and synced to clan mates).
 * Ink is stored in world tiles of 16x16 blocks at 4 pixels per block, finer than the map's one pixel per block.
 */
public final class MapData {
    static final int TILE = 16, RES = 4, PX = TILE * RES, MAX_TILES = 4000, MAX_ELS = 200;

    static final class El {
        String id, type = "img", media = "", dim = "", layer = "me", author = "", name = "";
        int color = 0xFFFFD23F;
        double x, z, w = 32, h = 32, rot;
        float hue, sat = 1, con = 1;
        double sx, sz, sw, sh, srot;
        boolean shown;

        JsonObject json() {
            JsonObject o = new JsonObject();
            o.addProperty("id", id); o.addProperty("type", type); o.addProperty("media", media); o.addProperty("dim", dim);
            o.addProperty("name", name); o.addProperty("color", color);
            o.addProperty("x", x); o.addProperty("z", z); o.addProperty("w", w); o.addProperty("h", h); o.addProperty("rot", rot);
            o.addProperty("hue", hue); o.addProperty("sat", sat); o.addProperty("con", con); o.addProperty("author", author);
            return o;
        }

        static El from(JsonObject o, String layer) {
            El e = new El();
            e.id = NetClient.s(o, "id", Long.toHexString(Util.getNanos())); e.media = NetClient.s(o, "media", ""); e.dim = NetClient.s(o, "dim", "");
            e.x = NetClient.d(o, "x", 0); e.z = NetClient.d(o, "z", 0);
            e.w = Math.max(1, Math.min(4096, NetClient.d(o, "w", 32))); e.h = Math.max(1, Math.min(4096, NetClient.d(o, "h", 32)));
            e.rot = NetClient.d(o, "rot", 0);
            e.hue = (float) NetClient.d(o, "hue", 0); e.sat = (float) NetClient.d(o, "sat", 1); e.con = (float) NetClient.d(o, "con", 1);
            e.author = NetClient.s(o, "author", ""); e.layer = layer;
            e.type = NetClient.s(o, "type", "img"); e.name = NetClient.s(o, "name", ""); e.color = NetClient.i(o, "color", 0xFFFFD23F);
            return e;
        }

        /** Eases the drawn transform toward the real one, so moves and resizes glide. */
        void smooth(float k) {
            if (!shown) { sx = x; sz = z; sw = w; sh = h; srot = rot; shown = true; return; }
            sx += (x - sx) * k; sz += (z - sz) * k; sw += (w - sw) * k; sh += (h - sh) * k;
            double dr = ((rot - srot + 540) % 360) - 180;
            srot += dr * k;
        }
    }

    static final class Tile {
        final int[] px = new int[PX * PX];
        DynamicTexture dt;
        ResourceLocation rl;
        boolean dirty = true;
    }

    static final List<El> MINE = new ArrayList<>(), CLAN = new ArrayList<>();
    static El selected;
    static final Map<String, Map<Long, Tile>> INK_MINE = new HashMap<>(), INK_CLAN = new HashMap<>();
    static final Map<String, List<El>> WAITING = new HashMap<>();   // clan images waiting for their upload to finish
    static boolean loaded;
    static long saveAt;

    static long tkey(int cx, int cz) { return ((long) cx << 32) | (cz & 0xFFFFFFFFL); }
    static Path file() { return Minecraft.getInstance().gameDirectory.toPath().resolve("network-mapa.json"); }

    static List<El> layer(boolean clan) { return clan ? CLAN : MINE; }
    static Map<String, Map<Long, Tile>> ink(boolean clan) { return clan ? INK_CLAN : INK_MINE; }

    // ------------------------------------------------------------------ persistence (personal layer)

    static void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (!Files.exists(file())) return;
            JsonObject o = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
            for (var e : NetClient.arr(o, "els")) MINE.add(El.from(e.getAsJsonObject(), "me"));
            JsonObject ink = NetClient.obj(o, "ink");
            if (ink != null) for (var en : ink.entrySet()) {
                String[] k = en.getKey().split("\\|");
                if (k.length != 3) continue;
                int[] px = unpack(en.getValue().getAsString());
                if (px != null) tile(false, k[0], Integer.parseInt(k[1]), Integer.parseInt(k[2]), true, px);
            }
        } catch (Exception e) { NetworkMod.LOG.warn("map file unreadable: {}", e.toString()); }
    }

    static void saveSoon() { saveAt = Util.getMillis() + 1500; }

    static void tick() {
        if (saveAt != 0 && Util.getMillis() > saveAt) { saveAt = 0; save(); }
    }

    static void save() {
        JsonObject o = new JsonObject();
        JsonArray els = new JsonArray();
        for (El e : MINE) els.add(e.json());
        o.add("els", els);
        JsonObject ink = new JsonObject();
        for (var d : INK_MINE.entrySet()) for (var t : d.getValue().entrySet()) {
            if (empty(t.getValue().px)) continue;
            ink.addProperty(d.getKey() + "|" + (int) (t.getKey() >> 32) + "|" + (int) (long) t.getKey(), pack(t.getValue().px));
        }
        o.add("ink", ink);
        try { Files.writeString(file(), o.toString()); } catch (Exception e) { NetworkMod.LOG.warn("map save failed: {}", e.toString()); }
    }

    static boolean empty(int[] px) { for (int p : px) if (p != 0) return false; return true; }

    static String pack(int[] px) {
        ByteBuffer bb = ByteBuffer.allocate(px.length * 4);
        for (int p : px) bb.putInt(p);
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        d.setInput(bb.array());
        d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        while (!d.finished()) out.write(buf, 0, d.deflate(buf));
        d.end();
        return Base64.getEncoder().encodeToString(out.toByteArray());
    }

    static int[] unpack(String s) {
        try {
            Inflater inf = new Inflater();
            inf.setInput(Base64.getDecoder().decode(s));
            byte[] raw = new byte[PX * PX * 4];
            int n = 0;
            while (!inf.finished() && n < raw.length) { int r = inf.inflate(raw, n, raw.length - n); if (r == 0 && (inf.needsInput() || inf.needsDictionary())) break; n += r; }
            inf.end();
            if (n != raw.length) return null;
            int[] px = new int[PX * PX];
            ByteBuffer.wrap(raw).asIntBuffer().get(px);
            return px;
        } catch (Exception e) { return null; }
    }

    // ------------------------------------------------------------------ ink

    static Tile tile(boolean clan, String dim, int cx, int cz, boolean create, int[] init) {
        Map<Long, Tile> m = ink(clan).computeIfAbsent(dim, k -> new HashMap<>());
        Tile t = m.get(tkey(cx, cz));
        if (t == null && create && m.size() < MAX_TILES) { t = new Tile(); m.put(tkey(cx, cz), t); }
        if (t != null && init != null) { System.arraycopy(init, 0, t.px, 0, t.px.length); t.dirty = true; }
        return t;
    }

    /**
     * Round, pixelated stamp. cell = ink pixels per drawn pixel (4 = one block like the map, 2 = half, 1 = quarter);
     * radius in drawn pixels; argb 0 erases. Returns the tiles it touched.
     */
    static Set<Long> stamp(boolean clan, String dim, double wx, double wz, int cell, float radius, int argb, Set<Long> touched) {
        double gx = wx * RES / cell, gz = wz * RES / cell;
        int r = (int) Math.ceil(radius);
        int ccx = (int) Math.floor(gx), ccz = (int) Math.floor(gz);
        for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
            double ox = ccx + dx + 0.5 - gx, oz = ccz + dz + 0.5 - gz;
            if (ox * ox + oz * oz > radius * radius + 0.25) continue;
            int px0 = (ccx + dx) * cell, pz0 = (ccz + dz) * cell;
            for (int iz = 0; iz < cell; iz++) for (int ix = 0; ix < cell; ix++) {
                int ax = px0 + ix, az = pz0 + iz;
                int tx = Math.floorDiv(ax, PX), tz = Math.floorDiv(az, PX);
                Tile t = tile(clan, dim, tx, tz, argb != 0, null);
                if (t == null) continue;
                int i = Math.floorMod(az, PX) * PX + Math.floorMod(ax, PX);
                if (t.px[i] != argb) { t.px[i] = argb; t.dirty = true; touched.add(tkey(tx, tz)); }
            }
        }
        return touched;
    }

    static void line(boolean clan, String dim, double x0, double z0, double x1, double z1, int cell, float radius, int argb, Set<Long> touched) {
        double step = Math.max(0.05, cell / (double) RES / 2);
        int n = (int) Math.ceil(Math.hypot(x1 - x0, z1 - z0) / step);
        for (int i = 0; i <= n; i++) {
            double f = n == 0 ? 0 : i / (double) n;
            stamp(clan, dim, x0 + (x1 - x0) * f, z0 + (z1 - z0) * f, cell, radius, argb, touched);
        }
    }

    /** End of a stroke: personal ink is saved; clan ink goes to the server tile by tile. */
    static void commit(boolean clan, String dim, Set<Long> touched) {
        if (!clan) { saveSoon(); return; }
        for (long k : touched) {
            Tile t = tile(true, dim, (int) (k >> 32), (int) k, false, null);
            if (t == null) continue;
            NetClient.send("ink", java.util.Map.of("dim", dim, "cx", (int) (k >> 32), "cz", (int) k, "data", empty(t.px) ? "" : pack(t.px)));
        }
    }

    static void clearInk(boolean clan, String dim) {
        Map<Long, Tile> m = ink(clan).get(dim);
        if (m == null) return;
        Set<Long> touched = new HashSet<>(m.keySet());
        for (Tile t : m.values()) { java.util.Arrays.fill(t.px, 0); t.dirty = true; }
        commit(clan, dim, touched);
    }

    // ------------------------------------------------------------------ elements

    static void add(El e) {
        load();
        boolean clan = e.layer.equals("clan");
        List<El> l = layer(clan);
        if (l.size() >= MAX_ELS) { NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "MAPA", "Llegaste al máximo de " + MAX_ELS + " imágenes en esta capa.")); return; }
        l.add(e);
        if (clan && e.type.equals("mark")) NetClient.send("mapPut", java.util.Map.of("el", e.json()));
        else if (clan) {   // the server needs the file before clan mates can see it
            WAITING.computeIfAbsent(e.media, k -> new ArrayList<>()).add(e);
            Images.upload(e.media);
        } else saveSoon();
    }

    static void changed(El e) {
        if (e.layer.equals("clan")) { if (!WAITING.containsKey(e.media)) NetClient.send("mapPut", java.util.Map.of("el", e.json())); }
        else saveSoon();
    }

    static void remove(El e) {
        layer(e.layer.equals("clan")).remove(e);
        if (e.layer.equals("clan")) NetClient.send("mapDel", java.util.Map.of("id", e.id));
        else saveSoon();
    }

    static void uploaded(String key) {
        List<El> l = WAITING.remove(key);
        if (l != null) for (El e : l) NetClient.send("mapPut", java.util.Map.of("el", e.json()));
    }

    static void clanLoad(JsonObject o) {
        CLAN.clear();
        for (Map<Long, Tile> m : INK_CLAN.values()) for (Tile t : m.values()) if (t.rl != null) Minecraft.getInstance().getTextureManager().release(t.rl);
        INK_CLAN.clear();
        for (var e : NetClient.arr(o, "els")) CLAN.add(El.from(e.getAsJsonObject(), "clan"));
        for (var e : NetClient.arr(o, "ink")) clanInk(e.getAsJsonObject());
    }

    static void clanPut(JsonObject o) {
        El n = El.from(o, "clan");
        for (int i = 0; i < CLAN.size(); i++) if (CLAN.get(i).id.equals(n.id)) {   // keep the smoothing state: the move glides
            El old = CLAN.get(i);
            n.sx = old.sx; n.sz = old.sz; n.sw = old.sw; n.sh = old.sh; n.srot = old.srot; n.shown = old.shown;
            CLAN.set(i, n);
            return;
        }
        CLAN.add(n);
    }

    static void clanDel(JsonObject o) { String id = NetClient.s(o, "id", ""); CLAN.removeIf(e -> e.id.equals(id)); }

    static void clanInk(JsonObject o) {
        String data = NetClient.s(o, "data", "");
        int cx = NetClient.i(o, "cx", 0), cz = NetClient.i(o, "cz", 0);
        String dim = NetClient.s(o, "dim", "");
        if (data.isEmpty()) { Tile t = tile(true, dim, cx, cz, false, null); if (t != null) { java.util.Arrays.fill(t.px, 0); t.dirty = true; } return; }
        int[] px = unpack(data);
        if (px != null) tile(true, dim, cx, cz, true, px);
    }

    // ------------------------------------------------------------------ drawing

    static ResourceLocation texture(boolean clan, String dim, long k, Tile t) {
        if (t.dt == null) {
            t.dt = new DynamicTexture(new NativeImage(NativeImage.Format.RGBA, PX, PX, true));
            t.rl = ResourceLocation.fromNamespaceAndPath("network", "ink/" + (clan ? "c" : "m") + "/" + Integer.toHexString(dim.hashCode()) + "/" + Long.toHexString(k));
            Minecraft.getInstance().getTextureManager().register(t.rl, t.dt);
        }
        if (t.dirty) {
            NativeImage img = t.dt.getPixels();
            for (int i = 0; i < t.px.length; i++) { int c = t.px[i]; img.setPixelRGBA(i % PX, i / PX, (c & 0xFF00FF00) | (c >> 16 & 0xFF) | (c & 0xFF) << 16); }
            t.dt.upload();
            t.dirty = false;
        }
        return t.rl;
    }

    /** Ink and images for the map view centred on world (cx, cz) at `scale` px per block, inside the box. */
    static void drawOverlay(GuiGraphics g, int x, int y, int w, int h, double cx, double cz, float scale, String dim) {
        load();
        double minX = cx - w / 2.0 / scale, maxX = cx + w / 2.0 / scale, minZ = cz - h / 2.0 / scale, maxZ = cz + h / 2.0 / scale;
        RenderSystem.enableBlend();
        for (boolean clan : new boolean[]{true, false}) {
            for (El e : layer(clan)) {
                if (!e.dim.equals(dim)) continue;
                e.smooth(0.35f);
                if (e.type.equals("mark")) {   // a clan mark: diamond pin in the clan colour, with its name
                    int sx = Math.round(x + w / 2f + (float) ((e.x - cx) * scale)), sy = Math.round(y + h / 2f + (float) ((e.z - cz) * scale));
                    for (int i = 0; i < 4; i++) g.fill(sx - i, sy - 4 + i, sx + i + 1, sy - 3 + i, e.color);
                    for (int i = 0; i < 4; i++) g.fill(sx - 3 + i, sy + i, sx + 4 - i, sy + i + 1, e.color);
                    g.drawString(Minecraft.getInstance().font, ClientEvents.vt(e.name), sx + 6, sy - 4, e.color, true);
                    continue;
                }
                double r = Math.hypot(e.sw, e.sh) / 2;
                if (e.sx + r < minX || e.sx - r > maxX || e.sz + r < minZ || e.sz - r > maxZ) continue;
                g.pose().pushPose();
                g.pose().translate(x + w / 2f + (float) ((e.sx - cx) * scale), y + h / 2f + (float) ((e.sz - cz) * scale), 0);
                g.pose().mulPose(Axis.ZP.rotationDegrees((float) e.srot));
                float pw = (float) (e.sw * scale), ph = (float) (e.sh * scale);
                g.pose().translate(-pw / 2, -ph / 2, 0);
                Images.drawPixel(g, e.media, pw, ph, e.hue, e.sat, e.con, 1);   // pixel-art on the map
                if (e == MapData.selected && Minecraft.getInstance().screen instanceof MapScreen) {   // the edit box belongs to the map, never to the minimap
                    int c = e.layer.equals("clan") ? Ui.YELLOW : Ui.TEXT;
                    g.renderOutline(-1, -1, Math.round(pw) + 2, Math.round(ph) + 2, c);
                    for (float[] k : new float[][]{{0, 0}, {pw, 0}, {0, ph}, {pw, ph}}) g.fill(Math.round(k[0]) - 3, Math.round(k[1]) - 3, Math.round(k[0]) + 3, Math.round(k[1]) + 3, c);
                    g.fill(Math.round(pw / 2) - 3, -17, Math.round(pw / 2) + 3, -11, c);   // rotation handle
                    g.fill(Math.round(pw / 2), -11, Math.round(pw / 2) + 1, 0, c);
                }
                g.pose().popPose();
            }
            Map<Long, Tile> m = ink(clan).get(dim);
            if (m == null) continue;
            for (var en : m.entrySet()) {
                int tx = (int) (en.getKey() >> 32), tz = (int) (long) en.getKey();
                if ((tx + 1) * TILE < minX || tx * TILE > maxX || (tz + 1) * TILE < minZ || tz * TILE > maxZ) continue;
                ResourceLocation rl = texture(clan, dim, en.getKey(), en.getValue());
                g.pose().pushPose();
                g.pose().translate(x + w / 2f + (float) ((tx * TILE - cx) * scale), y + h / 2f + (float) ((tz * TILE - cz) * scale), 0);
                g.pose().scale(scale * TILE / PX, scale * TILE / PX, 1);
                g.blit(rl, 0, 0, 0, 0, PX, PX, PX, PX);
                g.pose().popPose();
            }
        }
        RenderSystem.disableBlend();
    }

    // ------------------------------------------------------------------ friends and clan mates on the map

    static final class Track {
        String uuid, name, dim;
        double x, z, px, pz;
        long at;
        boolean clan;
        final java.util.ArrayDeque<double[]> trail = new java.util.ArrayDeque<>();

        double[] pos(long now) {
            float f = Math.min(1, (now - at) / 2000f);
            return new double[]{px + (x - px) * f, pz + (z - pz) * f};
        }
    }

    static final Map<String, Track> TRACKS = new HashMap<>();

    /** Every social update carries fresh positions: keep a short trail so movement shows on the map. */
    static void track(JsonObject social) {
        long now = Util.getMillis();
        Set<String> seen = new HashSet<>();
        List<JsonObject> people = new ArrayList<>();
        for (var e : NetClient.arr(social, "friends")) people.add(e.getAsJsonObject());
        JsonObject clan = NetClient.obj(social, "clan");
        Set<String> clanIds = new HashSet<>();
        if (clan != null) for (var e : NetClient.arr(clan, "members")) { people.add(e.getAsJsonObject()); clanIds.add(NetClient.s(e.getAsJsonObject(), "uuid", "")); }
        String me = Minecraft.getInstance().player == null ? "" : Minecraft.getInstance().player.getUUID().toString();
        for (JsonObject p : people) {
            String u = NetClient.s(p, "uuid", "");
            if (u.equals(me) || !NetClient.b(p, "online") || !seen.add(u)) continue;
            Track t = TRACKS.computeIfAbsent(u, k -> new Track());
            double nx = NetClient.d(p, "x", 0), nz = NetClient.d(p, "z", 0);
            String dim = NetClient.s(p, "dim", "");
            if (t.uuid == null || !dim.equals(t.dim)) { t.px = nx; t.pz = nz; t.trail.clear(); }
            else { double[] cur = t.pos(now); t.px = cur[0]; t.pz = cur[1]; }
            t.uuid = u; t.name = NetClient.s(p, "name", "?"); t.dim = dim; t.x = nx; t.z = nz; t.at = now; t.clan = clanIds.contains(u);
            if (t.trail.isEmpty() || Math.hypot(t.trail.peekLast()[0] - nx, t.trail.peekLast()[1] - nz) > 1.5) t.trail.addLast(new double[]{nx, nz});
            while (t.trail.size() > 40) t.trail.pollFirst();
        }
        TRACKS.keySet().retainAll(seen);
    }

    static net.minecraft.client.resources.PlayerSkin skin(String uuid) {
        java.util.UUID u = java.util.UUID.fromString(uuid);
        var c = Minecraft.getInstance().getConnection();
        var info = c == null ? null : c.getPlayerInfo(u);
        return info != null ? info.getSkin() : net.minecraft.client.resources.DefaultPlayerSkin.get(u);
    }

    /** Friends and clan mates (faces), with their recent path. */
    static void drawPeople(GuiGraphics g, int x, int y, int w, int h, double cx, double cz, float scale, String dim, boolean labels) {
        long now = Util.getMillis();
        var font = Minecraft.getInstance().font;
        for (Track t : TRACKS.values()) {
            if (!dim.equals(t.dim)) continue;
            int col = t.clan ? Ui.YELLOW : Ui.CYAN;
            double[] last = null;
            int i = 0;
            for (double[] p : t.trail) {   // dotted path, older dots fainter
                float a = 0.15f + 0.6f * (i++ / (float) Math.max(1, t.trail.size()));
                int sx = Math.round(x + w / 2f + (float) ((p[0] - cx) * scale)), sy = Math.round(y + h / 2f + (float) ((p[1] - cz) * scale));
                if (last == null || Math.hypot(last[0] - p[0], last[1] - p[1]) * scale > 3) { g.fill(sx - 1, sy - 1, sx + 1, sy + 1, Ui.alpha(col, a)); last = p; }
            }
            double[] p = t.pos(now);
            int sx = Math.round(x + w / 2f + (float) ((p[0] - cx) * scale)), sy = Math.round(y + h / 2f + (float) ((p[1] - cz) * scale));
            int s = labels ? 10 : 6;
            g.fill(sx - s / 2 - 1, sy - s / 2 - 1, sx + s / 2 + 1, sy + s / 2 + 1, col);
            net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, skin(t.uuid), sx - s / 2, sy - s / 2, s);
            if (labels) g.drawString(font, ClientEvents.vt(t.name.toUpperCase()), sx + s / 2 + 3, sy - 4, col, true);
        }
    }

    /**
     * Terminals: the ones around you (on = red and pulsing, off = grey, each with its countdown) and the ones you
     * discovered further away (bone, with their number).
     */
    static void drawPcs(GuiGraphics g, int x, int y, int w, int h, double cx, double cz, float scale, String dim, boolean labels) {
        if (!dim.equals("minecraft:overworld")) return;
        var font = Minecraft.getInstance().font;
        long now = Util.getMillis();
        Set<Long> drawn = new HashSet<>();
        for (var e : NetClient.near) {
            JsonObject o = e.getAsJsonObject();
            drawn.add(NetClient.l(o, "key", 0));
            boolean on = NetClient.b(o, "on");
            int left = Math.max(0, NetClient.i(o, "left", 0) - (int) ((now - NetClient.nearAt) / 1000));
            int sx = Math.round(x + w / 2f + (float) ((NetClient.d(o, "x", 0) + 0.5 - cx) * scale)), sy = Math.round(y + h / 2f + (float) ((NetClient.d(o, "z", 0) + 0.5 - cz) * scale));
            if (sx < x - 10 || sy < y - 10 || sx > x + w + 10 || sy > y + h + 10) continue;
            int c = on ? Ui.alpha(Ui.RED, 0.6f + 0.4f * (float) Math.sin(now / 160.0)) : 0xFF6A6A6A;
            if (on) { int r = 7 + (int) ((now / 60) % 8); g.renderOutline(sx - r, sy - r, r * 2, r * 2, Ui.alpha(Ui.RED, 0.5f)); }
            g.fill(sx - 5, sy - 4, sx + 5, sy + 3, 0xFF070707);
            g.renderOutline(sx - 5, sy - 4, 10, 7, c);
            g.fill(sx - 3, sy - 2, sx + 3, sy + 1, Ui.alpha(c, 0.5f));
            g.fill(sx - 1, sy + 3, sx + 1, sy + 5, c);
            if (labels) {
                int num = NetClient.i(o, "num", 0);
                String t = (num > 0 ? "#" + num : "?") + (on ? " · SE APAGA " : " · SE PRENDE ") + Computers.mmss(left);
                g.drawString(font, ClientEvents.vt(t), sx + 8, sy - 4, on ? Ui.RED : 0xFF8A8A8A, true);
            }
        }
        boolean all = MapScreen.opAll;
        for (var e : all ? NetClient.pcsAll : NetClient.pcs) {   // OP: everyone's, each with who found it
            JsonObject o = e.getAsJsonObject();
            if (drawn.contains(NetClient.l(o, "key", 0)) && !all) continue;
            int sx = Math.round(x + w / 2f + (float) ((NetClient.d(o, "x", 0) + 0.5 - cx) * scale)), sy = Math.round(y + h / 2f + (float) ((NetClient.d(o, "z", 0) + 0.5 - cz) * scale));
            if (sx < x - 10 || sy < y - 10 || sx > x + w + 10 || sy > y + h + 10) continue;
            int c = all ? Ui.YELLOW : Ui.BONE;
            g.fill(sx - 5, sy - 4, sx + 5, sy + 3, 0xFF070707);
            g.renderOutline(sx - 5, sy - 4, 10, 7, c);
            g.fill(sx - 3, sy - 2, sx + 3, sy + 1, Ui.alpha(c, 0.5f));
            g.fill(sx - 1, sy + 3, sx + 1, sy + 5, c);
            if (all) { String ws = NetClient.s(o, "who", ""); g.drawString(font, ClientEvents.vt("#" + NetClient.i(o, "num", 0) + " · " + NetClient.i(o, "n", 0) + (labels ? " · " + (ws.length() > 40 ? ws.substring(0, 39) + "…" : ws) : "")), sx + 7, sy - 4, Ui.YELLOW, true); }
            else if (labels) g.drawString(font, ClientEvents.vt("#" + NetClient.i(o, "num", 0)), sx + 7, sy - 4, c, true);
        }
    }

    /** Images of yours (and your clan's) near a point, nearest first: they show as pins in the world. */
    static List<El> near(String dim, double px, double pz, double radius, int max) {
        load();
        List<El> out = new ArrayList<>();
        for (boolean clan : new boolean[]{false, true}) for (El e : layer(clan)) if (e.dim.equals(dim) && Math.hypot(e.x - px, e.z - pz) < radius) out.add(e);
        out.sort((a, b) -> Double.compare(Math.hypot(a.x - px, a.z - pz), Math.hypot(b.x - px, b.z - pz)));
        return out.size() > max ? out.subList(0, max) : out;
    }
}
