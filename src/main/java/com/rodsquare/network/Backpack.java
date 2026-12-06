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

/** Everyone wears a backpack: it is the excuse for the inventory. Black with a red stripe, drawn on every player's back. */
public final class Backpack extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("network", "backpack_dyn");
    static boolean ready;
    final ModelPart bag;

    Backpack(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
        MeshDefinition md = new MeshDefinition();
        md.getRoot().addOrReplaceChild("bag", CubeListBuilder.create().texOffs(0, 0).addBox(-3f, 1f, 2f, 6f, 9f, 3f), PartPose.ZERO);
        bag = LayerDefinition.create(md, 64, 32).bakeRoot().getChild("bag");
    }

    /** The texture is painted once, in code: 18 x 12 px are used by the box's six faces. */
    static void paint() {
        if (ready) return;
        NativeImage img = new NativeImage(64, 32, true);
        for (int x = 0; x < 64; x++) for (int y = 0; y < 32; y++) img.setPixelRGBA(x, y, 0xFF161616);   // ABGR
        for (int x = 0; x < 18; x++) for (int y = 5; y <= 6; y++) img.setPixelRGBA(x, y, 0xFF3D1FFF);   // the red stripe all around (ABGR of 0xFF1F3D)
        for (int x = 3; x < 9; x++) for (int y = 8; y <= 10; y++) img.setPixelRGBA(x, y, 0xFF2A2A2A);   // the pocket on the back
        img.setPixelRGBA(5, 4, 0xFFF2F4F4); img.setPixelRGBA(6, 4, 0xFFF2F4F4);   // a white buckle
        Minecraft.getInstance().getTextureManager().register(TEX, new DynamicTexture(img));
        ready = true;
    }

    @Override
    public void render(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p, float limb, float limbSwing, float partial, float age, float yaw, float pitch) {
        if (p.isInvisible() || p.isSpectator()) return;
        paint();
        ps.pushPose();
        getParentModel().body.translateAndRotate(ps);
        bag.render(ps, buf.getBuffer(RenderType.entityCutoutNoCull(TEX)), light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    @EventBusSubscriber(modid = "network", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Hook {
        @SubscribeEvent
        static void layers(EntityRenderersEvent.AddLayers e) {
            for (var skin : e.getSkins()) if (e.getSkin(skin) instanceof PlayerRenderer pr) pr.addLayer(new Backpack(pr));
        }
    }
}
