package com.rodsquare.network;

import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/** Our own map: samples loaded chunks into a 512x512 texture around the player; waypoints feed the compass. Client only. */
public final class WorldMap {
    static final int SIZE = 1024, R = 3;   // walking uncovers little: finding a terminal is what opens the map
    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("network", "worldmap");
    static final int[] MARK_COLORS = {0xFFFFD23F, 0xFF00E5FF, 0xFFFF1F3D, 0xFF53FC18, 0xFFD8C8A8};
    static DynamicTexture tex;
    static int ox = Integer.MIN_VALUE, oz, scan, uploadIn;
    static String dim = "";
    static boolean dirty;
    /** dim -> chunk key -> 256 ABGR colors (0 = unknown). Kept for the session. */
    static final Map<String, Map<Long, int[]>> CHUNKS = new HashMap<>();

    record Mark(String dim, int x, int z, int color, String name) {}
    static final List<Mark> MARKS = new ArrayList<>();
    static boolean loaded;

    static Path file() { return Minecraft.getInstance().gameDirectory.toPath().resolve("network-marcas.txt"); }

    /** The city's map is kept on disk: you do not walk it again every time you come in. */
    static final String CITY = "network:ciudad";
    static Path cityFile() { var mc = Minecraft.getInstance(); String srv = mc.getCurrentServer() == null ? "local" : mc.getCurrentServer().ip.replaceAll("[^A-Za-z0-9.-]", "_"); return mc.gameDirectory.toPath().resolve("network-mapa-ciudad-" + srv + ".bin"); }
    static boolean cityLoaded, cityDirty;
    static long citySavedAt;
    static void loadCity() {
        if (cityLoaded) return;
        cityLoaded = true;
        try (var in = new java.io.DataInputStream(new java.util.zip.GZIPInputStream(Files.newInputStream(cityFile())))) {
            int n = in.readInt();
            Map<Long, int[]> m = CHUNKS.computeIfAbsent(CITY, k -> new HashMap<>());
            for (int i = 0; i < n; i++) { long k = in.readLong(); int[] c = new int[256]; for (int j = 0; j < 256; j++) c[j] = in.readInt(); m.putIfAbsent(k, c); }
        } catch (Exception ignored) { }   // none yet, or broken: it fills again as you walk
    }
    static void saveCity() {
        Map<Long, int[]> m = CHUNKS.get(CITY);
        if (m == null || !cityDirty) return;
        cityDirty = false; citySavedAt = net.minecraft.Util.getMillis();
        try (var out = new java.io.DataOutputStream(new java.util.zip.GZIPOutputStream(Files.newOutputStream(cityFile())))) {
            out.writeInt(m.size());
            for (var e : m.entrySet()) { out.writeLong(e.getKey()); for (int v : e.getValue()) out.writeInt(v); }
        } catch (Exception ignored) { }
    }

