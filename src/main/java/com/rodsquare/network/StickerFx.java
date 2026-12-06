package com.rodsquare.network;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.joml.Vector3f;

/**
 * Draws stickers on things, and finds where a click lands on them. A sticker lies on a face (of a flat thing: front or
 * back; of a block: any of the six) and is cut to it: on a flat thing only the squares its drawing fills take it, so
 * nothing hangs in the air. Smoothed, not blocky.
 */
public final class StickerFx extends RenderType {
    private StickerFx() { super("network_sticker_ctor", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false, () -> { }, () -> { }); }

    static final Function<ResourceLocation, RenderType> HD = Util.memoize(t -> RenderType.create("network_sticker", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1024, true, false,
        RenderType.CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER).setTextureState(new TextureStateShard(t, true, false))
            .setTransparencyState(NO_TRANSPARENCY).setCullState(NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(true)));

    /** A sticker's side, as a part of the thing's (a thing is one unit across). */
    static final float SIZE = 0.38f;
    /** Refunded purchases: their stickers are not drawn. */
    static final Set<Integer> REVOKED = new HashSet<>();
    /** The stickers on each person's notebook: {key, x, y, rot, id, face}. */
    static final Map<UUID, Object[][]> NOTEBOOKS = new HashMap<>();
    /** The one being placed, shown on the thing the notebook is looking at: {key, face, x, y, rot}. */
    static ItemStack ghostOn;
    static Object[] ghost;

