package com.rodsquare.network;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Client-only life for the night city: animated LED billboards, planes crossing the sky, searchlights. */
@EventBusSubscriber(modid = "network", value = Dist.CLIENT)
public final class LobbyFx {
    static Matrix4f M;
    static VertexConsumer VC;
    static final net.minecraft.resources.ResourceLocation LOGO = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("network", "textures/network.png"),   // NETWORK alone: the presenta line has its own moment
        POSTER = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("network", "textures/poster.png");

    @SubscribeEvent
    static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (mc.level.dimension() == Plots.WORLD) { lots(e); PlotHolo.render(e); return; }
        if (mc.level.dimension() != Lobby.WORLD) return;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        float t = (Util.getMillis() % 3_600_000L) / 1000f;

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        M = ps.last().pose();
        VC = buf.getBuffer(RenderType.lightning());
        for (int i = 0; i < CityPlan.SCREENS.size(); i++) { CityPlan.Screen s = CityPlan.SCREENS.get(i); if (near(cam, s) && custom(i) == null) pixels(s, t); }
        if (!off("planes")) planes(t);
        if (!off("searchlights")) searchlights(t);
        neon(cam, t);
        bulbs(t);
        glows(cam, t);
        buf.endBatch(RenderType.lightning());
        VertexConsumer lv = buf.getBuffer(RenderType.entityTranslucentEmissive(LOGO));
        for (int i = 0; i < CityPlan.SCREENS.size(); i++) { CityPlan.Screen s = CityPlan.SCREENS.get(i); if (s.kind() == CityPlan.LOGO && near(cam, s) && custom(i) == null) logo(lv, s, t); }
        for (CityPlan.Decal d : CityPlan.DECALS) if (d.tex().equals("logo")) decal(lv, d);
        buf.endBatch(RenderType.entityTranslucentEmissive(LOGO));
        VertexConsumer pv = buf.getBuffer(RenderType.entityCutoutNoCull(POSTER));
        for (CityPlan.Decal d : CityPlan.DECALS) if (d.tex().equals("poster")) decal(pv, d);
        buf.endBatch(RenderType.entityCutoutNoCull(POSTER));
        for (int i = 0; i < CityPlan.SCREENS.size(); i++) { CityPlan.Screen s = CityPlan.SCREENS.get(i); if ((s.kind() == CityPlan.TEXT || s.kind() == CityPlan.DEST) && near(cam, s) && custom(i) == null) text(ps, buf, mc.font, s, t); }
        buf.endBatch();
        // screens an admin replaced with an image or GIF
        for (int i = 0; i < CityPlan.SCREENS.size(); i++) {
            String key = custom(i);
            CityPlan.Screen s = CityPlan.SCREENS.get(i);
            if (key == null || !near(cam, s)) continue;
            Images.Img img = Images.get(key);
            if (img == null) continue;
            net.minecraft.resources.ResourceLocation rl = Images.texture(img, img.frame(Util.getMillis()), 0, 1, 1);
            VertexConsumer iv = buf.getBuffer(RenderType.entityTranslucentEmissive(rl));
            image(iv, s, img.w / (float) img.h);
            buf.endBatch(RenderType.entityTranslucentEmissive(rl));
        }
        ps.popPose();
    }

    /** Lot borders on the ground: yours glow yellow, buyable ones march in white, others are faint. */
    static void lots(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        String csv = NetworkMod.clientLots;
        if (csv.isEmpty()) return;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        float t = (Util.getMillis() % 3_600_000L) / 1000f, y = Plots.GROUND + 1.03f;
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        M = ps.last().pose();
        VC = buf.getBuffer(RenderType.lightning());
        for (String part : csv.split(";")) {
            if (part.startsWith("H")) continue;
            String[] v = part.split(",");
            if (v.length < 3) continue;
            int i = Integer.parseInt(v[0]), j = Integer.parseInt(v[1]), kind = Integer.parseInt(v[2]);
            float area = v.length > 4 ? Integer.parseInt(v[4]) : Plots.LOT;
            if (i == PlotHolo.growI && j == PlotHolo.growJ && Util.getMillis() - PlotHolo.growAt < 1400)   // the square grows after an upgrade
                area = PlotHolo.growFrom + (PlotHolo.growTo - PlotHolo.growFrom) * Ui.back((Util.getMillis() - PlotHolo.growAt) / 1400f);
            if (kind == 0 && area < Plots.LOT) {   // where it will grow to: the whole lot, very faint
                float fx0 = Plots.lotX(i) + 0.15f, fz0 = Plots.lotZ(j) + 0.15f, fx1 = fx0 + Plots.LOT - 0.3f, fz1 = fz0 + Plots.LOT - 0.3f;
                for (float s = 0; s < Plots.LOT - 0.3f; s += 2f) {
                    float e1 = Math.min(s + 1, Plots.LOT - 0.3f);
                    flat(fx0 + s, fz0, fx0 + e1, fz0 + 0.12f, y, 0xFFD23F, 0.18f); flat(fx0 + s, fz1 - 0.12f, fx0 + e1, fz1, y, 0xFFD23F, 0.18f);
                    flat(fx0, fz0 + s, fx0 + 0.12f, fz0 + e1, y, 0xFFD23F, 0.18f); flat(fx1 - 0.12f, fz0 + s, fx1, fz0 + e1, y, 0xFFD23F, 0.18f);
                }
            }
            float mg = (Plots.LOT - area) / 2f;
            float x0 = Plots.lotX(i) + mg + 0.15f, z0 = Plots.lotZ(j) + mg + 0.15f, x1 = x0 + area - 0.3f, z1 = z0 + area - 0.3f;
            int rgb = kind == 0 ? 0xFFD23F : kind == 1 ? 0xF4F4F2 : kind == 3 ? 0xFF1F3D : 0x9A9A96;
            float a = kind == 0 ? 0.65f + 0.25f * Mth.sin(t * 2) : kind == 1 || kind == 3 ? 0.8f : 0.25f;
            float w = kind == 0 ? 0.3f : 0.2f;
            for (float s = 0; s < area - 0.3f; s += 1f) {
                if ((kind == 1 || kind == 3) && ((int) (s + t * 3)) % 2 == 0) continue;   // marching dashes
                float e1 = Math.min(s + 1, area - 0.3f);
                flat(x0 + s, z0, x0 + e1, z0 + w, y, rgb, a); flat(x0 + s, z1 - w, x0 + e1, z1, y, rgb, a);
                flat(x0, z0 + s, x0 + w, z0 + e1, y, rgb, a); flat(x1 - w, z0 + s, x1, z0 + e1, y, rgb, a);
            }
        }
        buf.endBatch(RenderType.lightning());
        ps.popPose();
    }

    static void flat(float x0, float z0, float x1, float z1, float y, int rgb, float a) {
        quad(new float[]{x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1}, rgb, a);
    }

    static boolean near(Vec3 cam, CityPlan.Screen s) {
        boolean ns = s.face() == 'S' || s.face() == 'N';
        double cx = ns ? s.x0() + s.w() / 2.0 : s.z0(), cz = ns ? s.z0() : s.x0() + s.w() / 2.0;
        return cam.distanceToSqr(cx, s.y0(), cz) < 260 * 260;
    }

    // ------------------------------------------------------------------ geometry helpers

    static void vtx(float x, float y, float z, int rgb, float a) { VC.addVertex(M, x, y, z).setColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, a); }

    /** Quad from 4 world points, both windings. */
    static void quad(float[] p, int rgb, float a) {
        for (int k = 0; k < 4; k++) vtx(p[k * 3], p[k * 3 + 1], p[k * 3 + 2], rgb, a);
        for (int k = 3; k >= 0; k--) vtx(p[k * 3], p[k * 3 + 1], p[k * 3 + 2], rgb, a);
    }

    /** World position of screen-local (u along the face as the viewer reads it, v up). */
    static float[] at(CityPlan.Screen s, float u, float v) {
        float y = s.y0() + v;
        return switch (s.face()) {
            case 'S' -> new float[]{s.x0() + u, y, s.z0() + 1.03f};
            case 'N' -> new float[]{s.x0() + s.w() - u, y, s.z0() - 0.03f};
            case 'E' -> new float[]{s.z0() + 1.03f, y, s.x0() + s.w() - u};
            default -> new float[]{s.z0() - 0.03f, y, s.x0() + u};
        };
    }

    static void cell(CityPlan.Screen s, float u0, float v0, float u1, float v1, int rgb, float a) {
        float[] p0 = at(s, u0, v0), p1 = at(s, u1, v0), p2 = at(s, u1, v1), p3 = at(s, u0, v1);
        quad(new float[]{p0[0], p0[1], p0[2], p1[0], p1[1], p1[2], p2[0], p2[1], p2[2], p3[0], p3[1], p3[2]}, rgb, a);
    }

    static int hsv(float h, float s, float v) { return Mth.hsvToRgb(((h % 1) + 1) % 1, s, v); }

    static float hue(int rgb) { return java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null)[0]; }

    static int mul(int rgb, float k) {
        int r = Math.min(255, (int) ((rgb >> 16 & 255) * k)), g = Math.min(255, (int) ((rgb >> 8 & 255) * k)), b = Math.min(255, (int) ((rgb & 255) * k));
        return r << 16 | g << 8 | b;
    }

    // ------------------------------------------------------------------ billboards

    static void pixels(CityPlan.Screen s, float t) {
        int w = s.w(), h = s.h();
        float baseHue = hue(s.rgb());
        switch (s.kind()) {
            case CityPlan.WAVE -> {
                for (int u = 0; u < w; u++) for (int v = 0; v < h; v++) {
                    float k = baseHue + 0.18f * Mth.sin(u * 0.35f + t * 1.6f) + 0.08f * Mth.sin(v * 0.5f - t * 2.1f);
                    cell(s, u + 0.05f, v + 0.05f, u + 0.95f, v + 0.95f, hsv(k, 0.85f, 1f), 0.85f);
                }
            }
            case CityPlan.MOSAIC -> {
                int bucket = (int) (t / 1.6f);
                for (int u = 0; u < w; u++) for (int v = 0; v < h; v++) {
                    int c = CityPlan.hash(u / 3, v / 2, bucket + s.x0());
                    float shimmer = 0.75f + 0.25f * Mth.sin(t * 4 + u * 0.7f + v);
                    int rgb = c % 4 == 0 ? s.rgb() : hsv((c % 360) / 360f, 0.75f, 1f);
                    cell(s, u + 0.05f, v + 0.05f, u + 0.95f, v + 0.95f, rgb, 0.8f * shimmer);
                }
            }
            case CityPlan.TEXT -> {
                for (int u = 0; u < w; u++) {   // moving color bars top and bottom, faint scanlines between
                    cell(s, u, h - 1.6f, u + 1, h - 0.4f, hsv(baseHue + u * 0.01f + t * 0.1f, 0.8f, 1f), 0.9f);
                    cell(s, u, 0.4f, u + 1, 1.6f, hsv(baseHue - u * 0.01f + t * 0.1f, 0.8f, 1f), 0.9f);
                }
                for (int v = 2; v < h - 2; v += 2) cell(s, 0.2f, v, w - 0.2f, v + 0.1f, s.rgb(), 0.08f);
            }
            case CityPlan.LOGO -> {   // a slow bright band sweeping down behind the logo
                float band = h - (t * 3f) % (h + 3);
                for (int u = 0; u < w; u++) cell(s, u, Math.max(0, band), u + 1, Math.min(h, band + 1.5f), 0xF4F4F2, 0.18f);
            }
            default -> {   // DEST: pulsing frame + chevrons falling toward the door
                float pulse = 0.6f + 0.4f * Mth.sin(t * 3);
                for (int u = 0; u < w; u++) { cell(s, u, 0, u + 1, 0.7f, s.rgb(), pulse); cell(s, u, h - 0.7f, u + 1, h, s.rgb(), pulse); }
                for (int v = 0; v < h; v++) { cell(s, 0, v, 0.7f, v + 1, s.rgb(), pulse); cell(s, w - 0.7f, v, w, v + 1, s.rgb(), pulse); }
                float mid = w / 2f;
                for (int k = 0; k < 3; k++) {
                    float y = (t * 2.5f + k * 1.3f) % 4f, vy = 3.2f - y * 0.7f, a = 1 - y / 4f;
                    for (int d = 0; d < 3; d++) {   // a "v" shape
                        cell(s, mid - 2.5f + d * 0.9f, vy + 1.2f - d * 0.6f, mid - 1.7f + d * 0.9f, vy + 1.8f - d * 0.6f, s.rgb(), a);
                        cell(s, mid + 1.7f - d * 0.9f, vy + 1.2f - d * 0.6f, mid + 2.5f - d * 0.9f, vy + 1.8f - d * 0.6f, s.rgb(), a);
                    }
                }
            }
        }
    }

    static boolean off(String k) { return "off".equals(NetClient.cfg.get(k)); }

    /** Media key an admin put on screen i, or null. */
    static String custom(int i) { return NetClient.screens.get(Integer.toString(i)); }

    /** An uploaded image or GIF frame, fit inside the screen, lit like a display. */
    static void image(VertexConsumer v, CityPlan.Screen s, float aspect) {
        float w = s.w() - 0.4f, h = w / aspect;
        if (h > s.h() - 0.4f) { h = s.h() - 0.4f; w = h * aspect; }
        float u0 = (s.w() - w) / 2, v0 = (s.h() - h) / 2;
        float[][] c = {at(s, u0, v0), at(s, u0 + w, v0), at(s, u0 + w, v0 + h), at(s, u0, v0 + h)};
        float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < 4; i++) {
            int k = pass == 0 ? i : 3 - i;
            v.addVertex(M, c[k][0], c[k][1], c[k][2]).setColor(255, 255, 255, 255).setUv(uv[k][0], uv[k][1])
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0, 0, 1);
        }
    }

    /** The NETWORK logo, fit to the screen, with a scanline sweep and the odd flicker. */
    static void logo(VertexConsumer lv, CityPlan.Screen s, float t) {
        float aspect = 599f / 114f, w = s.w() - 1, h = w / aspect;
        if (h > s.h() - 1) { h = s.h() - 1; w = h * aspect; }
        float u0 = (s.w() - w) / 2, v0 = (s.h() - h) / 2;
        float flick = Mth.sin(t * 9 + s.x0()) > 0.97f ? 0.5f : 1f;
        float[][] c = {at(s, u0, v0), at(s, u0 + w, v0), at(s, u0 + w, v0 + h), at(s, u0, v0 + h)};
        float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
        int a = (int) (255 * flick);
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < 4; i++) {
            int k = pass == 0 ? i : 3 - i;
            lv.addVertex(M, c[k][0], c[k][1], c[k][2]).setColor(255, 255, 255, a).setUv(uv[k][0], uv[k][1])
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0, 0, 1);
        }
    }

    /** A textured sticker on a wall: posters (lit by the street) and spray-painted logos, slightly crooked. */
    static void decal(VertexConsumer v, CityPlan.Decal d) {
        float cu = d.w() / 2, cv = d.h() / 2, r = (float) Math.toRadians(d.rot()), cs = Mth.cos(r), sn = Mth.sin(r);
        float[][] corners = {{-cu, -cv}, {cu, -cv}, {cu, cv}, {-cu, cv}};
        float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
        int a = d.tex().equals("logo") ? 220 : 255, light = d.tex().equals("poster") ? 0x00C000C0 : 0xF000F0;
        float[][] p = new float[4][];
        for (int i = 0; i < 4; i++) {
            float u = cu + corners[i][0] * cs - corners[i][1] * sn, vv = cv + corners[i][0] * sn + corners[i][1] * cs;
            float y = d.y0() + vv;
            p[i] = switch (d.face()) {
                case 'S' -> new float[]{d.x0() + u, y, d.plane() + 0.02f};
                case 'N' -> new float[]{d.x0() + d.w() - u, y, d.plane() - 0.02f};
                case 'E' -> new float[]{d.plane() + 0.02f, y, d.x0() + d.w() - u};
                default -> new float[]{d.plane() - 0.02f, y, d.x0() + u};
            };
        }
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < 4; i++) {
            int k = pass == 0 ? i : 3 - i;
            v.addVertex(M, p[k][0], p[k][1], p[k][2]).setColor(d.rgb() >> 16 & 255, d.rgb() >> 8 & 255, d.rgb() & 255, a).setUv(uv[k][0], uv[k][1])
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        }
    }

    /** Neon tubes on every tower: corners and roof line, palette colors, breathing and the odd flicker. */
    static void neon(Vec3 cam, float t) {
        int[] cols = {0xFF1F3D, 0xF4F4F2, 0xFFD23F, 0xD8C8A8, 0xFF1F3D};
        for (int[] tw : CityPlan.TOWERS) {
            float x0 = tw[0] - 0.08f, z0 = tw[1] - 0.08f, x1 = tw[2] + 1.08f, z1 = tw[3] + 1.08f, top = tw[4] + 1.05f;
            if (cam.distanceToSqr((x0 + x1) / 2, top, (z0 + z1) / 2) > 300 * 300) continue;
            int h = CityPlan.hash(tw[0], tw[1], tw[4]);
            int rgb = cols[h % cols.length];
            float a = 0.7f + 0.3f * Mth.sin(t * 1.3f + h % 7);
            if (Mth.sin(t * 17 + h) > 0.993f) a = 0.15f;
            float w = 0.18f, g = CityPlan.G + 1;
            for (float[] c : new float[][]{{x0, z0}, {x1, z0}, {x0, z1}, {x1, z1}}) {   // vertical corner tubes
                quad(new float[]{c[0] - w, g, c[1], c[0] + w, g, c[1], c[0] + w, top, c[1], c[0] - w, top, c[1]}, rgb, a);
                quad(new float[]{c[0], g, c[1] - w, c[0], g, c[1] + w, c[0], top, c[1] + w, c[0], top, c[1] - w}, rgb, a);
            }
            for (float y : new float[]{top, CityPlan.G + 5.2f}) {   // roof line and a band over the shop fronts
                quad(new float[]{x0, y - w, z0, x1, y - w, z0, x1, y + w, z0, x0, y + w, z0}, rgb, a);
                quad(new float[]{x0, y - w, z1, x1, y - w, z1, x1, y + w, z1, x0, y + w, z1}, rgb, a);
                quad(new float[]{x0, y - w, z0, x0, y - w, z1, x0, y + w, z1, x0, y + w, z0}, rgb, a);
                quad(new float[]{x1, y - w, z0, x1, y - w, z1, x1, y + w, z1, x1, y + w, z0}, rgb, a);
            }
        }
    }

    /** Bulb strings across the alley: sagging wire, warm bulbs with a slow chase. */
    static void bulbs(float t) {
        int i = 0;
        for (float[] s : CityPlan.STRINGS) {
            int n = 14;
            for (int k = 0; k <= n; k++) {
                float f = k / (float) n, sag = 1.2f * 4 * f * (1 - f);
                float x = s[0] + (s[3] - s[0]) * f, y = s[1] + (s[4] - s[1]) * f - sag, z = s[2] + (s[5] - s[2]) * f;
                float chase = 0.55f + 0.45f * Mth.sin(t * 4 - k * 0.8f + i);
                int rgb = (k + i) % 5 == 0 ? 0xFF1F3D : 0xFFD9A0;
                lamp(x, y, z, 0.06f, rgb, chase);
                lamp(x, y, z, 0.12f, rgb, 0.08f * chase);   // halo
            }
            i++;
        }
    }

    /** Light play: window glows down the shaft, warm cones under the alley lamps, a red breath from the pozo, halos on the signs. */
    static void glows(Vec3 cam, float t) {
        for (int[] w : CityPlan.GLOWS) {
            if (cam.distanceToSqr(w[0], w[1], w[2]) > 120 * 120) continue;
            float a = 0.22f + 0.12f * Mth.sin(t * 0.7f + w[1] * 0.3f);
            if (Mth.sin(t * 9 + w[1] * 7 + w[0]) > 0.985f) a = 0.03f;   // a bulb that stutters
            float x = w[0] + 0.5f + w[3] * 1.05f, z = w[2] + 0.5f + w[4] * 1.05f, y = w[1] + 0.5f, r = 1.6f;
            if (w[3] != 0) quad(new float[]{x, y - r, z - r, x, y - r, z + r, x, y + r, z + r, x, y + r, z - r}, 0xFFF2D6, a * 0.6f);
            else quad(new float[]{x - r, y - r, z, x + r, y - r, z, x + r, y + r, z, x - r, y + r, z}, 0xFFF2D6, a * 0.6f);
            lamp(x, y, z, 0.6f, 0xFFF2D6, a * 0.25f);
        }
        for (int[] l : CityPlan.LAMPS) {   // a soft cone of light under each hanging lantern
            float x = l[0] + 0.5f, y = l[1] + 0.3f, z = l[2] + 0.5f, a = 0.10f + 0.03f * Mth.sin(t * 2 + l[2]);
            int n = 10;
            for (int i = 0; i < n; i++) {
                double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                float r = 2.6f, x0 = x + (float) Math.cos(a0) * r, z0 = z + (float) Math.sin(a0) * r, x1 = x + (float) Math.cos(a1) * r, z1 = z + (float) Math.sin(a1) * r;
                vtx(x, y, z, 0xFFC27A, a); vtx(x, y, z, 0xFFC27A, a); vtx(x1, CityPlan.G + 1.02f, z1, 0xFFC27A, 0); vtx(x0, CityPlan.G + 1.02f, z0, 0xFFC27A, 0);
                vtx(x0, CityPlan.G + 1.02f, z0, 0xFFC27A, 0); vtx(x1, CityPlan.G + 1.02f, z1, 0xFFC27A, 0); vtx(x, y, z, 0xFFC27A, a); vtx(x, y, z, 0xFFC27A, a);
            }
        }
        float pz = CityPlan.DOORS[0][1] + 0.5f, breath = 0.25f + 0.2f * Mth.sin(t * 1.8f);
        for (int k = 1; k <= 4; k++) {   // stacked red squares rising out of the pozo
            float y = CityPlan.G + 0.2f + k * 0.8f, s = 1.6f + k * 0.5f, a = breath / k;
            quad(new float[]{0.5f - s, y, pz - s, 0.5f + s, y, pz - s, 0.5f + s, y, pz + s, 0.5f - s, y, pz + s}, 0xFF1F3D, a);
        }
        for (CityPlan.Decal d : CityPlan.DECALS) {   // halo behind every sign, in its color
            if (!d.tex().equals("logo") || cam.distanceToSqr(d.face() == 'E' || d.face() == 'W' ? d.plane() : d.x0(), d.y0(), d.face() == 'E' || d.face() == 'W' ? d.x0() : d.plane()) > 160 * 160) continue;
            float pad = 0.6f, a = 0.10f + 0.05f * Mth.sin(t * 2.2f + d.x0());
            float u0 = -pad, u1 = d.w() + pad, v0 = d.y0() - pad, v1 = d.y0() + d.h() + pad;
            float[] p = switch (d.face()) {
                case 'S' -> new float[]{d.x0() + u0, v0, d.plane() + 0.01f, d.x0() + u1, v0, d.plane() + 0.01f, d.x0() + u1, v1, d.plane() + 0.01f, d.x0() + u0, v1, d.plane() + 0.01f};
                case 'N' -> new float[]{d.x0() + u0, v0, d.plane() - 0.01f, d.x0() + u1, v0, d.plane() - 0.01f, d.x0() + u1, v1, d.plane() - 0.01f, d.x0() + u0, v1, d.plane() - 0.01f};
                case 'E' -> new float[]{d.plane() + 0.01f, v0, d.x0() + u0, d.plane() + 0.01f, v0, d.x0() + u1, d.plane() + 0.01f, v1, d.x0() + u1, d.plane() + 0.01f, v1, d.x0() + u0};
                default -> new float[]{d.plane() - 0.01f, v0, d.x0() + u0, d.plane() - 0.01f, v0, d.x0() + u1, d.plane() - 0.01f, v1, d.x0() + u1, d.plane() - 0.01f, v1, d.x0() + u0};
            };
            quad(p, d.rgb(), a);
        }
    }

    /** Steam rising out of the manholes. */
    @SubscribeEvent
    static void steam(net.neoforged.neoforge.client.event.ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused() || mc.level.dimension() != Lobby.WORLD || off("steam")) return;
        var r = mc.level.random;
        for (int[] m : CityPlan.MANHOLES) if (r.nextInt(3) == 0)
            mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE, m[0] + 0.2 + r.nextDouble() * 0.6, CityPlan.G + 1.0, m[1] + 0.2 + r.nextDouble() * 0.6, 0, 0.03, 0);
        if (r.nextInt(4) == 0)   // a faint red haze climbing out of the pozo
            mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME, 0.5 + (r.nextDouble() - 0.5) * 2.5, CityPlan.G - 1.5, CityPlan.DOORS[0][1] + 0.5 + (r.nextDouble() - 0.5) * 2.5, 0, 0.02, 0);
    }

    /** Big text: DEST centered and steady, TEXT scrolling across the screen. */
    static void text(PoseStack ps, MultiBufferSource buf, Font font, CityPlan.Screen s0, float t) {
        // LED texts an admin rewrote (the two slogans), everything else as built
        String txt = s0.text().equals("RODSQUARE.ONLINE") ? NetClient.cfg.getOrDefault("led1", s0.text()) : s0.text().equals("NETWORK") && s0.kind() == CityPlan.TEXT ? NetClient.cfg.getOrDefault("led2", s0.text()) : s0.text();
        CityPlan.Screen s = txt.equals(s0.text()) ? s0 : new CityPlan.Screen(s0.x0(), s0.y0(), s0.z0(), s0.w(), s0.h(), s0.face(), s0.kind(), s0.rgb(), txt.toUpperCase());
        boolean dest = s.kind() == CityPlan.DEST;
        int tw = Math.max(1, font.width(ClientEvents.vt(s.text())));
        float scale = dest ? Math.min(s.h() * 0.42f / 8f, s.w() * 0.9f / tw) : s.h() * 0.5f / 8f;
        float textW = tw * scale;
        float vTop = dest ? s.h() * 0.88f : s.h() / 2f + 4 * scale;
        float start = dest ? (s.w() - textW) / 2 : s.w() - ((t * 4f) % (s.w() + textW));
        float flick = Mth.sin(t * 11 + s.x0()) > 0.985f ? 0.4f : 1f;
        float u = start;
        for (int i = 0; i < s.text().length(); i++) {
            Component c = ClientEvents.vt(String.valueOf(s.text().charAt(i)));
            float cw = font.width(c) * scale;
            if (u >= 0 && u + cw <= s.w()) {
                float[] p = at(s, u, vTop);
                ps.pushPose();
                ps.translate(p[0], p[1], p[2]);
                switch (s.face()) { case 'N' -> ps.mulPose(Axis.YP.rotationDegrees(180)); case 'E' -> ps.mulPose(Axis.YP.rotationDegrees(90)); case 'W' -> ps.mulPose(Axis.YP.rotationDegrees(270)); default -> { } }
                ps.scale(scale, -scale, scale);
                int col = mul(s.rgb(), flick * (0.8f + 0.2f * Mth.sin(t * 3 - i * 0.4f)));
                font.drawInBatch(c, 0, 0, 0xFF000000 | col, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, 0xF000F0);
                ps.popPose();
            }
            u += cw;
        }
    }

    // ------------------------------------------------------------------ sky life

    /** Small cube of light, visible from any side. */
    static void lamp(float x, float y, float z, float r, int rgb, float a) {
        float[][] f = {
            {x - r, y - r, z + r, x + r, y - r, z + r, x + r, y + r, z + r, x - r, y + r, z + r},
            {x - r, y - r, z - r, x + r, y - r, z - r, x + r, y + r, z - r, x - r, y + r, z - r},
            {x + r, y - r, z - r, x + r, y - r, z + r, x + r, y + r, z + r, x + r, y + r, z - r},
            {x - r, y - r, z - r, x - r, y - r, z + r, x - r, y + r, z + r, x - r, y + r, z - r},
            {x - r, y + r, z - r, x + r, y + r, z - r, x + r, y + r, z + r, x - r, y + r, z + r},
            {x - r, y - r, z - r, x + r, y - r, z - r, x + r, y - r, z + r, x - r, y - r, z + r}};
        for (float[] q : f) quad(q, rgb, a);
    }

    /** Two airliners on long straight paths: red/green wingtips, white strobe, red beacon. */
    static void planes(float t) {
        float[][] paths = {{-700, 190, CityPlan.OZ - 120, 1, 0.15f}, {500, 175, CityPlan.OZ + 260, -0.6f, -0.8f}};
        for (int i = 0; i < paths.length; i++) {
            float[] p = paths[i];
            float dist = (t * 14 + i * 500) % 1400;
            float n = Mth.sqrt(p[3] * p[3] + p[4] * p[4]), dx = p[3] / n, dz = p[4] / n;
            float x = p[0] + dx * dist, z = p[2] + dz * dist, y = p[1] + Mth.sin(t * 0.2f + i) * 2;
            float lx = -dz * 6, lz = dx * 6;
            lamp(x + lx, y, z + lz, 0.35f, 0xFF2020, 1);
            lamp(x - lx, y, z - lz, 0.35f, 0x20FF40, 1);
            if ((t * 1.1f + i) % 1.2f < 0.08f) { lamp(x + lx, y, z + lz, 0.6f, 0xFFFFFF, 1); lamp(x - lx, y, z - lz, 0.6f, 0xFFFFFF, 1); }
            if ((t + i * 0.4f) % 1.6f < 0.5f) lamp(x, y + 0.8f, z, 0.35f, 0xFF1010, 1);
            lamp(x - dx * 8, y + 1, z - dz * 8, 0.25f, 0xFFFFFF, 0.6f);   // tail light
        }
    }

    /** Slow sweeping beams from a few rooftops. */
    static void searchlights(float t) {
        int i = 0;
        for (int[] b : CityPlan.SEARCHLIGHTS) {
            float ang = t * 0.25f + i * 1.7f, tilt = 0.35f + 0.1f * Mth.sin(t * 0.3f + i);
            float len = 220, dx = Mth.sin(ang) * Mth.sin(tilt), dy = Mth.cos(tilt), dz = Mth.cos(ang) * Mth.sin(tilt);
            float x0 = b[0] + 0.5f, y0 = b[1], z0 = b[2] + 0.5f, x1 = x0 + dx * len, y1 = y0 + dy * len, z1 = z0 + dz * len;
            int rgb = i % 3 == 0 ? 0xBFD8FF : i % 3 == 1 ? 0xFFE0B0 : 0xD0C0FF;
            for (int k = 0; k < 2; k++) {   // two crossed planes make a volume
                float ox = k == 0 ? 1 : 0, oz = k == 0 ? 0 : 1;
                vtx(x0 - ox * 0.6f, y0, z0 - oz * 0.6f, rgb, 0.22f); vtx(x0 + ox * 0.6f, y0, z0 + oz * 0.6f, rgb, 0.22f);
                vtx(x1 + ox * 7, y1, z1 + oz * 7, rgb, 0f); vtx(x1 - ox * 7, y1, z1 - oz * 7, rgb, 0f);
                vtx(x1 - ox * 7, y1, z1 - oz * 7, rgb, 0f); vtx(x1 + ox * 7, y1, z1 + oz * 7, rgb, 0f);
                vtx(x0 + ox * 0.6f, y0, z0 + oz * 0.6f, rgb, 0.22f); vtx(x0 - ox * 0.6f, y0, z0 - oz * 0.6f, rgb, 0.22f);
            }
            i++;
        }
    }
}