    /** The whole city, from the server (CityPicture), in parts: put in place of what was walked, and drawn again. */
    static final Map<Integer, String> PIC = new HashMap<>();
    static int picV = -1;
    static void cityPicture(com.google.gson.JsonObject o) {
        int v = NetClient.i(o, "v", 0), n = NetClient.i(o, "n", 1);
        if (v != picV) { PIC.clear(); picV = v; }
        PIC.put(NetClient.i(o, "i", 0), NetClient.s(o, "d", ""));
        if (PIC.size() < n) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(PIC.getOrDefault(i, ""));
        PIC.clear();
        try (var in = new java.io.DataInputStream(new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(sb.toString()))))) {
            loadCity();
            Map<Long, int[]> m = CHUNKS.computeIfAbsent(CITY, k -> new HashMap<>());
            int c = in.readInt();
            for (int i = 0; i < c; i++) { long k = in.readLong(); int[] a = new int[256]; for (int j = 0; j < 256; j++) a[j] = in.readInt(); m.put(k, a); }
            cityDirty = true; saveCity();
            if (CITY.equals(dim)) dim = "";   // (drawn again from it at the next tick)
        } catch (Exception ignored) { }
    }

    static void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (Files.exists(file())) for (String line : Files.readAllLines(file())) {
                String[] p = line.split(";", 5);
                if (p.length == 5) MARKS.add(new Mark(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), (int) Long.parseLong(p[3]), p[4]));
            }
        } catch (Exception ignored) { }    // a broken marks file shouldn't break the client
    }

    static void save() {
        StringBuilder b = new StringBuilder();
        for (Mark m : MARKS) b.append(m.dim).append(';').append(m.x).append(';').append(m.z).append(';').append(m.color & 0xFFFFFFFFL).append(';').append(m.name).append('\n');
        try { Files.writeString(file(), b); } catch (Exception ignored) { }
    }

    static List<Mark> marksHere() {
        load();
        List<Mark> out = new ArrayList<>();
        for (Mark m : MARKS) if (m.dim.equals(dim)) out.add(m);
        return out;
    }

    static void addMark(int x, int z) {
        load();
        int n = marksHere().size();
        MARKS.add(new Mark(dim, x, z, MARK_COLORS[n % MARK_COLORS.length], "MARCA " + (n + 1)));
        save();
    }

    /** One with its own name and colour, in a given world (a TV in the city, from wherever you are). */
    static void addMark(String d, int x, int z, int color, String name) {
        load();
        MARKS.removeIf(m -> m.dim.equals(d) && m.name.equals(name));   // (marked again: it moves, not doubles)
        MARKS.add(new Mark(d, x, z, color, name));
        save();
    }

    static boolean removeNear(int x, int z, double radius) {
        load();
        boolean hit = MARKS.removeIf(m -> m.dim.equals(dim) && Mth.square(m.x - x) + Mth.square(m.z - z) <= radius * radius);
        if (hit) save();
        return hit;
    }

    static void clearMarks() { load(); MARKS.removeIf(m -> m.dim.equals(dim)); save(); }

    static boolean usable(Minecraft mc) { return mc.level != null && mc.level.dimension() != Lobby.WORLD; }

    /** Called every client tick: recenters, samples a few chunks, uploads when changed. */
    static void tick(Minecraft mc) {
        if (mc.player == null || !usable(mc)) return;
        if (tex == null) { tex = new DynamicTexture(SIZE, SIZE, true); mc.getTextureManager().register(TEX, tex); }
        String d = mc.level.dimension().location().toString();
        if (d.equals(CITY)) { loadCity(); if (cityDirty && net.minecraft.Util.getMillis() - citySavedAt > 30000) saveCity(); }
        int px = mc.player.getBlockX(), pz = mc.player.getBlockZ();
        if (!d.equals(dim) || Math.abs(px - (ox + SIZE / 2)) > 320 || Math.abs(pz - (oz + SIZE / 2)) > 320) {
            dim = d; ox = (px & ~15) - SIZE / 2; oz = (pz & ~15) - SIZE / 2;
            NativeImage img = tex.getPixels();
            img.fillRect(0, 0, SIZE, SIZE, 0);
            for (var e : CHUNKS.computeIfAbsent(dim, k -> new HashMap<>()).entrySet()) paint(img, (int) (e.getKey() >> 32), (int) (long) e.getKey(), e.getValue());
            dirty = true;
        }
        int side = 2 * R + 1, ccx = px >> 4, ccz = pz >> 4;
        for (int i = 0; i < 6; i++) {
            int k = scan++ % (side * side);
            sample(mc, ccx + k % side - R, ccz + k / side - R);
        }
        if (dirty && --uploadIn <= 0) { tex.upload(); dirty = false; uploadIn = 10; }
    }

    /** A terminal found: everything around it that this game has loaded goes on the map at once. */
    static void reveal(Minecraft mc) {
        if (mc.player == null || !usable(mc) || tex == null) return;
        int cx = mc.player.getBlockX() >> 4, cz = mc.player.getBlockZ() >> 4;
        for (int dz = -16; dz <= 16; dz++) for (int dx = -16; dx <= 16; dx++) sample(mc, cx + dx, cz + dz);
    }

    static void sample(Minecraft mc, int cx, int cz) {
        if (!mc.level.hasChunk(cx, cz)) return;
        LevelChunk ch = mc.level.getChunk(cx, cz);
        if (ch.isEmpty()) return;
        int[] c = new int[256];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int y = ch.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            int yn = z > 0 ? ch.getHeight(Heightmap.Types.WORLD_SURFACE, x, z - 1) : y;
            int yw = x > 0 ? ch.getHeight(Heightmap.Types.WORLD_SURFACE, x - 1, z) : y;
            p.set((cx << 4) + x, y, (cz << 4) + z);
            var state = ch.getBlockState(p);
            MapColor mc2 = state.getMapColor(mc.level, p);
            if (mc2 == MapColor.NONE) continue;
            int slope = (y - yn) + (y - yw);
            int col = mc2.calculateRGBColor(slope > 0 ? MapColor.Brightness.HIGH : slope < 0 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL);
            if (slope < -2) col = mc2.calculateRGBColor(MapColor.Brightness.LOWEST);
            if (!state.getFluidState().isEmpty()) {   // deeper water reads darker
                int d = 0;
                while (d < 12 && !ch.getBlockState(p.move(0, -1, 0)).getFluidState().isEmpty()) d++;
                col = shade(col, 1f - d * 0.04f);
            }
            c[z * 16 + x] = col;
        }
        CHUNKS.computeIfAbsent(dim, k -> new HashMap<>()).put(((long) cx << 32) | (cz & 0xFFFFFFFFL), c);
        if (dim.equals(CITY)) cityDirty = true;
        paint(tex.getPixels(), cx, cz, c);
        dirty = true;
    }

    static int shade(int abgr, float k) {
        int b = (int) ((abgr >> 16 & 255) * k), g = (int) ((abgr >> 8 & 255) * k), r = (int) ((abgr & 255) * k);
        return 0xFF000000 | b << 16 | g << 8 | r;
    }

    static void paint(NativeImage img, int cx, int cz, int[] c) {
        int bx = (cx << 4) - ox, bz = (cz << 4) - oz;
        if (bx < 0 || bz < 0 || bx + 16 > SIZE || bz + 16 > SIZE) return;
        // the admin's look, per zone: each map keeps its own colours
        float hue = (float) MenuScreen.parse(NetClient.cfg.get("mapHue@" + dim), 0), sat = (float) MenuScreen.parse(NetClient.cfg.get("mapSat@" + dim), 1), con = (float) MenuScreen.parse(NetClient.cfg.get("mapCon@" + dim), 1);
        boolean plain = Math.abs(hue) < 0.5f && Math.abs(sat - 1) < 0.01f && Math.abs(con - 1) < 0.01f;
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int v = c[z * 16 + x];
            if (v == 0) { img.setPixelRGBA(bx + x, bz + z, 0); continue; }
            int argb = (v & 0xFF00FF00) | (v >> 16 & 0xFF) | (v & 0xFF) << 16;   // ABGR -> ARGB
            if (!plain) argb = Images.tint(new int[]{argb}, hue, sat, con)[0];
            img.setPixelRGBA(bx + x, bz + z, (argb & 0xFF00FF00) | (argb >> 16 & 0xFF) | (argb & 0xFF) << 16);
        }
    }

    /** The admin changed the map's colours: repaint everything we have. */
    static void recolor() {
        if (tex == null || ox == Integer.MIN_VALUE) return;
        NativeImage img = tex.getPixels();
        img.fillRect(0, 0, SIZE, SIZE, 0);
        for (var e : CHUNKS.computeIfAbsent(dim, k -> new HashMap<>()).entrySet()) paint(img, (int) (e.getKey() >> 32), (int) (long) e.getKey(), e.getValue());
        dirty = true;
    }

    /** Draws the map centered on world (cx, cz) at `scale` px per block, with players and marks. */
    static void draw(GuiGraphics g, int x, int y, int w, int h, double cx, double cz, float scale, boolean labels) {
        Minecraft mc = Minecraft.getInstance();
        g.fill(x, y, x + w, y + h, 0xFF0B0B0B);
        if (tex == null || ox == Integer.MIN_VALUE) return;
        DeckScreen.scissor(g, x, y, x + w, y + h);
        g.pose().pushPose();
        g.pose().translate(x + w / 2f - (float) (cx - ox) * scale, y + h / 2f - (float) (cz - oz) * scale, 0);
        g.pose().scale(scale, scale, 1);
        g.blit(TEX, 0, 0, 0, 0, SIZE, SIZE, SIZE, SIZE);
        g.pose().popPose();
        MapData.drawOverlay(g, x, y, w, h, cx, cz, scale, dim);
        MapData.drawPcs(g, x, y, w, h, cx, cz, scale, dim, labels);
        MapData.drawPeople(g, x, y, w, h, cx, cz, scale, dim, labels);
        long now = Util.getMillis();
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / 220.0);
        java.util.List<int[]> taken = new ArrayList<>();
        for (Mark m : marksHere()) {
            int sx = Math.round(x + w / 2f + (float) (m.x + 0.5 - cx) * scale), sy = Math.round(y + h / 2f + (float) (m.z + 0.5 - cz) * scale);
            int ring = 3 + Math.round(pulse * 3);
            g.renderOutline(sx - ring, sy - ring, ring * 2 + 1, ring * 2 + 1, Ui.alpha(m.color, 1 - pulse * 0.6f));
            g.fill(sx - 2, sy - 2, sx + 3, sy + 3, m.color);
            if (labels) {
                // stack labels of close marks instead of drawing them on top of each other
                int lw = mc.font.width(ClientEvents.vt(m.name)), ly = sy - 4;
                for (boolean clash = true; clash; ) {
                    clash = false;
                    for (int[] r : taken) if (sx + 6 < r[0] + r[2] && sx + 6 + lw > r[0] && ly < r[1] + 9 && ly + 9 > r[1]) { ly = r[1] + 10; clash = true; }
                }
                taken.add(new int[]{sx + 6, ly, lw});
                if (ly != sy - 4) g.fill(sx + 2, sy, sx + 6, sy + 1, m.color);
                g.drawString(mc.font, ClientEvents.vt(m.name), sx + 6, ly, m.color, true);
            }
        }
        for (Player p : mc.level.players()) {
            int sx = Math.round(x + w / 2f + (float) (p.getX() - cx) * scale), sy = Math.round(y + h / 2f + (float) (p.getZ() - cz) * scale);
            boolean me = p == mc.player;
            if (!me) continue;   // only you: friends and your clan are drawn with their face (MapData), nobody else shows on the map
            if (me) {
                // facing tick + pulsing halo
                double a = Math.toRadians(p.getYRot());
                for (int i = 2; i <= 7; i++) g.fill(sx - (int) Math.round(Math.sin(a) * i), sy + (int) Math.round(Math.cos(a) * i), sx - (int) Math.round(Math.sin(a) * i) + 1, sy + (int) Math.round(Math.cos(a) * i) + 1, 0xFFF4F4F2);
                int r = 4 + Math.round(pulse * 2);
                g.renderOutline(sx - r, sy - r, r * 2 + 1, r * 2 + 1, Ui.alpha(0xFFF4F4F2, 0.6f - pulse * 0.4f));
            }
            g.fill(sx - 2, sy - 2, sx + 3, sy + 3, me ? 0xFFF4F4F2 : 0xFF00E5FF);
            if (labels && !me) g.drawString(mc.font, ClientEvents.vt(p.getGameProfile().getName()), sx + 5, sy - 4, 0xFF00E5FF, true);
        }
        DeckScreen.unscissor(g);
    }
}
