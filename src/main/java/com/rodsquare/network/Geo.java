package com.rodsquare.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The backpacks the shop sells: models in Bedrock's format (cubes with their own turns and per-face pictures), read once
 * and drawn as plain quads in the body's space. The models are from Modern Backpacks by nokosse (GPL-3.0): see bags/CREDITS.txt.
 */
final class Geo {
    static final String[] FILES = {"day", "olive", "hiking", "military", "raid"};
    static final String[] NAMES = {"DE DÍA", "MILITAR MEDIANA", "DE MONTAÑA", "MILITAR GRANDE", "DE ASALTO"};
    static final int[] PRICES = {20, 40, 40, 60, 60};
    static final Geo[] ALL = new Geo[FILES.length];

    /** Each quad: four corners (the body's space, sixteenths already divided), their picture's corners, its normal. */
    final List<float[]> quads = new ArrayList<>();
    final ResourceLocation tex;
    float[] box;
    /** {x0, y0, z0, x1, y1, z1} of all its corners. */
    float[] bounds() {
        if (box != null) return box;
        float[] b = {1e9f, 1e9f, 1e9f, -1e9f, -1e9f, -1e9f};
        for (float[] q : quads) for (int k = 0; k < 4; k++) for (int c = 0; c < 3; c++) { b[c] = Math.min(b[c], q[k * 5 + c]); b[c + 3] = Math.max(b[c + 3], q[k * 5 + c]); }
        if (quads.isEmpty()) b = new float[]{0, 0, 0, 1, 1, 1};
        return box = b;
    }

    /** Model m (1..5), or null if it cannot be read. */
    static Geo get(int m) {
        if (m < 1 || m > FILES.length) return null;
        if (ALL[m - 1] == null) try { ALL[m - 1] = new Geo(FILES[m - 1]); ALL[m - 1].surfaces(); } catch (Exception e) { NetworkMod.LOG.warn("mochila {}: {}", FILES[m - 1], e.toString()); return null; }
        return ALL[m - 1];
    }

