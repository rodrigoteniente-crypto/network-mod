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
    final ModelPart bag, c1, c2, clasp;
    /** The ones there are: the same body (so patches and charms sit the same), dressed differently. */
    static final String[] MODELS = {"CLÁSICA", "ESCOLAR", "MILITAR", "VIAJERA"};
    static ResourceLocation tex(int k) { return k == 0 ? TEX : ResourceLocation.fromNamespaceAndPath("network", "backpack_dyn" + k); }
    static int modelOf(java.util.UUID u) { return StickerFx.LOOKS.getOrDefault(u, 1) >> 8 & 3; }
    /** Its parts for that model on, the others off; then drawn, and its clasp in the wearer's colour. */
    void draw(PoseStack ps, MultiBufferSource buf, int light, java.util.UUID who) {
        int k = modelOf(who);
        bag.getChild("roll").visible = k >= 2; bag.getChild("mat").visible = k == 3; bag.getChild("loops").visible = k == 2; bag.getChild("flap").visible = k == 1;
        bag.render(ps, buf.getBuffer(RenderType.entityCutoutNoCull(tex(k))), light, OverlayTexture.NO_OVERLAY);
        Uniform.white();
        clasp.render(ps, buf.getBuffer(RenderType.entityCutoutNoCull(Uniform.WHITE)), light, OverlayTexture.NO_OVERLAY, 0xFF000000 | StickerFx.claspCol(who));
    }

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
        // volume, on every one: the straps over the shoulders and down the chest, a handle, the band's clasp
        bag.addOrReplaceChild("straps", CubeListBuilder.create()
            .texOffs(32, 0).addBox(-3.3f, 0f, -2.4f, 1.2f, 7f, 0.4f).texOffs(32, 0).addBox(2.1f, 0f, -2.4f, 1.2f, 7f, 0.4f)
            .texOffs(32, 0).addBox(-3.3f, -0.35f, -2.4f, 1.2f, 0.4f, 4.6f).texOffs(32, 0).addBox(2.1f, -0.35f, -2.4f, 1.2f, 0.4f, 4.6f)
            .texOffs(32, 0).addBox(-1.5f, 0.2f, 3f, 3f, 0.8f, 0.6f)
            .texOffs(32, 0).addBox(-3.3f, 7f, -2.4f, 1.2f, 0.5f, 4.5f).texOffs(32, 0).addBox(2.1f, 7f, -2.4f, 1.2f, 0.5f, 4.5f), PartPose.ZERO);
        // and what tells them apart: a bedroll under it, a mat rolled on top, loops on the sides, a flap and a base in another cloth
        bag.addOrReplaceChild("roll", CubeListBuilder.create().texOffs(32, 8).addBox(-4.6f, 11f, 2.2f, 9.2f, 2f, 2.6f), PartPose.ZERO);
        bag.addOrReplaceChild("mat", CubeListBuilder.create().texOffs(32, 16).addBox(-4.1f, -1f, 2.3f, 8.2f, 2f, 2.4f), PartPose.ZERO);
        bag.addOrReplaceChild("loops", CubeListBuilder.create().texOffs(32, 0).addBox(-4.3f, 8.4f, 2.4f, 0.3f, 0.7f, 2.2f).texOffs(32, 0).addBox(4f, 8.4f, 2.4f, 0.3f, 0.7f, 2.2f)
            .texOffs(32, 0).addBox(-4.3f, 9.8f, 2.4f, 0.3f, 0.7f, 2.2f).texOffs(32, 0).addBox(4f, 9.8f, 2.4f, 0.3f, 0.7f, 2.2f), PartPose.ZERO);
        bag.addOrReplaceChild("flap", CubeListBuilder.create().texOffs(32, 24).addBox(-3.7f, 0.8f, 1.9f, 7.4f, 1.6f, 3.3f).texOffs(32, 24).addBox(-4.15f, 10.2f, 1.9f, 8.3f, 0.9f, 3.25f), PartPose.ZERO);
        MeshDefinition cm = new MeshDefinition();
        cm.getRoot().addOrReplaceChild("clasp", CubeListBuilder.create().texOffs(0, 0).addBox(-0.7f, 6.85f, 5.15f, 1.4f, 1.3f, 0.3f), PartPose.ZERO);
        clasp = LayerDefinition.create(cm, 2, 2).bakeRoot().getChild("clasp");
        this.bag = LayerDefinition.create(md, 64, 32).bakeRoot().getChild("bag");
        c1 = this.bag.getChild("c1"); c2 = this.bag.getChild("c2");
    }

    /** Painted once, in code: greys for the bag (rows 0-15), the band's dark (16-23); to the right the charms' red, yellow and thread. */
    static void paint() {
        if (ready) return;
        // each model's cloths: {body, top, band, straps, bedroll, mat, flap}; woven a little (lighter and darker threads), a seam along each rim
        int[][] pal = {{0x8A8A88, 0xA0A09C, 0x3A3A3A, 0x2A2A2A, 0, 0, 0}, {0x2B3A67, 0x34467A, 0x1A2340, 0x141B33, 0, 0, 0xD8C8A8},
            {0x4B5320, 0x556B2F, 0x2E3314, 0x23270F, 0x6B5A3A, 0, 0}, {0x6B4423, 0x7A5230, 0x3A2412, 0x2A1A0C, 0x8A8A88, 0x2F6B5A, 0}};
        for (int k = 0; k < 4; k++) {
            NativeImage img = new NativeImage(64, 32, true);
            for (int x = 0; x < 64; x++) for (int y = 0; y < 32; y++) {
                int rgb = pal[k][x < 32 ? Math.min(2, y / 8) : 3 + Math.min(3, y / 8)];
                float f = 0.93f + ((x * 7 + y * 13) % 3) * 0.06f;
                if (x < 32 && y < 16 && y % 8 == 3) f *= 1.22f;   // the seam under each lid
                if (x < 32 && y < 16 && y % 8 == 7) f *= 0.72f;   // and the shade at its foot
                if (k == 2 && x < 32 && y < 16 && ((x / 3) * 5 + (y / 2) * 3) % 4 == 0) f *= 0.68f;   // camouflage
                if (x >= 32 && y >= 8 && y < 24 && x % 4 == 0) f *= 0.8f;   // a roll's turns
                int r = Math.min(255, Math.round((rgb >> 16 & 255) * f)), g2 = Math.min(255, Math.round((rgb >> 8 & 255) * f)), b = Math.min(255, Math.round((rgb & 255) * f));
                img.setPixelRGBA(x, y, 0xFF000000 | b << 16 | g2 << 8 | r);   // ABGR
            }
            Minecraft.getInstance().getTextureManager().register(tex(k), new DynamicTexture(img));
        }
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
    static void dress(PoseStack ps, MultiBufferSource buf, int light, Object[][] l, float back, float side, float age) { dress(ps, buf, light, l, back, side, age, SURF, SIDE); }
    /** The bought backpack being dressed (its shape, for the patches to lie on), or null: your own. */
    static Geo worn;
    static void dress(PoseStack ps, MultiBufferSource buf, int light, Object[][] l, float back, float side, float age, StickerFx.Surf SURF, StickerFx.Surf SIDE) {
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
                float sink = 0;
                if (worn != null && f < 2) {   // a bought one: down onto what its back has there
                    float[] o = SURF.o()[f], uu = SURF.u()[f], vv = SURF.v()[f];
                    sink = worn.sink(o[0] + uu[0] * (Float) e[1] + vv[0] * (Float) e[2], o[1] + uu[1] * (Float) e[1] + vv[1] * (Float) e[2], o[2]);
                }
                StickerFx.patch(ps.last(), buf.getBuffer(use), light, f >= 2 ? SIDE : SURF, f, (Float) e[1], (Float) e[2], (Float) e[3], sink + ((worn != null ? 0.03f : f == 1 ? 0.22f : 0.03f) + ps2 * 0.04f) / 16, (e.length > 7 ? (Float) e[7] : 1f));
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
        var me = Minecraft.getInstance().player;
        float t = net.minecraft.Util.getMillis() / 1000f;
        Geo over = me == null ? null : Geo.get(StickerFx.BAGM.getOrDefault(me.getUUID(), 0));
        if (over != null) { over.render(ps, buf, light); worn = over; dress(ps, buf, light, l, (float) Math.sin(t * 1.3f) * 0.12f, (float) Math.sin(t * 0.9f) * 0.18f, t * 20, over.surf, over.side); worn = null; return; }   // the one you have on
        if (shown == null) { shown = new Backpack(null); shown.bag.getChild("c1").visible = false; shown.bag.getChild("c2").visible = false; }
        shown.bag.getChild("straps").visible = true;
        shown.draw(ps, buf, light, me == null ? new java.util.UUID(0, 0) : me.getUUID());
        dress(ps, buf, light, l, (float) Math.sin(t * 1.3f) * 0.12f, (float) Math.sin(t * 0.9f) * 0.18f, t * 20);
    }
    /** Your own backpack (not a shop one), with l on it: for its square in INVENTARIO. */
    static void own(PoseStack ps, MultiBufferSource buf, int light, Object[][] l) {
        paint();
        var me = Minecraft.getInstance().player;
        if (shown == null) { shown = new Backpack(null); shown.bag.getChild("c1").visible = false; shown.bag.getChild("c2").visible = false; }
        shown.bag.getChild("straps").visible = true;
        shown.draw(ps, buf, light, me == null ? new java.util.UUID(0, 0) : me.getUUID());
        if (l != null && l.length > 0) dress(ps, buf, light, l, 0, 0, net.minecraft.Util.getMillis() / 50f);
    }
    /** Where patches and charms go on the backpack you have on now (yours, or the shop's one you wear). */
    static StickerFx.Surf surf(boolean side) {
        var me = Minecraft.getInstance().player;
        Geo over = me == null ? null : Geo.get(StickerFx.BAGM.getOrDefault(me.getUUID(), 0));
        return over == null ? (side ? SIDE : SURF) : side ? over.side : over.surf;
    }
    static Backpack shown;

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
        Geo over = Geo.get(StickerFx.BAGM.getOrDefault(p.getUUID(), 0));
        if (over != null) { over.render(ps, buf, light); worn = over; dress(ps, buf, light, StickerFx.BAGS.get(p.getUUID()), s[0], s[2], age, over.surf, over.side); worn = null; ps.popPose(); return; }   // a bought one: its own patches and charms on it
        draw(ps, buf, light, p.getUUID());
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
