package com.rodsquare.network;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * Everyone starts dressed the same: a black top and dark trousers over the skin, so of your own skin only the head shows.
 * The server's operators keep theirs whole. (Clothes from the shop will go where this is.)
 */
public final class Uniform extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("network", "uniform_dyn");
    /** The operators, as the server names them. */
    static final Set<UUID> OPS = new HashSet<>();
    static boolean ready, test;   // (test: the photo run looks at the uniform on its own operator)
    final ModelPart body, rightArm, leftArm, rightLeg, leftLeg, tBody, tRight, tLeft;
    /** While a shirt is being made: your figure wears this picture. */
    static ResourceLocation preview;
    static boolean previewHood;
    /** What the garment being shown is: {the new layout (each arm its own) or the old, how far down the sleeves go (-1 unknown), a hood}. */
    static int[] previewInfo;
    ModelPart nBody, nRight, nLeft;
    final ModelPart[][] cuffs = new ModelPart[2][2];   // [short, long][right, left]: the sleeve's turned end, standing off the arm

    /** What a garment's picture says about itself (see previewInfo); null if it is not one. */
    static int[] info(Images.Img img) {
        boolean nw = img.w * 16 == img.h * 56, old = img.w * 16 == img.h * 40;
        if (!nw && !old) return null;
        int d = img.argb[0][0];
        if (img.argb[0][1] == TeeMaker.MAGIC) return new int[]{nw ? 1 : 0, d >> 8 & 255, d >> 16 & 1};
        return new int[]{nw ? 1 : 0, -1, (d >>> 24) != 0 ? 1 : 0};
    }
    static final int[] TONES = {0xF4D7BE, 0xDDAE86, 0xB58058, 0x73492B, 0x40281A};
    /** Where patches go on a shirt (each part's own space, y down): the chest, the back, each sleeve's outside. Small. */
    static final StickerFx.Surf TEE = new StickerFx.Surf(
        new float[][]{{4f / 16, 0, -2.3f / 16}, {-4f / 16, 0, 2.3f / 16}, {-3.3f / 16, -2f / 16, -2f / 16}, {3.3f / 16, -2f / 16, 2f / 16},
            {1f / 16, -2f / 16, -2.3f / 16}, {-3f / 16, -2f / 16, 2.3f / 16}, {3f / 16, -2f / 16, -2.3f / 16}, {-1f / 16, -2f / 16, 2.3f / 16}},   // + each sleeve's front and back
        new float[][]{{-8f / 16, 0, 0}, {8f / 16, 0, 0}, {0, 0, 4f / 16}, {0, 0, -4f / 16}, {-4f / 16, 0, 0}, {4f / 16, 0, 0}, {-4f / 16, 0, 0}, {4f / 16, 0, 0}},
        new float[][]{{0, 12f / 16, 0}, {0, 12f / 16, 0}, {0, 12f / 16, 0}, {0, 12f / 16, 0}, {0, 12f / 16, 0}, {0, 12f / 16, 0}, {0, 12f / 16, 0}, {0, 12f / 16, 0}},
        new float[][]{{0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}, {0, 0, -1}, {0, 0, 1}, {0, 0, -1}, {0, 0, 1}}, StickerFx.FULL, 1.7f / 16, false);
    /** Which of you a face of the shirt is on: 0 the body, 1 the right arm, 2 the left. */
    static int part(int f) { return f == 2 || f == 4 || f == 5 ? 1 : f == 3 || f == 6 || f == 7 ? 2 : 0; }
    static final StickerFx.Surf TEE_R = flip(TEE);
    /** The same four faces all in the body's space, the arms hanging straight at their shoulders: the shirt on its own in PERSONALIZAR. */
    static final StickerFx.Surf TEE3 = shoulders(TEE), TEE3_R = flip(TEE3);
    static StickerFx.Surf shoulders(StickerFx.Surf t) {
        float[][] o = new float[t.o().length][];
        for (int f = 0; f < o.length; f++) { int pt = part(f); float dx = pt == 1 ? -5f / 16 : pt == 2 ? 5f / 16 : 0, dy = pt > 0 ? 2f / 16 : 0; o[f] = new float[]{t.o()[f][0] + dx, t.o()[f][1] + dy, t.o()[f][2]}; }
        return new StickerFx.Surf(o, t.u(), t.v(), t.n(), t.mask(), t.size(), t.flat());
    }

    /** The trousers: front, back and outside of each leg (0-2 the right leg, 3-5 the left), each in its leg's own space; stickers a little bigger than patches. */
    static final StickerFx.Surf PANTS = legs(0), PANTS3 = legs(2.4f / 16);   // (on their own the legs stand a little apart, so each shows)
    static StickerFx.Surf legs(float apart) {
        float w = 2.3f / 16;
        float[][] o = new float[6][], u = new float[6][], v = new float[6][], n = new float[6][];
        for (int s = 0; s < 2; s++) {
            float dx = s == 0 ? -apart : apart;   // (with apart: both legs in the hips' space, as in PERSONALIZAR)
            int b = s * 3;
            o[b] = new float[]{2f / 16 + dx, 0, -w}; u[b] = new float[]{-4f / 16, 0, 0}; n[b] = new float[]{0, 0, -1};
            o[b + 1] = new float[]{-2f / 16 + dx, 0, w}; u[b + 1] = new float[]{4f / 16, 0, 0}; n[b + 1] = new float[]{0, 0, 1};
            if (s == 0) { o[2] = new float[]{-w + dx, 0, 2f / 16}; u[2] = new float[]{0, 0, -4f / 16}; n[2] = new float[]{-1, 0, 0}; }
            else { o[5] = new float[]{w + dx, 0, -2f / 16}; u[5] = new float[]{0, 0, 4f / 16}; n[5] = new float[]{1, 0, 0}; }
            for (int k = b; k < b + 3; k++) v[k] = new float[]{0, 12f / 16, 0};
        }
        return new StickerFx.Surf(o, u, v, n, StickerFx.FULL, 2.2f / 16, false);
    }

    /** Stickers flat on the trousers and charms hanging from them (pose: the hips' with sp = PANTS3, or one leg's with PANTS and only that leg's faces). */
    static void dressLegs(PoseStack ps, MultiBufferSource buf, int light, Object[][] l, StickerFx.Surf sp, int only, float age) {
        if (l == null) return;
        for (int i = 0; i < l.length; i++) {
            Object[] e = l[i];
            int f = Math.max(0, Math.min(5, (Integer) e[5]));
            if (only >= 0 && f / 3 != only) continue;
            RenderType rt = StickerFx.type((String) e[0]);
            if (rt == null) continue;
            float x = (Float) e[1], y = (Float) e[2];
            StickerFx.shine = StickerFx.holo((Integer) e[4]);
            if ((Integer) e[6] != 2) for (int p2 = 0; p2 < 2; p2++) {   // a sticker: the picture, then its light
                RenderType use = p2 == 0 ? rt : StickerFx.light((String) e[0]);
                if (use == null) break;
                StickerFx.pass = p2 == 0 ? 0 : StickerFx.shine ? 1 : 2;
                if ((Integer) e[6] == 1) StickerFx.patch(ps.last(), buf.getBuffer(use), light, sp, f, x, y, (Float) e[3], (0.03f + i * 0.004f + p2 * 0.06f) / 16, (e.length > 7 ? (Float) e[7] : 1f));   // a patch: with its thickness
                else StickerFx.face(ps.last(), buf.getBuffer(use), light, sp.o()[f], sp.u()[f], sp.v()[f], sp.n()[f], sp, f, x, y, sp.su(f), sp.sv(f), (Float) e[3], (0.03f + i * 0.004f + p2 * 0.04f) / 16, 0);
            }
            else {   // a charm: a short thread and the picture hanging from it
                float[] o = sp.o()[f], u = sp.u()[f], v = sp.v()[f], nn = sp.n()[f];
                ps.pushPose();
                ps.translate(o[0] + u[0] * x + v[0] * y + nn[0] * 0.35f / 16, o[1] + u[1] * x + v[1] * y, o[2] + u[2] * x + v[2] * y + nn[2] * 0.35f / 16);
                if (nn[0] != 0) ps.mulPose(com.mojang.math.Axis.YP.rotation(nn[0] > 0 ? 1.5708f : -1.5708f));
                else if (nn[2] > 0) ps.mulPose(com.mojang.math.Axis.YP.rotation(3.14159f));
                ps.mulPose(com.mojang.math.Axis.ZP.rotation((float) Math.sin(age * 0.05f + i) * 0.06f));
                var pose = ps.last();
                var th = buf.getBuffer(RenderType.entityCutoutNoCull(WHITE));
                float tw = 0.15f / 16, len = 1.4f / 16, h = 3f / 16;
                for (float[] q : new float[][]{{-tw, 0}, {-tw, len}, {tw, len}, {tw, 0}})
                    th.addVertex(pose, q[0], q[1], 0).setColor(0xFF1A1A1A).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
                for (int p2 = 0; p2 < 2; p2++) {
                    RenderType use = p2 == 0 ? rt : StickerFx.light((String) e[0]);
                    if (use == null) break;
                    StickerFx.pass = p2 == 0 ? 0 : StickerFx.shine ? 1 : 2;
                    var vc = buf.getBuffer(use);
                    for (float[] q : new float[][]{{-h / 2, len, 0, 0}, {-h / 2, len + h, 0, 1}, {h / 2, len + h, 1, 1}, {h / 2, len, 1, 0}})
                        StickerFx.vert(vc, pose, q[0], q[1], -0.01f - p2 * 0.003f, q[2], q[3], light, new float[]{0, 0, -1});
                }
                ps.popPose();
            }
            StickerFx.pass = 0;
        }
        StickerFx.shine = false;
    }
    static final ResourceLocation FRECKLES = ResourceLocation.fromNamespaceAndPath("network", "skin_freckles");
    static boolean frecklesReady;
    static void freckles() {
        if (frecklesReady) return;
        NativeImage f = new NativeImage(64, 32, true);
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < 260; i++) f.setPixelRGBA(r.nextInt(64), r.nextInt(32), 0xFF2A4A6E);   // (ABGR: a soft brown)
        Minecraft.getInstance().getTextureManager().register(FRECKLES, new DynamicTexture(f));
        frecklesReady = true;
    }
    static void white() { if (!whiteReady) { NativeImage w = new NativeImage(2, 2, true); w.fillRect(0, 0, 2, 2, -1); Minecraft.getInstance().getTextureManager().register(WHITE, new DynamicTexture(w)); whiteReady = true; } }

    /** The trousers on their own (dark, plain), with their stickers and charms: PERSONALIZAR → ROPA → PANTALÓN. */
    static void showLegs(PoseStack ps, MultiBufferSource buf, Object[][] l) {
        if (ONE == null) return;
        white();
        var vc = buf.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        for (int s = 0; s < 2; s++) {
            ModelPart leg = s == 0 ? ONE.rightLeg : ONE.leftLeg;
            leg.x = s == 0 ? -2.4f : 2.4f; leg.y = 0; leg.z = 0; leg.xRot = 0; leg.yRot = 0; leg.zRot = 0; leg.visible = true;
            leg.render(ps, vc, 0xF000F0, OverlayTexture.NO_OVERLAY, 0xFF2A2A2E);
        }
        dressLegs(ps, buf, 0xF000F0, l, PANTS3, -1, net.minecraft.Util.getMillis() / 50f);
    }

    /** The shirt you wear on its own, turned as the view is, with its patches (and the one about to go on, in l too). Free ones keep face + 10 in [5]. */
    static void show3d(PoseStack ps, MultiBufferSource buf, String key, Object[][] l) {
        if (ONE == null) return;
        Images.Img img = Images.get(key);
        int[] inf = img == null ? null : info(img);
        Uniform u = ONE;
        boolean plain = inf == null;   // its picture not here (yet): the plain black top, so the patches still have where to go
        ModelPart b = plain ? u.body : inf[0] == 1 ? u.nBody : u.tBody, ra = plain ? u.rightArm : inf[0] == 1 ? u.nRight : u.tRight, la = plain ? u.leftArm : inf[0] == 1 ? u.nLeft : u.tLeft;
        for (ModelPart q : new ModelPart[]{b, ra, la}) { q.x = 0; q.y = 0; q.z = 0; q.xRot = 0; q.yRot = 0; q.zRot = 0; q.visible = true; }
        ra.x = -5; ra.y = 2; la.x = 5; la.y = 2;
        if (plain) { white(); var vc = buf.getBuffer(RenderType.entityCutoutNoCull(WHITE)); for (ModelPart q : new ModelPart[]{b, ra, la}) q.render(ps, vc, 0xF000F0, OverlayTexture.NO_OVERLAY, 0xFF1E1E22); }
        else { var vc = buf.getBuffer(RenderType.entityCutoutNoCull(Images.texture(img, 0, 0, 1, 1))); for (ModelPart q : new ModelPart[]{b, ra, la}) q.render(ps, vc, 0xF000F0, OverlayTexture.NO_OVERLAY); }
        for (Object[] e : l) {
            RenderType pt = StickerFx.type((String) e[0]);
            int f = (Integer) e[5];
            if (pt == null || (Integer) e[6] != 1) continue;
            float cu, cv, rot = 0;
            if (f >= 10) { f -= 10; cu = (Float) e[1]; cv = (Float) e[2]; rot = (Float) e[3]; }
            else { float[] sp = SPOTS[Math.max(0, Math.min(5, f))]; f = (int) sp[0]; cu = sp[1]; cv = sp[2]; }   // (patches from before: their fixed places)
            StickerFx.shine = StickerFx.holo((Integer) e[4]);
            for (int p2 = 0; p2 < 2; p2++) {
                RenderType use = p2 == 0 ? pt : StickerFx.light((String) e[0]);
                if (use == null) break;
                StickerFx.pass = p2 == 0 ? 0 : StickerFx.shine ? 1 : 2;
                StickerFx.patch(ps.last(), buf.getBuffer(use), 0xF000F0, TEE3_R, f, 1 - cu, cv, -rot, (0.03f + p2 * 0.06f) / 16, (e.length > 7 ? (Float) e[7] : 1f));
            }
            StickerFx.pass = 0; StickerFx.shine = false;
        }
    }
    static StickerFx.Surf flip(StickerFx.Surf t) {
        int nf = t.o().length;
        float[][] o = new float[nf][], u = new float[nf][];
        for (int f = 0; f < nf; f++) { u[f] = new float[]{-t.u()[f][0], -t.u()[f][1], -t.u()[f][2]}; o[f] = new float[]{t.o()[f][0] + t.u()[f][0], t.o()[f][1] + t.u()[f][1], t.o()[f][2] + t.u()[f][2]}; }
        return new StickerFx.Surf(o, u, t.v(), t.n(), t.mask(), t.size(), t.flat());
    }
    /** The six places: {face, across, down}. */
    static final float[][] SPOTS = {{0, 0.3f, 0.22f}, {0, 0.7f, 0.22f}, {0, 0.5f, 0.45f}, {1, 0.5f, 0.3f}, {2, 0.5f, 0.22f}, {3, 0.5f, 0.22f}};
    static final String[] SPOT_NAMES = {"PECHO IZQ.", "PECHO DER.", "CENTRO", "ESPALDA", "MANGA DER.", "MANGA IZQ."};
    static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("network", "white_dyn");
    static boolean whiteReady;
    ModelPart hoodDown, hoodUp;
    static Uniform ONE;

    /** A shirt on its own, floating and turning (nobody inside it): for when the mouse is over one. */
    static void floating(net.minecraft.client.gui.GuiGraphics g, String key, float cx, float cy, float s, long now) { floating(g, key, cx, cy, s, now, null); }
    /** A shirt thing's patches, as placed lists (null: none). */
    static Object[][] patches(net.minecraft.world.item.ItemStack st) {
        var l = StickerScreen.data(st).getList(Stickers.TEEDATA, 10);
        return l.isEmpty() ? null : StickerScreen.placed(NetClient.G.toJsonTree(Stickers.plain(l)).getAsJsonArray());
    }
    /** With its patches on (l), when it has any. */
    static void floating(net.minecraft.client.gui.GuiGraphics g, String key, float cx, float cy, float s, long now, Object[][] l) {
        Images.Img img = Images.get(key);
        int[] inf = img == null || ONE == null ? null : info(img);
        if (inf == null) return;
        ResourceLocation rl = Images.texture(img, 0, 0, 1, 1);
        Uniform u = ONE;
        ModelPart b = inf[0] == 1 ? u.nBody : u.tBody, ra = inf[0] == 1 ? u.nRight : u.tRight, la = inf[0] == 1 ? u.nLeft : u.tLeft;
        for (ModelPart q : new ModelPart[]{b, ra, la}) { q.x = 0; q.y = 0; q.z = 0; q.xRot = 0; q.yRot = 0; q.zRot = 0; q.visible = true; }
        ra.x = -5; ra.y = 2; la.x = 5; la.y = 2;
        ra.zRot = 0.12f; la.zRot = -0.12f;   // the sleeves a little open, like on a hanger
        var ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy + (float) Math.sin(now / 700.0) * 2, 320);
        ps.scale(s, s, s);
        ps.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-12));
        ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 + now / 18f % 360));
        ps.translate(0, -6f / 16, 0);
        com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
        if (l != null && l.length > 0) show3d(ps, g.bufferSource(), key, l);   // the patches on it, where they were put
        else { var vc = g.bufferSource().getBuffer(RenderType.entityCutoutNoCull(rl)); for (ModelPart q : new ModelPart[]{b, ra, la}) q.render(ps, vc, 0xF000F0, OverlayTexture.NO_OVERLAY); }
        g.flush();
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        ps.popPose();
    }

    Uniform(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
        ONE = this;
        MeshDefinition md = new MeshDefinition();
        var r = md.getRoot();
        CubeDeformation d = new CubeDeformation(0.27f);   // just over the skin and its own outer layer, under any armour
        r.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-4f, 0f, -2f, 8f, 12f, 4f, d), PartPose.ZERO);
        r.addOrReplaceChild("ra", CubeListBuilder.create().texOffs(24, 0).addBox(-3f, -2f, -2f, 4f, 12f, 4f, d), PartPose.ZERO);
        r.addOrReplaceChild("la", CubeListBuilder.create().texOffs(24, 0).addBox(-1f, -2f, -2f, 4f, 12f, 4f, d), PartPose.ZERO);
        r.addOrReplaceChild("rl", CubeListBuilder.create().texOffs(0, 16).addBox(-2f, 0f, -2f, 4f, 12f, 4f, d), PartPose.ZERO);
        r.addOrReplaceChild("ll", CubeListBuilder.create().texOffs(0, 16).addBox(-2f, 0f, -2f, 4f, 12f, 4f, d), PartPose.ZERO);
        ModelPart root = LayerDefinition.create(md, 64, 32).bakeRoot();
        MeshDefinition tm = new MeshDefinition();   // a shirt: the torso and the arms, on a picture of its own (40 x 16: see TeeMaker)
        CubeDeformation td = new CubeDeformation(0.3f);
        tm.getRoot().addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-4f, 0f, -2f, 8f, 12f, 4f, td), PartPose.ZERO);
        tm.getRoot().addOrReplaceChild("ra", CubeListBuilder.create().texOffs(24, 0).addBox(-3f, -2f, -2f, 4f, 12f, 4f, td), PartPose.ZERO);
        tm.getRoot().addOrReplaceChild("la", CubeListBuilder.create().texOffs(24, 0).mirror().addBox(-1f, -2f, -2f, 4f, 12f, 4f, td), PartPose.ZERO);
        ModelPart tr = LayerDefinition.create(tm, 40, 16).bakeRoot();
        tBody = tr.getChild("body"); tRight = tr.getChild("ra"); tLeft = tr.getChild("la");
        MeshDefinition nm = new MeshDefinition();   // the garments made now: 56 x 16, each arm with its own picture, and cuffs
        nm.getRoot().addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-4f, 0f, -2f, 8f, 12f, 4f, td), PartPose.ZERO);
        nm.getRoot().addOrReplaceChild("ra", CubeListBuilder.create().texOffs(24, 0).addBox(-3f, -2f, -2f, 4f, 12f, 4f, td), PartPose.ZERO);
        nm.getRoot().addOrReplaceChild("la", CubeListBuilder.create().texOffs(40, 0).addBox(-1f, -2f, -2f, 4f, 12f, 4f, td), PartPose.ZERO);
        CubeDeformation cd = new CubeDeformation(0.62f, 0.08f, 0.62f);
        for (int k = 0; k < 2; k++) {
            int rows = k == 0 ? 5 : 12;   // a band one unit high at the sleeve's end; its sides take the sleeve's last row of cloth
            nm.getRoot().addOrReplaceChild("cr" + k, CubeListBuilder.create().texOffs(24, rows - 1).addBox(-3f, rows - 3f, -2f, 4f, 1f, 4f, cd), PartPose.ZERO);
            nm.getRoot().addOrReplaceChild("cl" + k, CubeListBuilder.create().texOffs(40, rows - 1).addBox(-1f, rows - 3f, -2f, 4f, 1f, 4f, cd), PartPose.ZERO);
        }
        ModelPart nr = LayerDefinition.create(nm, 56, 16).bakeRoot();
        nBody = nr.getChild("body"); nRight = nr.getChild("ra"); nLeft = nr.getChild("la");
        for (int k = 0; k < 2; k++) { cuffs[k][0] = nr.getChild("cr" + k); cuffs[k][1] = nr.getChild("cl" + k); }
        MeshDefinition hm = new MeshDefinition();   // a hood: down, a roll behind the neck; up, round the head with the face open. (Its picture is "huge", so all of it falls on one plain bit of the shirt's.) Down, it sits on the shoulders above the backpack.
        hm.getRoot().addOrReplaceChild("down", CubeListBuilder.create().texOffs(40, 40).addBox(-3.6f, -2.6f, 1.7f, 7.2f, 3.4f, 2.6f), PartPose.ZERO);
        hm.getRoot().addOrReplaceChild("up", CubeListBuilder.create().texOffs(40, 40).addBox(-4.6f, -8.7f, -4.3f, 9.2f, 9.2f, 9f, java.util.EnumSet.complementOf(java.util.EnumSet.of(net.minecraft.core.Direction.NORTH))), PartPose.ZERO);
        ModelPart hr = LayerDefinition.create(hm, 400, 400).bakeRoot();
        hoodDown = hr.getChild("down"); hoodUp = hr.getChild("up");
        body = root.getChild("body"); rightArm = root.getChild("ra"); leftArm = root.getChild("la"); rightLeg = root.getChild("rl"); leftLeg = root.getChild("ll");
    }

    static boolean exempt(AbstractClientPlayer p) {
        Minecraft mc = Minecraft.getInstance();
        return !test && (p == mc.player ? mc.player.hasPermissions(2) && !NetClient.asUser : OPS.contains(p.getUUID()));
    }

    /** The shirt you wear (or the one being made): over your own skin; where it has no sleeve, your arm. */
    void print(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p) {
        ResourceLocation rl = p == Minecraft.getInstance().player ? preview : null;
        int[] inf = rl != null ? previewInfo : null;
        if (rl == null) {
            Object[][] sh = StickerFx.SHIRTS.get(p.getUUID());
            Images.Img img = sh == null || sh.length == 0 ? null : Images.get((String) sh[0][0]);
            inf = img == null ? null : info(img);
            if (inf == null) return;   // (not a garment's picture: nothing)
            rl = Images.texture(img, 0, 0, 1, 1);
        }
        if (inf == null) inf = new int[]{0, -1, previewHood ? 1 : 0};
        boolean hood = inf[2] == 1;
        var m = getParentModel();
        int look = StickerFx.LOOKS.getOrDefault(p.getUUID(), 1);
        if (!whiteReady) { NativeImage w = new NativeImage(2, 2, true); w.fillRect(0, 0, 2, 2, -1); Minecraft.getInstance().getTextureManager().register(WHITE, new DynamicTexture(w)); whiteReady = true; }
        rightArm.copyFrom(m.rightArm); leftArm.copyFrom(m.leftArm);   // under the shirt your arms are bare, in your tone (not whatever your skin has painted there)
        var sk = buf.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        int[] own = StickerFx.SKINS.get(p.getUUID());
        int tone = 0xFF000000 | (own != null && own[0] >= 0 ? own[0] : TONES[Math.min(4, look & 7)]);   // your own colour, if you chose one
        rightArm.render(ps, sk, light, OverlayTexture.NO_OVERLAY, tone); leftArm.render(ps, sk, light, OverlayTexture.NO_OVERLAY, tone);
        ps.pushPose();   // the neck, where the shirt opens: your skin, not whatever your own skin's picture has there
        m.body.translateAndRotate(ps);
        var np = ps.last();
        for (float[] q : new float[][]{{-1.7f, 0, -2.12f, 1.7f, 1.5f, -1}, {-1.7f, 0, 2.12f, 1.7f, 0.9f, 1}}) {
            float x0 = q[0] / 16, y0 = q[1] / 16, z = q[2] / 16, x1 = q[3] / 16, y1 = q[4] / 16;
            for (float[] c : q[5] < 0 ? new float[][]{{x0, y0}, {x0, y1}, {x1, y1}, {x1, y0}} : new float[][]{{x1, y0}, {x1, y1}, {x0, y1}, {x0, y0}})
                sk.addVertex(np, c[0], c[1], z).setColor(tone).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(np, 0, 0, q[5]);
        }
        ps.popPose();
        if (false) {   // (freckles: taken out)
            freckles();
            var fv = buf.getBuffer(RenderType.entityCutoutNoCull(FRECKLES));
            rightArm.render(ps, fv, light, OverlayTexture.NO_OVERLAY); leftArm.render(ps, fv, light, OverlayTexture.NO_OVERLAY);
        }
        ModelPart b = inf[0] == 1 ? nBody : tBody, ra = inf[0] == 1 ? nRight : tRight, la = inf[0] == 1 ? nLeft : tLeft;
        b.copyFrom(m.body); ra.copyFrom(m.rightArm); la.copyFrom(m.leftArm);
        var vc = buf.getBuffer(RenderType.entityCutoutNoCull(rl));
        for (ModelPart part : new ModelPart[]{b, ra, la}) part.render(ps, vc, light, OverlayTexture.NO_OVERLAY);
        if (inf[0] == 1 && (inf[1] == 5 || inf[1] == 12)) {   // the sleeves' turned ends
            ModelPart[] c = cuffs[inf[1] == 5 ? 0 : 1];
            c[0].copyFrom(m.rightArm); c[1].copyFrom(m.leftArm);
            c[0].render(ps, vc, light, OverlayTexture.NO_OVERLAY); c[1].render(ps, vc, light, OverlayTexture.NO_OVERLAY);
        }
        if (hood && (look & 8) != 0) { hoodUp.copyFrom(m.head); hoodUp.render(ps, vc, light, OverlayTexture.NO_OVERLAY); }
        else if (hood) { hoodDown.copyFrom(m.body); hoodDown.render(ps, vc, light, OverlayTexture.NO_OVERLAY); }
    }

    /** Your arm in first person with a shirt on (0.73.3): bare in your tone, the sleeve over it, instead of your skin's own arm. False: no shirt, the game draws it. */
    static boolean arm(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p, boolean right) {
        Uniform u = ONE;
        if (u == null || p.isInvisible()) return false;
        Object[][] sh = StickerFx.SHIRTS.get(p.getUUID());
        Images.Img img = sh == null || sh.length == 0 ? null : Images.get((String) sh[0][0]);
        int[] inf = img == null ? null : info(img);
        if (inf == null) return false;
        if (!whiteReady) { NativeImage w = new NativeImage(2, 2, true); w.fillRect(0, 0, 2, 2, -1); Minecraft.getInstance().getTextureManager().register(WHITE, new DynamicTexture(w)); whiteReady = true; }
        int look = StickerFx.LOOKS.getOrDefault(p.getUUID(), 1);
        int[] own = StickerFx.SKINS.get(p.getUUID());
        int tone = 0xFF000000 | (own != null && own[0] >= 0 ? own[0] : TONES[Math.min(4, look & 7)]);
        ModelPart skin = right ? u.rightArm : u.leftArm, sleeve = inf[0] == 1 ? (right ? u.nRight : u.nLeft) : (right ? u.tRight : u.tLeft);
        ModelPart cuff = inf[0] == 1 && (inf[1] == 5 || inf[1] == 12) ? u.cuffs[inf[1] == 5 ? 0 : 1][right ? 0 : 1] : null;
        for (ModelPart q : new ModelPart[]{skin, sleeve, cuff}) { if (q == null) continue; q.x = right ? -5 : 5; q.y = 2; q.z = 0; q.xRot = 0; q.yRot = 0; q.zRot = right ? 0.1f : -0.1f; q.visible = true; }   // (as the game holds the arm it draws)
        skin.render(ps, buf.getBuffer(RenderType.entityCutoutNoCull(WHITE)), light, OverlayTexture.NO_OVERLAY, tone);
        var vc = buf.getBuffer(RenderType.entityCutoutNoCull(Images.texture(img, 0, 0, 1, 1)));
        sleeve.render(ps, vc, light, OverlayTexture.NO_OVERLAY);
        if (cuff != null) cuff.render(ps, vc, light, OverlayTexture.NO_OVERLAY);
        return true;
    }

    /** The patches on the shirt you wear, small: chest, back, sleeves. */
    void patches(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p) {
        Object[][] sh = StickerFx.SHIRTS.get(p.getUUID());
        var m = getParentModel();
        if (sh != null && (preview == null || p != Minecraft.getInstance().player)) for (int k = 1; k < sh.length; k++) {   // its patches, small: chest, back, sleeves
            Object[] e = sh[k];
            RenderType pt = StickerFx.type((String) e[0]);
            int spot = (Integer) e[5];
            if (pt == null || (Integer) e[6] != 1) continue;
            float[] sp = spot >= 10 ? new float[]{spot - 10, (Float) e[1], (Float) e[2]} : SPOTS[Math.max(0, Math.min(5, spot))];   // placed by hand (face + 10), or one of the old six places
            float rot = spot >= 10 ? (Float) e[3] : 0;
            int face = (int) sp[0];
            boolean slim = p.getSkin().model() == net.minecraft.client.resources.PlayerSkin.Model.SLIM;
            ps.pushPose();
            (part(face) == 1 ? m.rightArm : part(face) == 2 ? m.leftArm : m.body).translateAndRotate(ps);
            if (slim && (face == 2 || face == 3)) ps.translate(face == 2 ? 1f / 16 : -1f / 16, 0, 0);   // (thin arms: their outside is a pixel in)
            StickerFx.shine = StickerFx.holo((Integer) e[4]);
            for (int ps2 = 0; ps2 < 2; ps2++) {   // the patch, then its light
                RenderType use = ps2 == 0 ? pt : StickerFx.light((String) e[0]);
                if (use == null) break;
                StickerFx.pass = ps2 == 0 ? 0 : StickerFx.shine ? 1 : 2;
                // (only the one that reads the right way round: its mirror image, drawn under it, showed past its edges)
                StickerFx.patch(ps.last(), buf.getBuffer(use), light, TEE_R, face, 1 - sp[1], sp[2], -rot, (0.03f + ps2 * 0.06f) / 16, (e.length > 7 ? (Float) e[7] : 1f));
            }
            StickerFx.pass = 0;   // the same face wound the other way: whichever way the game culls, one shows
            StickerFx.shine = false;
            ps.popPose();
        }
    }

    @Override
    public void render(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p, float limb, float amount, float partial, float age, float yaw, float pitch) {
        if (p.isInvisible() || p.isSpectator()) return;
        print(ps, buf, light, p);
        patches(ps, buf, light, p);
        Object[][] pl = StickerFx.PANTS.get(p.getUUID());
        if (pl != null && pl.length > 0) {   // the trousers' stickers and charms, on each leg as it moves
            white();
            var m = getParentModel();
            for (int s = 0; s < 2; s++) { ps.pushPose(); (s == 0 ? m.rightLeg : m.leftLeg).translateAndRotate(ps); dressLegs(ps, buf, light, pl, PANTS, s, age); ps.popPose(); }
        }
        if (!test) return;   // (everyone comes in with their own skin now: the black set is only what a shirt goes over, later)
        if (exempt(p)) return;
        if (!ready) {
            NativeImage img = new NativeImage(64, 32, true);
            for (int x = 0; x < 64; x++) for (int y = 0; y < 32; y++) img.setPixelRGBA(x, y, y < 16 ? 0xFF121212 : 0xFF2C2A2A);   // the top black, the trousers dark
            Minecraft.getInstance().getTextureManager().register(TEX, new DynamicTexture(img));
            ready = true;
        }
        var m = getParentModel();
        body.copyFrom(m.body); rightArm.copyFrom(m.rightArm); leftArm.copyFrom(m.leftArm); rightLeg.copyFrom(m.rightLeg); leftLeg.copyFrom(m.leftLeg);
        var vc = buf.getBuffer(RenderType.entityCutoutNoCull(TEX));
        for (ModelPart part : new ModelPart[]{body, rightArm, leftArm, rightLeg, leftLeg}) part.render(ps, vc, light, OverlayTexture.NO_OVERLAY);
    }
}