    static float[] f3(JsonArray a) { return a == null ? new float[3] : new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()}; }
    /** Turned about a point, as Blockbench does it (the file's x is mirrored, and so are its turns about x and y). */
    static Matrix4f turn(Matrix4f m, float[] pivot, float[] rot) {
        if (rot[0] == 0 && rot[1] == 0 && rot[2] == 0) return m;
        return m.translate(-pivot[0], pivot[1], pivot[2]).rotateZ((float) Math.toRadians(rot[2])).rotateY((float) Math.toRadians(-rot[1])).rotateX((float) Math.toRadians(-rot[0])).translate(pivot[0], -pivot[1], -pivot[2]);
    }

    Geo(String name) throws Exception {
        tex = ResourceLocation.fromNamespaceAndPath("network", "textures/bags/" + name + ".png");
        JsonObject g;
        try (var in = Minecraft.getInstance().getResourceManager().open(ResourceLocation.fromNamespaceAndPath("network", "bags/" + name + ".geo.json"))) {
            g = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        }
        float tw = g.getAsJsonObject("description").get("texture_width").getAsFloat(), th = g.getAsJsonObject("description").get("texture_height").getAsFloat();
        Map<String, Matrix4f> bones = new HashMap<>();
        for (var be : g.getAsJsonArray("bones")) {
            JsonObject b = be.getAsJsonObject();
            Matrix4f m = new Matrix4f(b.has("parent") && bones.containsKey(b.get("parent").getAsString()) ? bones.get(b.get("parent").getAsString()) : new Matrix4f());
            turn(m, f3(b.getAsJsonArray("pivot")), f3(b.getAsJsonArray("rotation")));
            bones.put(b.get("name").getAsString(), m);
            if (b.has("poly_mesh")) {   // the rounded parts: free polygons (the top, the corners), left out before and so the backpacks had holes and lost their shape
                JsonObject pm = b.getAsJsonObject("poly_mesh");
                JsonArray pos = pm.getAsJsonArray("positions"), nor = pm.getAsJsonArray("normals"), uvs = pm.getAsJsonArray("uvs");
                boolean norm = pm.has("normalized_uvs") && pm.get("normalized_uvs").getAsBoolean();
                for (var pe : pm.getAsJsonArray("polys")) {
                    JsonArray poly = pe.getAsJsonArray();
                    if (poly.size() < 3) continue;
                    float[] q = new float[4 * 5 + 3];
                    Vector3f fn = new Vector3f();
                    for (int k = 0; k < 4; k++) {
                        JsonArray v = poly.get(Math.min(k, poly.size() - 1)).getAsJsonArray();   // (a triangle: its last corner twice)
                        float[] pp = f3(pos.get(v.get(0).getAsInt()).getAsJsonArray()), uu = {uvs.get(v.get(2).getAsInt()).getAsJsonArray().get(0).getAsFloat(), uvs.get(v.get(2).getAsInt()).getAsJsonArray().get(1).getAsFloat()};
                        Vector3f p = m.transformPosition(new Vector3f(-pp[0], pp[1], pp[2]));
                        q[k * 5] = -p.x / 16; q[k * 5 + 1] = (24 - p.y) / 16; q[k * 5 + 2] = p.z / 16;
                        q[k * 5 + 3] = norm ? uu[0] : uu[0] / tw; q[k * 5 + 4] = norm ? 1 - uu[1] : uu[1] / th;   // (normalized: counted from the bottom)
                        if (nor != null && v.size() > 1 && v.get(1).getAsInt() < nor.size()) { float[] nn = f3(nor.get(v.get(1).getAsInt()).getAsJsonArray()); Vector3f t = m.transformDirection(new Vector3f(-nn[0], nn[1], nn[2])); fn.add(-t.x, -t.y, t.z); }
                    }
                    Vector3f a = new Vector3f(q[5] - q[0], q[6] - q[1], q[7] - q[2]), bb = new Vector3f(q[10] - q[0], q[11] - q[1], q[12] - q[2]);
                    Vector3f n = bb.cross(a).normalize();
                    if (!Float.isFinite(n.x)) continue;
                    if (fn.lengthSquared() > 0 && n.dot(fn) < 0) n.negate();   // facing the way the file says
                    q[20] = n.x; q[21] = n.y; q[22] = n.z;
                    quads.add(q);
                }
            }
            if (b.has("cubes")) for (var ce : b.getAsJsonArray("cubes")) {
                JsonObject c = ce.getAsJsonObject();
                float[] o = f3(c.getAsJsonArray("origin")), s = f3(c.getAsJsonArray("size"));
                float inf = c.has("inflate") ? c.get("inflate").getAsFloat() : 0;
                Matrix4f cm = turn(new Matrix4f(m), f3(c.getAsJsonArray("pivot")), f3(c.getAsJsonArray("rotation")));
                float x0 = -(o[0] + s[0]) - inf, x1 = -o[0] + inf, y0 = o[1] - inf, y1 = o[1] + s[1] + inf, z0 = o[2] - inf, z1 = o[2] + s[2] + inf;
                // each face from its top-left corner round, as someone looking at it from outside sees it
                float[][][] faces = {
                    {{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}},   // north
                    {{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}},   // south
                    {{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}},   // east
                    {{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}},   // west
                    {{x1, y1, z1}, {x0, y1, z1}, {x0, y1, z0}, {x1, y1, z0}},   // up
                    {{x1, y0, z0}, {x0, y0, z0}, {x0, y0, z1}, {x1, y0, z1}}};  // down
                String[] keys = {"north", "south", "east", "west", "up", "down"};
                float w = (float) Math.floor(s[0]), h = (float) Math.floor(s[1]), d = (float) Math.floor(s[2]);
                for (int f = 0; f < 6; f++) {
                    float u, v, us, vs;
                    if (c.get("uv").isJsonObject()) {
                        JsonObject fo = c.getAsJsonObject("uv").getAsJsonObject(keys[f]);
                        if (fo == null) continue;
                        u = fo.getAsJsonArray("uv").get(0).getAsFloat(); v = fo.getAsJsonArray("uv").get(1).getAsFloat();
                        us = fo.getAsJsonArray("uv_size").get(0).getAsFloat(); vs = fo.getAsJsonArray("uv_size").get(1).getAsFloat();
                    } else {   // one corner for the whole box, unfolded the usual way
                        float bu = c.getAsJsonArray("uv").get(0).getAsFloat(), bv = c.getAsJsonArray("uv").get(1).getAsFloat();
                        switch (f) {
                            case 0 -> { u = bu + d; v = bv + d; us = w; vs = h; }
                            case 1 -> { u = bu + d + w + d; v = bv + d; us = w; vs = h; }
                            case 2 -> { u = bu; v = bv + d; us = d; vs = h; }
                            case 3 -> { u = bu + d + w; v = bv + d; us = d; vs = h; }
                            case 4 -> { u = bu + d + w; v = bv + d; us = -w; vs = -d; }
                            default -> { u = bu + d + w + w; v = bv; us = -w; vs = d; }
                        }
                    }
                    if (us == 0) us = 0.01f; if (vs == 0) vs = 0.01f;   // a face with no picture area is one texel stretched (Blockbench draws it so): skipped, it left holes
                    float[] q = new float[4 * 5 + 3];
                    float[][] uv = {{u, v}, {u + us, v}, {u + us, v + vs}, {u, v + vs}};
                    Vector3f[] p = new Vector3f[4];
                    for (int k = 0; k < 4; k++) {
                        p[k] = cm.transformPosition(new Vector3f(faces[f][k][0], faces[f][k][1], faces[f][k][2]));
                        q[k * 5] = -p[k].x / 16; q[k * 5 + 1] = (24 - p[k].y) / 16; q[k * 5 + 2] = p[k].z / 16;   // to the body's space: y down from the shoulders
                        q[k * 5 + 3] = uv[k][0] / tw; q[k * 5 + 4] = uv[k][1] / th;
                    }
                    Vector3f a = new Vector3f(q[5] - q[0], q[6] - q[1], q[7] - q[2]), bb = new Vector3f(q[15] - q[0], q[16] - q[1], q[17] - q[2]);
                    Vector3f n = bb.cross(a).normalize();
                    if (!Float.isFinite(n.x)) continue;
                    q[20] = n.x; q[21] = n.y; q[22] = n.z;
                    quads.add(q);
                }
            }
        }
    }

    /** How far in from its outermost back the model's back really is at (x, y), in its space (0.73): a patch sits on what is there, not in the air over it. 0 where nothing is behind. */
    float sink(float x, float y, float zOut) {
        float best = -1e9f;
        for (float[] q : quads) {
            if (q[22] < 0.5f) continue;   // faces looking back only
            float ax = Math.min(Math.min(q[0], q[5]), Math.min(q[10], q[15])), bx = Math.max(Math.max(q[0], q[5]), Math.max(q[10], q[15]));
            float ay = Math.min(Math.min(q[1], q[6]), Math.min(q[11], q[16])), by = Math.max(Math.max(q[1], q[6]), Math.max(q[11], q[16]));
            if (x < ax || x > bx || y < ay || y > by) continue;
            best = Math.max(best, (q[2] + q[7] + q[12] + q[17]) / 4);
        }
        return best < -1e8f ? 0 : best - zOut;
    }
    StickerFx.Surf surf, side;
    /** Its back (top half, bottom half) and its two sides, as on your own backpack: worked out from the model's outline (straps over the chest left out). */
    void surfaces() {
        float x0 = 1e9f, x1 = -1e9f, y0 = 1e9f, y1 = -1e9f, z0 = 1e9f, z1 = -1e9f;
        for (float[] q : quads) for (int k = 0; k < 4; k++) {
            float x = q[k * 5], y = q[k * 5 + 1], z = q[k * 5 + 2];
            if (z < 2f / 16) continue;
            x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); z0 = Math.min(z0, z); z1 = Math.max(z1, z);
        }
        if (x0 > x1) { surf = Backpack.SURF; side = Backpack.SIDE; return; }
        float e = 0.05f / 16, ym = (y0 + y1) / 2, w = x1 - x0, dz = z1 - z0;
        float[][] o = {{x1, y0, z1 + e}, {x1, ym, z1 + e}, {x1 + e, ym, z0}, {x0 - e, ym, z1}}, u = {{-w, 0, 0}, {-w, 0, 0}, {0, 0, dz}, {0, 0, -dz}};
        float[][] v = {{0, ym - y0, 0}, {0, y1 - ym, 0}, {0, y1 - ym, 0}, {0, y1 - ym, 0}}, n = {{0, 0, 1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}};
        surf = new StickerFx.Surf(o, u, v, n, StickerFx.FULL, 3.6f / 16, false);
        side = new StickerFx.Surf(o, u, v, n, StickerFx.FULL, 2.4f / 16, false);
    }

    /** Model m small and turning, for a square of the inventory. */
    static void icon(net.minecraft.client.gui.GuiGraphics g, int m, float cx, float cy, float size) { icon(g, m, cx, cy, size, null); }
    /** A backpack thing: the model with what it has on, one setup after another. */
    static void icon(net.minecraft.client.gui.GuiGraphics g, net.minecraft.world.item.ItemStack st, float cx, float cy, float size) {
        icon(g, StickerScreen.data(st).getInt(Stickers.BAGSKIN), cx, cy, size, on(st));
    }
    /** What a backpack thing has on: its setups, one after another. */
    static Object[][] on(net.minecraft.world.item.ItemStack st) {
        var bd = StickerScreen.data(st).getCompound(Stickers.BAGDATA);
        List<net.minecraft.nbt.ListTag> v = new ArrayList<>();
        for (int q = 1; q <= 5; q++) { var l = bd.getList("p" + q, 10); if (!l.isEmpty()) v.add(l); }
        return v.isEmpty() ? null : StickerScreen.placed(NetClient.G.toJsonTree(Stickers.plain(v.get((int) (net.minecraft.Util.getMillis() / 2500 % v.size())))).getAsJsonArray());
    }

    /**
     * A backpack taken out (leather underneath): the backpack itself wherever the game draws the thing. In a square of the
     * inventory, turning, with a soft white glow behind it that stays inside its square.
     */
    static boolean item(net.minecraft.world.item.ItemStack st, net.minecraft.world.item.ItemDisplayContext ctx, boolean left, PoseStack ps, MultiBufferSource buf, int light, net.minecraft.client.resources.model.BakedModel model) {
        Geo geo = get(StickerScreen.data(st).getInt(Stickers.BAGSKIN));
        if (geo == null) return false;
        boolean gui = ctx == net.minecraft.world.item.ItemDisplayContext.GUI;
        ps.pushPose();
        model.applyTransform(ctx, ps, left);
        ps.translate(-0.5f, -0.5f, -0.5f);
        if (gui) {
            VertexConsumer gl = buf.getBuffer(RenderType.lightning());
            Matrix4f m = ps.last().pose();
            float c = 0.5f, r = 0.54f;
            for (int k = 0; k < 16; k++) {
                double a0 = k * Math.PI / 8, a1 = (k + 1) * Math.PI / 8;
                float x0 = c + r * (float) Math.cos(a0), y0 = c + r * (float) Math.sin(a0), x1 = c + r * (float) Math.cos(a1), y1 = c + r * (float) Math.sin(a1);
                gl.addVertex(m, c, c, 0).setColor(0xD8FFFFFF); gl.addVertex(m, c, c, 0).setColor(0xD8FFFFFF);   // (both ways round: whichever way it faces after the square's mirror, it shows)
                gl.addVertex(m, x1, y1, 0).setColor(0x00FFFFFF); gl.addVertex(m, x0, y0, 0).setColor(0x00FFFFFF);
                gl.addVertex(m, c, c, 0).setColor(0xD8FFFFFF); gl.addVertex(m, x0, y0, 0).setColor(0x00FFFFFF);
                gl.addVertex(m, x1, y1, 0).setColor(0x00FFFFFF); gl.addVertex(m, c, c, 0).setColor(0xD8FFFFFF);
            }
            com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();   // (drawn when the square is done, before the game puts its own light back)
        }
        float[] b = geo.bounds();
        float ext = Math.max(b[4] - b[1] + 0.25f * (b[5] - b[2]), (float) Math.hypot(b[3] - b[0], b[5] - b[2])), k = (gui ? 0.74f : 0.75f) / Math.max(0.1f, ext);
        ps.translate(0.5f, 0.5f, 0.5f);
        ps.scale(k, k, k);
        if (gui) { ps.mulPose(com.mojang.math.Axis.XP.rotation(0.25f)); ps.mulPose(com.mojang.math.Axis.YP.rotation(net.minecraft.Util.getMillis() / 1500f)); }   // (turning only in a square; in the hand or on the ground it keeps still)
        ps.translate(-(b[0] + b[3]) / 2, -(b[1] + b[4]) / 2, -(b[2] + b[5]) / 2);
        int lt = gui ? 0xF000F0 : light;
        geo.render(ps, buf, lt);
        Object[][] on = on(st);
        if (on != null && on.length > 0) Backpack.worn = geo; Backpack.dress(ps, buf, lt, on, 0, 0, net.minecraft.Util.getMillis() / 50f, geo.surf, geo.side); Backpack.worn = null;
        ps.popPose();
        return true;
    }
    static void icon(net.minecraft.client.gui.GuiGraphics g, int m, float cx, float cy, float size, Object[][] on) {
        Geo geo = get(m);
        if (geo == null) return;
        g.flush();
        var ps = g.pose();
        ps.pushPose();
        float[] b = geo.bounds();   // fitted: every model as big as the box, whatever its own size, its middle in the middle
        float ext = Math.max(b[4] - b[1] + 0.25f * (b[5] - b[2]), (float) Math.hypot(b[3] - b[0], b[5] - b[2])), k = size / Math.max(0.1f, ext);   // (turning, its widest is the diagonal; tilted, the depth adds to the height)
        ps.translate(cx, cy, 300);
        ps.scale(k, k, -k);
        ps.mulPose(com.mojang.math.Axis.XP.rotation(-0.25f));
        ps.mulPose(com.mojang.math.Axis.YP.rotation(net.minecraft.Util.getMillis() / 1500f + (float) Math.PI + 0.5f));
        ps.translate(-(b[0] + b[3]) / 2, -(b[1] + b[4]) / 2, -(b[2] + b[5]) / 2);
        com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
        geo.render(ps, g.bufferSource(), 0xF000F0);
        if (on != null && on.length > 0) Backpack.worn = geo; Backpack.dress(ps, g.bufferSource(), 0xF000F0, on, 0, 0, net.minecraft.Util.getMillis() / 50f, geo.surf, geo.side); Backpack.worn = null;
        g.flush();
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        ps.popPose();
    }

    void render(PoseStack ps, MultiBufferSource buf, int light) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(tex));
        var pose = ps.last();
        for (float[] q : quads) for (int k = 0; k < 4; k++)
            vc.addVertex(pose, q[k * 5], q[k * 5 + 1], q[k * 5 + 2]).setColor(-1).setUv(q[k * 5 + 3], q[k * 5 + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, q[20], q[21], q[22]);
    }
}
