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
        super(parent);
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
            int c = x >= 32 ? (y < 8 ? 0xFF3D1FFF : y < 16 ? 0xFF3FD2FF : 0xFFE0E0E0) : y < 16 ? 0xFF808080 : 0xFF404040;
            img.setPixelRGBA(x, y, c);
        }
        Minecraft.getInstance().getTextureManager().register(TEX, new DynamicTexture(img));
        ready = true;
    }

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
        ps.pushPose();
        getParentModel().body.translateAndRotate(ps);
        bag.render(ps, buf.getBuffer(RenderType.entityCutoutNoCull(TEX)), light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    @EventBusSubscriber(modid = "network", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Hook {
        @SubscribeEvent
        static void layers(EntityRenderersEvent.AddLayers e) {
            for (var skin : e.getSkins()) if (e.getSkin(skin) instanceof PlayerRenderer pr) {
                pr.addLayer(new Backpack(pr));
                pr.addLayer(new Laptop(pr));
                try {   // what is in your hands is not drawn while they hold the notebook (the game keeps its layers to itself: reached by name)
                    var f = net.minecraft.client.renderer.entity.LivingEntityRenderer.class.getDeclaredField("layers");
                    f.setAccessible(true);
                    @SuppressWarnings("unchecked")
                    var layers = (java.util.List<RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>>) f.get(pr);
                    for (int i = 0; i < layers.size(); i++)
                        if (layers.get(i) instanceof net.minecraft.client.renderer.entity.layers.ItemInHandLayer<?, ?>) layers.set(i, new Laptop.Gate(pr, layers.get(i)));
                } catch (Throwable t) { NetworkMod.LOG.warn("hand gate: {}", t.toString()); }
            }
        }
    }
}
