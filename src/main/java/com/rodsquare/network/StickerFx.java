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
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Draws stickers: on the flat things you hold (both faces) and on the back of a notebook's lid. Sharp, not blocky. */
public final class StickerFx extends RenderType {
    private StickerFx() { super("network_sticker_ctor", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false, () -> { }, () -> { }); }

    /** As the game's cut-out for entities, but the picture is smoothed: a 256 px sticker on a small thing stays clean. */
    static final Function<ResourceLocation, RenderType> HD = Util.memoize(t -> RenderType.create("network_sticker", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, true, false,
        RenderType.CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER).setTextureState(new TextureStateShard(t, true, false))
            .setTransparencyState(NO_TRANSPARENCY).setCullState(NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(true)));

    /** Refunded purchases: their stickers are not drawn. */
    static final Set<Integer> REVOKED = new HashSet<>();
    /** The stickers on each person's notebook: {key, x, y, rot, size}. */
    static final Map<UUID, Object[][]> NOTEBOOKS = new HashMap<>();

    public static void item(ItemStack st, PoseStack ps, MultiBufferSource buf, int light, BakedModel model) {
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd == null || !cd.contains(Stickers.TAG) || model.isGui3d() || model.isCustomRenderer()) return;
        ListTag l = cd.getUnsafe().getList(Stickers.TAG, 10);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            if (REVOKED.contains(c.getInt("p"))) continue;
            float z = (0.5f + i * 0.0006f) / 16;   // each one a hair over the one before
            quad(ps.last(), buf, light, c.getString("k"), c.getFloat("x"), 1 - c.getFloat("y"), 1, 1, c.getFloat("r"), c.getFloat("s"), 0.5f + z + 0.002f, false);
            quad(ps.last(), buf, light, c.getString("k"), c.getFloat("x"), 1 - c.getFloat("y"), 1, 1, c.getFloat("r"), c.getFloat("s"), 0.5f - z - 0.002f, true);
        }
    }

    /** One sticker on a plane facing +z (or -z: back): its middle at cx, cy; y grows upwards; w, h are the plane's size for one unit of the sticker's. */
    static void quad(PoseStack.Pose pose, MultiBufferSource buf, int light, String key, float cx, float cy, float w, float h, float rot, float size, float z, boolean back) {
        Images.Img img = Images.get(key);
        if (img == null) return;
        VertexConsumer vc = buf.getBuffer(HD.apply(Images.texture(img, 0, 0, 1, 1)));
        float hs = size / 2, cos = (float) Math.cos(Math.toRadians(rot)), sin = (float) Math.sin(Math.toRadians(rot));
        float[][] q = {{-hs, hs, 0, 0}, {-hs, -hs, 0, 1}, {hs, -hs, 1, 1}, {hs, hs, 1, 0}};
        for (float[] v : q) {
            float x = (v[0] * cos - v[1] * sin) * w, y = (v[0] * sin + v[1] * cos) * h;
            vc.addVertex(pose, cx + x, cy + y, z).setColor(-1).setUv(back ? 1 - v[2] : v[2], v[3]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, back ? -1 : 1);
        }
    }
}
