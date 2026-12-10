package com.rodsquare.network;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;

/** The television: a foot, a neck and a wide thin screen (3 blocks across, 16:9) showing what its owner shares, lit by itself. */
final class TvRenderer implements BlockEntityRenderer<TvBlockEntity> {
    static final float SW = 3f, SH = SW * 9 / 16f, Y0 = 0.36f, BZ = 0.05f, RIM = 0.07f;

    TvRenderer(BlockEntityRendererProvider.Context c) { }

    @Override
    public boolean shouldRenderOffScreen(TvBlockEntity be) { return true; }   // (wider than its block: drawn even when the block itself is off screen)

    @Override
    public int getViewDistance() { return 96; }

    @Override
    public void render(TvBlockEntity be, float partial, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        draw(ps, buf, be.getBlockState().getValue(TvBlock.FACING), be.getBlockPos(), be.ownerName, light);
    }

    /** The TV at pos, facing f, from its block's corner: in the world, and in a house drawn in the notebook. */
    static void draw(PoseStack ps, MultiBufferSource buf, Direction f, net.minecraft.core.BlockPos at, String ownerName, int light) {
        ps.pushPose();
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-f.toYRot()));
        TvClient.Scr s = TvClient.screen(at);
        JsonObject on = TvClient.liveAt(at);
        float x0 = -SW / 2, x1 = SW / 2, ya = Y0 + RIM, yb = Y0 + RIM + SH, z = BZ + 0.003f;
        Uniform.white();
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(Uniform.WHITE));   // all of one kind first: asking for another kind ends this one
        var pose = ps.last();
        box(vc, pose, -0.34f, 0, -0.22f, 0.34f, 0.05f, 0.22f, 0xFF161616, light);   // the foot
        box(vc, pose, -0.06f, 0.05f, -0.05f, 0.06f, Y0, 0.05f, 0xFF1E1E1E, light);   // the neck
        box(vc, pose, -SW / 2 - RIM, Y0, -BZ, SW / 2 + RIM, Y0 + SH + RIM * 2, BZ, 0xFF0D0D0D, light);   // the frame
        if (s == null) quad(vc, pose, x0, ya, x1, yb, z, 0xFF07080A, LightTexture.FULL_BRIGHT);   // off: dark glass
        if (on != null && net.minecraft.Util.getMillis() / 600 % 2 == 0) quad(vc, pose, x1 - 0.12f, Y0 + 0.02f, x1 - 0.06f, Y0 + 0.05f, BZ + 0.004f, 0xFFE00000, LightTexture.FULL_BRIGHT);   // on air
        if (s != null) {   // a picture: as it came, not darkened by the room
            VertexConsumer tv = buf.getBuffer(RenderType.text(s.rl));
            int c = 0xFFFFFFFF, fl = LightTexture.FULL_BRIGHT;
            tv.addVertex(pose, x0, ya, z).setColor(c).setUv(0, 1).setLight(fl);
            tv.addVertex(pose, x1, ya, z).setColor(c).setUv(1, 1).setLight(fl);
            tv.addVertex(pose, x1, yb, z).setColor(c).setUv(1, 0).setLight(fl);
            tv.addVertex(pose, x0, yb, z).setColor(c).setUv(0, 0).setLight(fl);
        } else {   // whose it is
            Font font = Minecraft.getInstance().font;
            String tt = on == null ? "" : NetClient.s(on, "t", "");
            String t = on != null ? (tt.isEmpty() ? "● EN VIVO" : "● " + (tt.length() > 26 ? tt.substring(0, 25) + "…" : tt).toUpperCase()) : ownerName.isEmpty() ? "TELEVISIÓN" : "TELE DE " + ownerName.toUpperCase();
            ps.pushPose();
            ps.translate(0, ya + SH / 2, z + 0.002f);
            ps.scale(0.012f, -0.012f, 0.012f);
            font.drawInBatch(ClientEvents.vt(t), -font.width(ClientEvents.vt(t)) / 2f, -4, on != null ? 0xFFE00000 : 0xFF3A3A3E, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            ps.popPose();
        }
        ps.popPose();
    }

    static void quad(VertexConsumer vc, PoseStack.Pose pose, float x0, float y0, float x1, float y1, float z, int col, int light) {
        vc.addVertex(pose, x0, y0, z).setColor(col).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
        vc.addVertex(pose, x1, y0, z).setColor(col).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
        vc.addVertex(pose, x1, y1, z).setColor(col).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
        vc.addVertex(pose, x0, y1, z).setColor(col).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
    }

    /** A box of one colour, its six faces. */
    static void box(VertexConsumer vc, PoseStack.Pose pose, float x0, float y0, float z0, float x1, float y1, float z1, int col, int light) {
        float[][] f = {
            {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1},
            {x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1},
            {x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0},
            {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0},
            {x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, 0, 1, 0},
            {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0}};
        for (float[] q : f) for (int k = 0; k < 4; k++)
            vc.addVertex(pose, q[k * 3], q[k * 3 + 1], q[k * 3 + 2]).setColor(col).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, q[12], q[13], q[14]);
    }

    @net.neoforged.fml.common.EventBusSubscriber(modid = "network", bus = net.neoforged.fml.common.EventBusSubscriber.Bus.MOD, value = net.neoforged.api.distmarker.Dist.CLIENT)
    public static final class Hook {
        @net.neoforged.bus.api.SubscribeEvent
        static void renderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers e) { e.registerBlockEntityRenderer(NetworkMod.TV_BE.get(), TvRenderer::new); }
        @net.neoforged.bus.api.SubscribeEvent
        static void layers(net.neoforged.neoforge.client.event.RegisterGuiLayersEvent e) { e.registerAboveAll(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("network", "tele"), (g, dt) -> TvClient.hud(g)); }
    }
}
