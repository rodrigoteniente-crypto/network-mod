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
        new float[][]{{4f / 16, 0, -2.3f / 16}, {-4f / 16, 0, 2.3f / 16}, {-3.3f / 16, -2f / 16, 2f / 16}, {3.3f / 16, -2f / 16, -2f / 16}},
        new float[][]{{-8f / 16, 0, 0}, {8f / 16, 0, 0}, {0, 0, -4f / 16}, {0, 0, 4f / 16}},
        new float[][]{{0, 12f / 16, 0}, {0, 12f / 16, 0}, {0, 12f / 16, 0}, {0, 12f / 16, 0}},
        new float[][]{{0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}}, StickerFx.FULL, 1.7f / 16, false);
    static final StickerFx.Surf TEE_R = flip(TEE);
    static StickerFx.Surf flip(StickerFx.Surf t) {
        float[][] o = new float[4][], u = new float[4][];
        for (int f = 0; f < 4; f++) { u[f] = new float[]{-t.u()[f][0], -t.u()[f][1], -t.u()[f][2]}; o[f] = new float[]{t.o()[f][0] + t.u()[f][0], t.o()[f][1] + t.u()[f][1], t.o()[f][2] + t.u()[f][2]}; }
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
    static void floating(net.minecraft.client.gui.GuiGraphics g, String key, float cx, float cy, float s, long now) {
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
        var vc = g.bufferSource().getBuffer(RenderType.entityCutoutNoCull(rl));
        for (ModelPart q : new ModelPart[]{b, ra, la}) q.render(ps, vc, 0xF000F0, OverlayTexture.NO_OVERLAY);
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
        int tone = 0xFF000000 | TONES[Math.min(4, look & 7)];
        rightArm.render(ps, sk, light, OverlayTexture.NO_OVERLAY, tone); leftArm.render(ps, sk, light, OverlayTexture.NO_OVERLAY, tone);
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

    /** The patches on the shirt you wear, small: chest, back, sleeves. */
    void patches(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p) {
        Object[][] sh = StickerFx.SHIRTS.get(p.getUUID());
        var m = getParentModel();
        if (sh != null && (preview == null || p != Minecraft.getInstance().player)) for (int k = 1; k < sh.length; k++) {   // its patches, small: chest, back, sleeves
            Object[] e = sh[k];
            RenderType pt = StickerFx.type((String) e[0]);
            int spot = Math.max(0, Math.min(5, (Integer) e[5]));
            if (pt == null || (Integer) e[6] != 1) continue;
            float[] sp = SPOTS[spot];
            int face = (int) sp[0];
            boolean slim = p.getSkin().model() == net.minecraft.client.resources.PlayerSkin.Model.SLIM;
            ps.pushPose();
            (face == 2 ? m.rightArm : face == 3 ? m.leftArm : m.body).translateAndRotate(ps);
            if (slim && face >= 2) ps.translate(face == 2 ? 1f / 16 : -1f / 16, 0, 0);   // (thin arms: their outside is a pixel in)
            StickerFx.shine = StickerFx.holo((Integer) e[4]);
            for (int ps2 = 0; ps2 < 2; ps2++) {   // the patch, then its light
                RenderType use = ps2 == 0 ? pt : StickerFx.light((String) e[0]);
                if (use == null) break;
                StickerFx.pass = ps2 == 0 ? 0 : StickerFx.shine ? 1 : 2;
                StickerFx.patch(ps.last(), buf.getBuffer(use), light, TEE, face, sp[1], sp[2], 0, (0.02f + ps2 * 0.012f) / 16);
                StickerFx.patch(ps.last(), buf.getBuffer(use), light, TEE_R, face, 1 - sp[1], sp[2], 0, (0.03f + ps2 * 0.012f) / 16);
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
