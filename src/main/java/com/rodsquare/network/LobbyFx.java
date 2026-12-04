package com.rodsquare.network;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Client-only lobby effects: swirling portal surfaces, sparks, and animated neon signs. No entities, no server cost. */
@EventBusSubscriber(modid = "network", value = Dist.CLIENT)
public final class LobbyFx {
    static final int[] PORTAL_RGB = {0x53FC18, 0xFF1F3D, 0xFFD23F};

    @SubscribeEvent
    static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != Lobby.WORLD) return;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        float t = (Util.getMillis() % 1_000_000L) / 1000f;

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        VertexConsumer vc = buf.getBuffer(RenderType.lightning());
        for (int i = 0; i < 3; i++) portal(vc, ps.last().pose(), Lobby.PORTALS[i][0] + 0.5f, Lobby.FLOOR + 1, Lobby.PORTALS[i][1] + 0.5f, PORTAL_RGB[i], t + i * 1.7f);
        buf.endBatch(RenderType.lightning());

        int F = Lobby.FLOOR, Z = Lobby.OZ;
        // station name over the three archways, facing the platform
        neon(ps, buf, mc.font, "RODSQUARE.NETWORK", 0.5f, F + 8.6f, Z - 14 + 0.05f, 0, 0.16f, 0xF4F4F2, t);
        String[] names = {"< MUNDO", "PVP", "PARCELAS >"};
        for (int i = 0; i < 3; i++) neon(ps, buf, mc.font, names[i], Lobby.PORTALS[i][0] + 0.5f, F + 7.4f, Z - 14 + 0.05f, 0, 0.09f, PORTAL_RGB[i], t + i);
        // across the tracks, facing the platform
        neon(ps, buf, mc.font, "KICK.COM/RODSQUARE", -10f, F + 4.2f, Z + 15 - 0.05f, 180, 0.11f, 0x53FC18, t + 3);
        neon(ps, buf, mc.font, "RODSQUARE.ONLINE", 11f, F + 4.2f, Z + 15 - 0.05f, 180, 0.11f, 0xD8C8A8, t + 5);
        buf.endBatch();
        ps.popPose();
    }

    static void quad(VertexConsumer vc, Matrix4f m, float cx, float y0, float z, float[] u, float[] v, int rgb, float a) {
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        // both windings so it shows from either side
        for (int k = 0; k < 4; k++) vc.addVertex(m, cx + u[k], y0 + v[k], z).setColor(r, g, b, a);
        for (int k = 3; k >= 0; k--) vc.addVertex(m, cx + u[k], y0 + v[k], z).setColor(r, g, b, a);
    }

    /** Veil + rotating rings shrinking toward the center + a rising sweep band. */
    static void portal(VertexConsumer vc, Matrix4f m, float cx, float y0, float z, int rgb, float t) {
        float hw = Lobby.PW + 0.5f, h = Lobby.PH, rmax = Math.min(hw, h / 2) * 0.95f;
        quad(vc, m, cx, y0, z, new float[]{-hw, hw, hw, -hw}, new float[]{0, 0, h, h}, rgb, 0.18f + 0.05f * Mth.sin(t * 2));
        float cy = h / 2;
        for (int k = 0; k < 6; k++) {
            float phase = ((t * 0.35f + k / 6f) % 1f), r = (1 - phase) * rmax + 0.15f, ang = t * 0.8f + k * 0.5f, th = 0.09f + 0.05f * (1 - phase);
            float alpha = 0.55f * Mth.sin(phase * Mth.PI);
            for (int s = 0; s < 4; s++) {
                double a0 = ang + s * Math.PI / 2, a1 = a0 + Math.PI / 2;
                float x0 = (float) Math.cos(a0) * r, y0r = (float) Math.sin(a0) * r, x1 = (float) Math.cos(a1) * r, y1 = (float) Math.sin(a1) * r;
                float ix0 = x0 * (1 - th), iy0 = y0r * (1 - th), ix1 = x1 * (1 - th), iy1 = y1 * (1 - th);
                quad(vc, m, cx, y0 + cy, z, new float[]{x0, x1, ix1, ix0}, new float[]{y0r, y1, iy1, iy0}, rgb, alpha);
            }
        }
        float band = (t * 0.6f % 1f) * h;
        quad(vc, m, cx, y0, z, new float[]{-hw, hw, hw, -hw}, new float[]{band, band, Math.min(h, band + 0.5f), Math.min(h, band + 0.5f)}, 0xFFFFFF, 0.18f);
    }

    /** Neon text: per-letter color wave, rare flicker, faint glow copy behind. yaw 0 faces south, 270 faces west. */
    static void neon(PoseStack ps, MultiBufferSource buf, Font font, String text, float x, float y, float z, float yaw, float scale, int rgb, float t) {
        ps.pushPose();
        ps.translate(x, y, z);
        if (yaw != 0) ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.scale(scale, -scale, scale);
        float flick = (Mth.sin(t * 13) > 0.97f || (t % 7f) < 0.12f) ? 0.35f : 1f;   // the odd stutter, like a real tube
        int total = font.width(ClientEvents.vt(text));
        float cx = -total / 2f;
        for (int i = 0; i < text.length(); i++) {
            Component c = ClientEvents.vt(String.valueOf(text.charAt(i)));
            float wave = 0.75f + 0.25f * Mth.sin(t * 3 - i * 0.45f);
            int col = mul(rgb, wave * flick);
            font.drawInBatch(c, cx, 0, 0xFF000000 | col, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, 0xF000F0);
            ps.pushPose();
            ps.translate(0, 0, -0.1f);   // soft glow just behind, toward the board
            font.drawInBatch(c, cx + 0.5f, 0.5f, 0x55000000 | col, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, 0xF000F0);
            ps.popPose();
            cx += font.width(c);
        }
        ps.popPose();
    }

    static int mul(int rgb, float k) {
        int r = Math.min(255, (int) ((rgb >> 16 & 255) * k)), g = Math.min(255, (int) ((rgb >> 8 & 255) * k)), b = Math.min(255, (int) ((rgb & 255) * k));
        return r << 16 | g << 8 | b;
    }

    /** Sparks drifting off the portals. */
    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused() || mc.level.dimension() != Lobby.WORLD) return;
        var r = mc.level.random;
        for (int i = 0; i < 3; i++) for (int k = 0; k < 1; k++)
            mc.level.addParticle(i == 1 ? ParticleTypes.CRIMSON_SPORE : ParticleTypes.END_ROD,
                Lobby.PORTALS[i][0] + 0.5 + (r.nextDouble() - 0.5) * 5, Lobby.FLOOR + 1 + r.nextDouble() * 5, Lobby.PORTALS[i][1] + 0.5 + (r.nextDouble() - 0.5) * 0.4,
                0, 0.01, (r.nextDouble() - 0.5) * 0.06);
    }
}