    // a block's faces, seen from outside: where its top-left corner is, which way is right, which way is down, which way it faces
    static final float[][] O = {{0, 1, 1}, {1, 1, 0}, {1, 1, 1}, {0, 1, 0}, {0, 1, 0}, {0, 0, 1}};
    static final float[][] U = {{1, 0, 0}, {-1, 0, 0}, {0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {1, 0, 0}};
    static final float[][] V = {{0, -1, 0}, {0, -1, 0}, {0, -1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    static final float[][] N = {{0, 0, 1}, {0, 0, -1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
    static final long[] FULL = {-1L, -1L, -1L, -1L};
    static final Map<Item, long[]> MASKS = new HashMap<>();
    static final Map<AbstractTexture, Boolean> SMOOTH = new java.util.WeakHashMap<>();

    static boolean block(BakedModel m) { return m.isGui3d(); }
    static boolean can(BakedModel m) { return !m.isCustomRenderer(); }

    /** Which of a flat thing's 16 x 16 squares its drawing fills (bit = row * 16 + column, the row from the top). */
    static long[] mask(ItemStack st, BakedModel m) {
        if (block(m)) return FULL;
        return MASKS.computeIfAbsent(st.getItem(), k -> {
            long[] bits = new long[4];
            Set<Object> seen = new HashSet<>();
            for (var q : m.getQuads(null, null, net.minecraft.util.RandomSource.create(0))) {
                var c = q.getSprite().contents();
                if (!seen.add(c)) continue;
                for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++)
                    if (!c.isTransparent(0, x * c.width() / 16, y * c.height() / 16)) bits[(y * 16 + x) >> 6] |= 1L << ((y * 16 + x) & 63);
            }
            return bits;
        });
    }

    /** Square i (from the left, seen from outside), j (from the top) of a face. On the back of a flat thing the drawing is the other way round. */
    static boolean filled(long[] m, int f, int i, int j) {
        if (i < 0 || j < 0 || i > 15 || j > 15) return false;
        int b = j * 16 + (f == 1 && m != FULL ? 15 - i : i);
        return (m[b >> 6] >> (b & 63) & 1) != 0;
    }

    static float[] origin(int f, boolean flat) { return flat ? new float[]{O[f][0], 1, f == 0 ? 0.5f + 1 / 32f : 0.5f - 1 / 32f} : O[f]; }

    static RenderType type(String key) {
        Images.Img img = Images.get(key);
        if (img == null) return null;
        ResourceLocation rl = Images.texture(img, 0, 0, 1, 1);
        AbstractTexture t = Minecraft.getInstance().getTextureManager().getTexture(rl);
        if (SMOOTH.put(t, true) == null) {   // smoothed wherever it is drawn, and nothing repeats past its edge
            t.setFilter(true, false);
            com.mojang.blaze3d.platform.GlStateManager._texParameter(3553, 10242, 33071);
            com.mojang.blaze3d.platform.GlStateManager._texParameter(3553, 10243, 33071);
        }
        return HD.apply(rl);
    }

    public static void item(ItemStack st, PoseStack ps, MultiBufferSource buf, int light, BakedModel model) {
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        boolean g = st == ghostOn && ghost != null;
        if (cd == null && !g) return;
        if (cd != null && cd.contains(Stickers.STICKER)) {   // a loose sticker looks like itself
            String k = cd.getUnsafe().getCompound(Stickers.STICKER).getString("k");
            for (int f = 0; f < 2; f++) face(ps.last(), buf, light, k, origin(f, true), U[f], V[f], N[f], FULL, f, 0.5f, 0.5f, 1, 1, 0, 0.002f);
            return;
        }
        if (!can(model) || !g && !cd.contains(Stickers.TAG)) return;
        boolean flat = !block(model);
        long[] m = mask(st, model);
        int n = 0;
        if (cd != null && cd.contains(Stickers.TAG)) {
            ListTag l = cd.getUnsafe().getList(Stickers.TAG, 10);
            for (; n < l.size(); n++) {
                CompoundTag c = l.getCompound(n);
                int f = Math.min(flat ? 1 : 5, c.getInt("f"));
                if (!REVOKED.contains(c.getInt("p"))) face(ps.last(), buf, light, c.getString("k"), origin(f, flat), U[f], V[f], N[f], m, f, c.getFloat("x"), c.getFloat("y"), SIZE, SIZE, c.getFloat("r"), 0.002f + n * 0.0007f);
            }
        }
        if (g) { int f = (Integer) ghost[1]; face(ps.last(), buf, light, (String) ghost[0], origin(f, flat), U[f], V[f], N[f], m, f, (Float) ghost[2], (Float) ghost[3], SIZE, SIZE, (Float) ghost[4], 0.002f + n * 0.0007f); }
    }

    /**
     * One sticker on a face: its middle at cu, cv (0..1 across and down the face), su by sv of the face, turned rot degrees.
     * Drawn square by square of the face's 16 x 16, only on the filled ones: cut to the face and to the thing's drawing.
     */
    static void face(PoseStack.Pose pose, MultiBufferSource buf, int light, String key, float[] o, float[] u, float[] v, float[] n, long[] mask, int f, float cu, float cv, float su, float sv, float rot, float lift) {
        RenderType rt = type(key);
        if (rt == null) return;
        VertexConsumer vc = buf.getBuffer(rt);
        float cos = (float) Math.cos(Math.toRadians(rot)), sin = (float) Math.sin(Math.toRadians(rot));
        float reach = (Math.abs(cos) + Math.abs(sin)) / 2;
        int i0 = Math.max(0, (int) Math.floor((cu - su * reach) * 16)), i1 = Math.min(15, (int) Math.floor((cu + su * reach) * 16));
        int j0 = Math.max(0, (int) Math.floor((cv - sv * reach) * 16)), j1 = Math.min(15, (int) Math.floor((cv + sv * reach) * 16));
        float[] s = new float[4], t = new float[4];
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            if (!filled(mask, f, i, j)) continue;
            float[][] c = {{i / 16f, j / 16f}, {i / 16f, (j + 1) / 16f}, {(i + 1) / 16f, (j + 1) / 16f}, {(i + 1) / 16f, j / 16f}};
            boolean in = false;
            for (int k = 0; k < 4; k++) {
                float du = (c[k][0] - cu) / su, dv = (c[k][1] - cv) / sv;
                s[k] = du * cos + dv * sin + 0.5f; t[k] = -du * sin + dv * cos + 0.5f;
            }
            if (Math.max(Math.max(s[0], s[1]), Math.max(s[2], s[3])) > 0 && Math.min(Math.min(s[0], s[1]), Math.min(s[2], s[3])) < 1
                && Math.max(Math.max(t[0], t[1]), Math.max(t[2], t[3])) > 0 && Math.min(Math.min(t[0], t[1]), Math.min(t[2], t[3])) < 1) in = true;
            if (!in) continue;
            for (int k = 0; k < 4; k++)
                vc.addVertex(pose, o[0] + u[0] * c[k][0] + v[0] * c[k][1] + n[0] * lift, o[1] + u[1] * c[k][0] + v[1] * c[k][1] + n[1] * lift, o[2] + u[2] * c[k][0] + v[2] * c[k][1] + n[2] * lift)
                    .setColor(-1).setUv(s[k], t[k]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n[0], n[1], n[2]);
        }
    }

    /** Where a ray (from, towards; in the thing's own space) first meets a filled square of one of its faces: {face, u, v}, or null. */
    static float[] pick(Vector3f from, Vector3f dir, boolean flat, long[] mask) {
        float[] best = null;
        float bt = Float.MAX_VALUE;
        for (int f = 0; f < (flat ? 2 : 6); f++) {
            float[] o = origin(f, flat), n = N[f];
            float dn = dir.x * n[0] + dir.y * n[1] + dir.z * n[2];
            if (dn >= -1e-6f) continue;   // it faces away
            float t = ((o[0] - from.x) * n[0] + (o[1] - from.y) * n[1] + (o[2] - from.z) * n[2]) / dn;
            float hx = from.x + dir.x * t - o[0], hy = from.y + dir.y * t - o[1], hz = from.z + dir.z * t - o[2];
            float u = hx * U[f][0] + hy * U[f][1] + hz * U[f][2], v = hx * V[f][0] + hy * V[f][1] + hz * V[f][2];
            if (u < 0 || u >= 1 || v < 0 || v >= 1 || t >= bt || !filled(mask, f, (int) (u * 16), (int) (v * 16))) continue;
            bt = t; best = new float[]{f, u, v};
        }
        return best;
    }
}
