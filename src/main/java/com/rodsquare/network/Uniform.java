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
    static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("network", "white_dyn");
    static boolean whiteReady;
    ModelPart hoodDown, hoodUp;

    Uniform(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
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

    @Override
    public void render(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p, float limb, float amount, float partial, float age, float yaw, float pitch) {
        if (p.isInvisible() || p.isSpectator()) return;
        print(ps, buf, light, p);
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
