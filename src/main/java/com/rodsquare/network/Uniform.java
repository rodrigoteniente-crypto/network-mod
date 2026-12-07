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
        body = root.getChild("body"); rightArm = root.getChild("ra"); leftArm = root.getChild("la"); rightLeg = root.getChild("rl"); leftLeg = root.getChild("ll");
    }

    static boolean exempt(AbstractClientPlayer p) {
        Minecraft mc = Minecraft.getInstance();
        return !test && (p == mc.player ? mc.player.hasPermissions(2) && !NetClient.asUser : OPS.contains(p.getUUID()));
    }

    /** The shirt you wear (or the one being made): over your own skin; where it has no sleeve, your arm. */
    void print(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p) {
        ResourceLocation rl = p == Minecraft.getInstance().player ? preview : null;
        if (rl == null) {
            Object[][] sh = StickerFx.SHIRTS.get(p.getUUID());
            Images.Img img = sh == null || sh.length == 0 ? null : Images.get((String) sh[0][0]);
            if (img == null || img.w != TeeMaker.AW || img.h != TeeMaker.AH) return;   // (not a shirt's picture: nothing)
            rl = Images.texture(img, 0, 0, 1, 1);
        }
        var m = getParentModel();
        tBody.copyFrom(m.body); tRight.copyFrom(m.rightArm); tLeft.copyFrom(m.leftArm);
        var vc = buf.getBuffer(RenderType.entityCutoutNoCull(rl));
        for (ModelPart part : new ModelPart[]{tBody, tRight, tLeft}) part.render(ps, vc, light, OverlayTexture.NO_OVERLAY);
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
