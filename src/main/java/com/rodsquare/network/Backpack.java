package com.rodsquare.network;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Everyone wears a backpack: it is the excuse for the inventory. Grey, in two blocks with a band, drawn on every player's back. */
public final class Backpack extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("network", "backpack_dyn");
    static boolean ready;
    final ModelPart bag, c1, c2;

    Backpack(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);   // (null: only its model, for the preview)
        MeshDefinition md = new MeshDefinition();
        var root = md.getRoot();
        // the default one: a wide grey body, a narrower top on it, a dark band round the body
        var bag = root.addOrReplaceChild("bag", CubeListBuilder.create()
            .texOffs(0, 0).addBox(-4f, 6f, 2f, 8f, 5f, 3f)
            .texOffs(0, 8).addBox(-3.5f, 1f, 2f, 7f, 5f, 3f)
            .texOffs(0, 16).addBox(-4.2f, 7f, 1.9f, 8.4f, 1f, 3.3f), PartPose.ZERO);
        // two charms hanging from its bottom corners, to try: each a thread and a little block
        bag.addOrReplaceChild("c1", CubeListBuilder.create().texOffs(32, 16).addBox(-0.25f, 0f, -0.25f, 0.5f, 2f, 0.5f).texOffs(32, 0).addBox(-1f, 2f, -0.5f, 2f, 2f, 1f), PartPose.offset(-3f, 11f, 4.6f));
        bag.addOrReplaceChild("c2", CubeListBuilder.create().texOffs(32, 16).addBox(-0.25f, 0f, -0.25f, 0.5f, 3f, 0.5f).texOffs(32, 8).addBox(-0.75f, 3f, -0.75f, 1.5f, 1.5f, 1.5f), PartPose.offset(3f, 11f, 4.6f));
        this.bag = LayerDefinition.create(md, 64, 32).bakeRoot().getChild("bag");
        c1 = this.bag.getChild("c1"); c2 = this.bag.getChild("c2");
    }

    /** Painted once, in code: greys for the bag (rows 0-15), the band's dark (16-23); to the right the charms' red, yellow and thread. */
    static void paint() {
        if (ready) return;
        NativeImage img = new NativeImage(64, 32, true);
        for (int x = 0; x < 64; x++) for (int y = 0; y < 32; y++) {   // ABGR
            int c = x >= 32 ? (y < 8 ? 0xFF3D1FFF : y < 16 ? 0xFF3FD2FF : 0xFFE0E0E0) : y < 16 ? 0xFF2E2E2E : 0xFF161616;
            img.setPixelRGBA(x, y, c);
        }
        Minecraft.getInstance().getTextureManager().register(TEX, new DynamicTexture(img));
        ready = true;
    }

    // where patches go: the back of its top and of its body (the model's units, y down; both face away from the wearer)
    static final StickerFx.Surf SURF = new StickerFx.Surf(
        new float[][]{{3.5f / 16, 1f / 16, 5f / 16}, {4f / 16, 6f / 16, 5f / 16}, {4f / 16, 6f / 16, 2f / 16}, {-4f / 16, 6f / 16, 5f / 16}},   // (each from the corner that is on your left as you look at that face: the other way round they came out mirrored)
        new float[][]{{-7f / 16, 0, 0}, {-8f / 16, 0, 0}, {0, 0, 3f / 16}, {0, 0, -3f / 16}},
        new float[][]{{0, 5f / 16, 0}, {0, 5f / 16, 0}, {0, 5f / 16, 0}, {0, 5f / 16, 0}},
        new float[][]{{0, 0, 1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}}, StickerFx.FULL, 3.6f / 16, false);   // top, body, and the body's two sides (charms hang there too)
    /** The same faces, for a patch on a side: smaller, so it fits the narrow side whole. */
    static final StickerFx.Surf SIDE = new StickerFx.Surf(SURF.o(), SURF.u(), SURF.v(), SURF.n(), StickerFx.FULL, 2.4f / 16, false);
    /** Each wearer's charms swinging: {angle back, its speed, angle sideways, its speed, last forward speed, last side speed, when}. */
    static final java.util.Map<java.util.UUID, float[]> SWING = new java.util.HashMap<>();

    /** The patches and charms on it (pose: the bag's own space). charm angles: back and sideways, in radians. */
    static void dress(PoseStack ps, MultiBufferSource buf, int light, Object[][] l, float back, float side, float age) {
        if (l == null) return;
        for (int i = 0; i < l.length; i++) {
            Object[] e = l[i];
            RenderType rt = StickerFx.type((String) e[0]);
            if (rt == null) continue;
            int f = Math.max(0, Math.min(3, (Integer) e[5]));
            StickerFx.shine = StickerFx.holo((Integer) e[4]);
            if ((Integer) e[6] == 1) for (int ps2 = 0; ps2 < 2; ps2++) {   // the patch, then its light on top
                RenderType use = ps2 == 0 ? rt : StickerFx.light((String) e[0]);
                if (use == null) break;
                StickerFx.pass = ps2 == 0 ? 0 : StickerFx.shine ? 1 : 2;
                StickerFx.patch(ps.last(), buf.getBuffer(use), light, f >= 2 ? SIDE : SURF, f, (Float) e[1], (Float) e[2], (Float) e[3], ((f == 1 ? 0.22f : 0.03f) + ps2 * 0.06f) / 16);
                StickerFx.pass = 0;
            }
            else {   // a charm: a short thread from where it was put, the picture hanging from it
                float[] o = SURF.o()[f], u = SURF.u()[f], v = SURF.v()[f];
                float x = (Float) e[1], y = (Float) e[2];
                ps.pushPose();
                float[] nn = SURF.n()[f];
                ps.translate(o[0] + u[0] * x + v[0] * y + nn[0] * 0.35f / 16, o[1] + u[1] * x + v[1] * y, o[2] + u[2] * x + v[2] * y + nn[2] * 0.35f / 16);
                if (nn[0] != 0) ps.mulPose(com.mojang.math.Axis.YP.rotation(nn[0] > 0 ? 1.5708f : -1.5708f));
                float k = 0.8f + 0.25f * (float) Math.sin(i * 2.1f);   // each a little differently
                ps.mulPose(com.mojang.math.Axis.XP.rotation(-back * k));
                ps.mulPose(com.mojang.math.Axis.ZP.rotation(side * k + (float) Math.sin(age * 0.05f + i) * 0.04f));
                ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees((Float) e[3]));
                var pose = ps.last();
                var th = buf.getBuffer(RenderType.entityCutoutNoCull(TEX));
                float w = 0.15f / 16, len = 1.6f / 16;
                for (float[] q : new float[][]{{-w, 0}, {-w, len}, {w, len}, {w, 0}})
                    th.addVertex(pose, q[0], q[1], 0).setColor(0xFF1A1A1A).setUv(0.02f, 0.6f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
                float h = 3.4f / 16;
                for (int ps2 = 0; ps2 < 2; ps2++) {   // the picture, then its light
                    RenderType use = ps2 == 0 ? rt : StickerFx.light((String) e[0]);
                    if (use == null) break;
                    StickerFx.pass = ps2 == 0 ? 0 : StickerFx.shine ? 1 : 2;
                    var vc = buf.getBuffer(use);
                    for (float[] q : new float[][]{{-h / 2, len, 0, 0}, {-h / 2, len + h, 0, 1}, {h / 2, len + h, 1, 1}, {h / 2, len, 1, 0}})
                        StickerFx.vert(vc, pose, q[0], q[1], ps2 * 0.003f, nn[0] != 0 ? q[2] : 1 - q[2], q[3], light, new float[]{0, 0, 1});
                }
                StickerFx.pass = 0;
                ps.popPose();
            }
        }
        StickerFx.shine = false;
    }

    /** The backpack on its own, for putting patches and charms on it. */
    static void show(PoseStack ps, MultiBufferSource buf, int light, Object[][] l) {
        paint();
        if (shown == null) { shown = new Backpack(null).bag; shown.getChild("c1").visible = false; shown.getChild("c2").visible = false; }
        shown.render(ps, buf.getBuffer(RenderType.entityCutoutNoCull(TEX)), light, OverlayTexture.NO_OVERLAY);
        float t = net.minecraft.Util.getMillis() / 1000f;
        dress(ps, buf, light, l, (float) Math.sin(t * 1.3f) * 0.12f, (float) Math.sin(t * 0.9f) * 0.18f, t * 20);
    }
    static ModelPart shown;

    @Override
    public void render(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p, float limb, float amount, float partial, float age, float yaw, float pitch) {
        if (p.isInvisible() || p.isSpectator()) return;
        paint();
        // shortcut: the charms swing from the walk and the fall, no state kept per player; give them real springs when the shop sells them
        float fall = (float) Math.max(-1, Math.min(1, p.getDeltaMovement().y * 1.5));
        c1.zRot = (float) Math.sin(limb * 0.6662f) * amount * 0.9f + (float) Math.sin(age * 0.07f) * 0.06f;
        c1.xRot = amount * 0.5f - fall;
        c2.zRot = (float) Math.sin(limb * 0.6662f + 1.4f) * amount * 0.7f + (float) Math.sin(age * 0.09f + 2) * 0.05f;
        c2.xRot = amount * 0.35f - fall * 0.7f;
        c1.visible = c2.visible = false;   // (the two test charms: the real ones are bought now)
        // the charms: a pendulum each wearer carries, pushed by speeding up, slowing down and turning
        float[] s = SWING.computeIfAbsent(p.getUUID(), k -> new float[7]);
        float dt = Math.max(0, Math.min(0.1f, (age - s[6]) / 20f));
        if (dt > 0) {
            double yr = Math.toRadians(net.minecraft.util.Mth.lerp(partial, p.yBodyRotO, p.yBodyRot));
            var dv = p.getDeltaMovement();
            float fw = (float) (-dv.x * Math.sin(yr) + dv.z * Math.cos(yr)), sd = (float) (dv.x * Math.cos(yr) + dv.z * Math.sin(yr));
            float af = (fw - s[4]) / dt, as = (sd - s[5]) / dt;
            s[1] += (-38 * s[0] - 2.6f * s[1] + af * 5 + fw * 30 + (float) Math.sin(limb * 0.6662f * 2) * amount * 6 - fall * 4) * dt;
            s[3] += (-38 * s[2] - 2.6f * s[3] - as * 5 - sd * 20 + (float) Math.sin(limb * 0.6662f) * amount * 8) * dt;
            s[0] = Math.max(-1.2f, Math.min(1.2f, s[0] + s[1] * dt)); s[2] = Math.max(-1.2f, Math.min(1.2f, s[2] + s[3] * dt));
            s[4] = fw; s[5] = sd; s[6] = age;
        } else if (age < s[6]) s[6] = age;
        ps.pushPose();
        getParentModel().body.translateAndRotate(ps);
        bag.render(ps, buf.getBuffer(RenderType.entityCutoutNoCull(TEX)), light, OverlayTexture.NO_OVERLAY);
        dress(ps, buf, light, StickerFx.BAGS.get(p.getUUID()), s[0], s[2], age);
        ps.popPose();
    }

    @EventBusSubscriber(modid = "network", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Hook {
        @SubscribeEvent
        static void layers(EntityRenderersEvent.AddLayers e) {
            for (var skin : e.getSkins()) if (e.getSkin(skin) instanceof PlayerRenderer pr) {
                pr.addLayer(new Uniform(pr));
                pr.addLayer(new Backpack(pr));
                pr.addLayer(new Laptop(pr));
                pr.addLayer(new ArmorStickers(pr));
            }
        }
    }
}
