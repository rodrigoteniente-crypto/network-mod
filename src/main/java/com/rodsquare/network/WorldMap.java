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
    static final int SIZE = 1024, R = 10;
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
        boolean plain = Math.abs(hue) < 0.5f && Math.abs(sat - 1) < 0.01f && Math.abs(con - 1) < 0.01f, pozo = dim.equals("minecraft:overworld");
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int v = c[z * 16 + x];
            if (v == 0) { img.setPixelRGBA(bx + x, bz + z, 0); continue; }
            int argb = (v & 0xFF00FF00) | (v >> 16 & 0xFF) | (v & 0xFF) << 16;   // ABGR -> ARGB
            if (pozo) argb = blackRed(argb);
            if (!plain) argb = Images.tint(new int[]{argb}, hue, sat, con)[0];
            img.setPixelRGBA(bx + x, bz + z, (argb & 0xFF00FF00) | (argb >> 16 & 0xFF) | (argb & 0xFF) << 16);
        }
    }

    /** EL POZO's map: black to red by brightness; water goes almost black so the land reads at a glance. */
    static int blackRed(int argb) {
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        if (b > r + 20 && b > g) return 0xFF120306;
        float t = (0.3f * r + 0.59f * g + 0.11f * b) / 255f;
        t = Math.min(1, t * 1.15f);
        return 0xFF000000 | Math.round(7 + t * 248) << 16 | Math.round(7 + t * t * 24) << 8 | Math.round(7 + t * t * 54);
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
        g.enableScissor(x, y, x + w, y + h);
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
            if (!me && MapData.TRACKS.containsKey(p.getUUID().toString())) continue;   // friends are drawn with their face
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
        g.disableScissor();
    }
}
