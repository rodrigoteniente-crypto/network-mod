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

    /** Model m (1..5), or null if it cannot be read. */
    static Geo get(int m) {
        if (m < 1 || m > FILES.length) return null;
        if (ALL[m - 1] == null) try { ALL[m - 1] = new Geo(FILES[m - 1]); } catch (Exception e) { NetworkMod.LOG.warn("mochila {}: {}", FILES[m - 1], e.toString()); return null; }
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

    void render(PoseStack ps, MultiBufferSource buf, int light) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(tex));
        var pose = ps.last();
        for (float[] q : quads) for (int k = 0; k < 4; k++)
            vc.addVertex(pose, q[k * 5], q[k * 5 + 1], q[k * 5 + 2]).setColor(-1).setUv(q[k * 5 + 3], q[k * 5 + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, q[20], q[21], q[22]);
    }
}
