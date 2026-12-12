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

    /** The floating lot menu last of all: stickers and charms (drawn with the translucent blocks) no longer show through it. */
    @SubscribeEvent
    static void late(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.dimension() == Plots.WORLD) PlotHolo.render(e);
    }

    @SubscribeEvent
    static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        cage(e, mc);
        if (mc.level.dimension() == Lobby.WORLD) { room(e); return; }
        target = -1;
        if (mc.level.dimension() != Plots.WORLD) return;
        lots(e);
        Vec3 cam = e.getCamera().getPosition();
        if (cam.distanceToSqr(CityPlan.CX, cam.y, CityPlan.CZ) > 420 * 420) return;   // the centre is far: nothing of it to draw
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        float t = (Util.getMillis() % 3_600_000L) / 1000f;

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        M = ps.last().pose();
        VC = buf.getBuffer(RenderType.lightning());
        for (int i = 0; i < CityPlan.SCREENS.size(); i++) { CityPlan.Screen s = CityPlan.SCREENS.get(i); if (near(cam, s) && own(i)) { lift = layer(cam, s, 0); pixels(s, t); } }
        lift = 0;
        if (!off("planes")) planes(t);
        if (!off("searchlights")) searchlights(t);
        neon(cam, t);
        bulbs(t);
        screenLight(cam, t);
        buf.endBatch(RenderType.lightning());
        // logos, texts and images go in front of the pixels (layer 1)
        VertexConsumer lv = buf.getBuffer(RenderType.entityTranslucentEmissive(LOGO));
        for (int i = 0; i < CityPlan.SCREENS.size(); i++) { CityPlan.Screen s = CityPlan.SCREENS.get(i); if (s.kind() == CityPlan.LOGO && near(cam, s) && own(i)) { lift = layer(cam, s, 1); logo(lv, s, t); } }
        for (CityPlan.Decal d : CityPlan.DECALS) if (d.tex().equals("logo")) decal(lv, d);
        buf.endBatch(RenderType.entityTranslucentEmissive(LOGO));
        VertexConsumer pv = buf.getBuffer(RenderType.entityCutoutNoCull(POSTER));
        for (CityPlan.Decal d : CityPlan.DECALS) if (d.tex().equals("poster")) decal(pv, d);
        buf.endBatch(RenderType.entityCutoutNoCull(POSTER));
        for (int i = 0; i < CityPlan.SCREENS.size(); i++) { CityPlan.Screen s = CityPlan.SCREENS.get(i); if ((s.kind() == CityPlan.TEXT || s.kind() == CityPlan.DEST) && near(cam, s) && own(i)) { lift = layer(cam, s, 1); text(ps, buf, mc.font, s, t); } }
        buf.endBatch();
        // screens an admin replaced with an image or GIF
        for (int i = 0; i < CityPlan.SCREENS.size(); i++) {
            String key = custom(i);
            CityPlan.Screen s = CityPlan.SCREENS.get(i);
            if (key == null || !near(cam, s) || Halls.tex(i) != null) continue;   // (a live goes first)
            lift = layer(cam, s, 1);
            if (key.equals("#chat")) { chat(ps, buf, mc.font, s); buf.endBatch(); continue; }
            Images.Img img = Images.get(key);
            if (img == null) continue;
            // (0.73) from one picture to the next it slides, as the signs in the street do: the old one up and out, the new one in from below
            String[] sw = SWAP.computeIfAbsent(i, k -> new String[]{key, null, "0"});
            long nowMs = Util.getMillis();
            if (!key.equals(sw[0])) { sw[1] = sw[0]; sw[0] = key; sw[2] = Long.toString(nowMs); }
            float sp01 = Math.min(1, (nowMs - Long.parseLong(sw[2])) / 700f), ease = sp01 * sp01 * (3 - 2 * sp01);
            CityPlan.Spec sp = spec(i);
            Images.Img was = sp01 < 1 && sw[1] != null && !sw[1].startsWith("#") ? Images.get(sw[1]) : null;
            if (was != null) {
                net.minecraft.resources.ResourceLocation wl = Images.texture(was, was.frame(nowMs), 0, 1, 1);
                slide = ease;
                image(buf.getBuffer(RenderType.entityTranslucentEmissive(wl)), s, was.w / (float) was.h, 0, t + i * 1.7f, sp == null ? 0 : sp.fit(), sp == null ? null : sp.crop().get(sw[1]));
                buf.endBatch(RenderType.entityTranslucentEmissive(wl));
                slide = ease - 1;
            }
            net.minecraft.resources.ResourceLocation rl = Images.texture(img, img.frame(nowMs), 0, 1, 1);
            VertexConsumer iv = buf.getBuffer(RenderType.entityTranslucentEmissive(rl));
            image(iv, s, img.w / (float) img.h, was != null || sp == null ? 0 : sp.fx(), t + i * 1.7f, sp == null ? 0 : sp.fit(), sp == null ? null : sp.crop().get(key));
            buf.endBatch(RenderType.entityTranslucentEmissive(rl));
            slide = 0;
        }
        // the corridors' screens: the lives going on, whole in the frame, with who it is under them
        for (int i : Halls.screens()) {
            if (i >= CityPlan.SCREENS.size()) continue;
            CityPlan.Screen s = CityPlan.SCREENS.get(i);
            if (!near(cam, s)) continue;
            TvClient.Scr sc = Halls.tex(i);
            if (sc == null || sc.rl == null) continue;
            lift = layer(cam, s, 1);
            VertexConsumer iv = buf.getBuffer(RenderType.entityTranslucentEmissive(sc.rl));
            image(iv, s, sc.w / (float) sc.h, 0, t, 0, null);
            buf.endBatch(RenderType.entityTranslucentEmissive(sc.rl));
            com.google.gson.JsonObject o = Halls.liveFor(i);
            lift = layer(cam, s, 2); liveLabel(ps, buf, mc.font, s, o == null ? "" : NetClient.s(o, "n", "")); buf.endBatch();
        }
        // the lamp cones and halos last: the light batch writes depth, and drawn earlier its cones cut the signs behind them
        VC = buf.getBuffer(RenderType.lightning());
        glows(cam, t);
        buf.endBatch(RenderType.lightning());
        VC = buf.getBuffer(Through.GLOW);
        if (Settings.cityLights) softLights(cam, t);
        buf.endBatch(Through.GLOW);
        // the admin's edit mode: every screen outlined with its number and name, the one you look at in white
        target = -1;
        if (edit && mc.player != null && mc.player.hasPermissions(2)) {
            org.joml.Vector3f lk = mc.gameRenderer.getMainCamera().getLookVector();
            double best = 160;
            for (int i = 0; i < CityPlan.SCREENS.size(); i++) {
                CityPlan.Screen s = CityPlan.SCREENS.get(i);
                boolean ns = s.face() == 'S' || s.face() == 'N';
                double plane = s.face() == 'S' || s.face() == 'E' ? s.z0() + 1.03 : s.z0() - 0.03, dir = ns ? lk.z() : lk.x(), from = ns ? cam.z : cam.x;
                if (Math.abs(dir) < 1e-4) continue;
                double tt = (plane - from) / dir;
                if (tt <= 0 || tt >= best) continue;
                double hy = cam.y + lk.y() * tt, along = ns ? cam.x + lk.x() * tt : cam.z + lk.z() * tt;
                if (along >= s.x0() && along <= s.x0() + s.w() && hy >= s.y0() && hy <= s.y0() + s.h()) { best = tt; target = i; }
            }
            VC = buf.getBuffer(Through.QUADS);
            for (int i = 0; i < CityPlan.SCREENS.size(); i++) {
                CityPlan.Screen s = CityPlan.SCREENS.get(i);
                if (!near(cam, s)) continue;
                lift = layer(cam, s, 2);
                float th = edge(cam, s, i == target);
                int c = i == target ? 0xFFFFFF : 0xFFD23F;
                cell(s, 0, 0, s.w(), th, c, 0.95f); cell(s, 0, s.h() - th, s.w(), s.h(), c, 0.95f);
                cell(s, 0, th, th, s.h() - th, c, 0.95f); cell(s, s.w() - th, th, s.w(), s.h() - th, c, 0.95f);   // the sides between the two bars: nothing overlaps
            }
            buf.endBatch(Through.QUADS);
            // its number and name in the top left corner, on a dark plate so it reads over anything
            VC = buf.getBuffer(RenderType.debugQuads());
            for (int i = 0; i < CityPlan.SCREENS.size(); i++) {
                CityPlan.Screen s = CityPlan.SCREENS.get(i);
                if (!near(cam, s)) continue;
                lift = layer(cam, s, 2);
                float th = edge(cam, s, i == target), sc = labelScale(cam, s);
                float u1 = Math.min(s.w() - th, th + (mc.font.width(label(i)) + 4) * sc), v1 = s.h() - th, v0 = Math.max(th, v1 - 11 * sc);
                for (float[] q : new float[][]{at(s, th, v0), at(s, u1, v0), at(s, u1, v1), at(s, th, v1)}) VC.addVertex(M, q[0], q[1], q[2]).setColor(0xD8000000);
            }
            buf.endBatch(RenderType.debugQuads());
            for (int i = 0; i < CityPlan.SCREENS.size(); i++) {
                CityPlan.Screen s = CityPlan.SCREENS.get(i);
                if (!near(cam, s)) continue;
                lift = layer(cam, s, 3);
                float th = edge(cam, s, i == target), sc = labelScale(cam, s);
                line(ps, buf, mc.font, s, th + 2 * sc, s.h() - th - 1.5f * sc, sc, label(i), i == target ? 0xFFFFFFFF : 0xFFFFD23F);
            }
            buf.endBatch();
        }
        lift = 0;
        ps.popPose();
    }

    /** The colour a screen is throwing right now: its GIF's current frame, or its own animation. */
    static int screenColor(int i, CityPlan.Screen s, float t) {
        String key = custom(i);
        if (key != null) { Images.Img img = Images.get(key); if (img != null) return Images.average(img, img.frame(Util.getMillis())); }
        return switch (s.kind()) {
            case CityPlan.WAVE -> s.rgb();   // (0.73.5: its own colour, as it is: turned through the hues it came out green, yellow, cyan)
            case CityPlan.MOSAIC -> s.rgb();
            default -> s.rgb();
        };
    }

    /**
     * Light play from the giant screens: each throws its colour onto the square in front of it (a long fading
     * pool on the ground) and a halo around itself. With a GIF on it, the square changes colour with the GIF.
     */
    static void screenLight(Vec3 cam, float t) {
        for (int i = 0; i < Math.min(CityPlan.GIANT, CityPlan.SCREENS.size()); i++) {
            CityPlan.Screen s = CityPlan.SCREENS.get(i);
            if (!near(cam, s)) continue;
            int c = screenColor(i, s, t);
            lift = layer(cam, s, 0);
            float a = 0.20f + 0.04f * Mth.sin(t * 2 + i);
            float y = CityPlan.G + 1.04f + i * 0.03f, reach = 30;   // each on its own height: overlapping lights on one plane flickered in stripes
            float[] b0 = at(s, 0, 0), b1 = at(s, s.w(), 0);
            float nx = 0, nz = 0;
            switch (s.face()) { case 'S' -> nz = 1; case 'N' -> nz = -1; case 'E' -> nx = 1; default -> nx = -1; }
            vtx(b0[0], y, b0[2], c, a); vtx(b1[0], y, b1[2], c, a); vtx(b1[0] + nx * reach, y, b1[2] + nz * reach, c, 0); vtx(b0[0] + nx * reach, y, b0[2] + nz * reach, c, 0);
            vtx(b0[0] + nx * reach, y, b0[2] + nz * reach, c, 0); vtx(b1[0] + nx * reach, y, b1[2] + nz * reach, c, 0); vtx(b1[0], y, b1[2], c, a); vtx(b0[0], y, b0[2], c, a);
            // (their glow round them: softLights, with the corridors' screens, where lights add up without flickering)
            lift = 0;
        }
    }

    /**
     * The light Minecraft does not make (0.70, like the reference): a warm pool under each lamp and a glow round its
     * head, the small wall lights glowing on their wall, and each corridor screen throwing what it shows (its colour)
     * round itself, down its wall and onto the ground; the roofs' neon with a glow too. Added light, no depth written.
     */
    static void softLights(Vec3 cam, float t) {
        var c = Minecraft.getInstance().gameRenderer.getMainCamera();
        org.joml.Vector3f lv = c.getLeftVector(), uv = c.getUpVector();
        for (int[] l : CityPlan.LAMPS) {
            if (cam.distanceToSqr(l[0] + 0.5, l[1] + 0.5, l[2] + 0.5) > 96 * 96) continue;
            float x = l[0] + 0.5f, z = l[2] + 0.5f;
            disc(x, CityPlan.G + 1.01f, z, 1, 0, 0, 0, 0, 1, 5.5f, 0xFFC27A, 0.30f);   // on the ground
            disc(x, l[1] + 0.5f, z, lv.x(), lv.y(), lv.z(), uv.x(), uv.y(), uv.z(), 1.3f, 0xFFD9A0, 0.40f);   // round its head, facing you
        }
        for (int[] p : CityPlan.SPOTS) {
            if (cam.distanceToSqr(p[0] + 0.5, p[1] + 0.5, p[2] + 0.5) > 96 * 96) continue;
            float x = p[0] + 0.5f + p[3] * 0.53f, y = p[1] + 0.5f, z = p[2] + 0.5f + p[4] * 0.53f;
            disc(x, y, z, Math.abs(p[4]), 0, Math.abs(p[3]), 0, 1, 0, 2.0f, 0xFFD9A0, 0.45f);   // on its wall
            disc(x + p[3] * 0.5f, y, z + p[4] * 0.5f, lv.x(), lv.y(), lv.z(), uv.x(), uv.y(), uv.z(), 1.2f, 0xFFD9A0, 0.30f);
        }
        for (int i : CityPlan.HALL) {
            if (i >= CityPlan.SCREENS.size()) continue;
            CityPlan.Screen s = CityPlan.SCREENS.get(i);
            if (dist2(cam, s) > 110 * 110) continue;
            TvClient.Scr sc = Halls.tex(i);
            int col = sc != null ? sc.avg : screenColor(i, s, t);
            lift = layer(cam, s, 0);
            float w = s.w(), h = s.h();
            rim(s, 3, 3, col, 0.38f);   // its glow, all round
            fade(s, -0.5f, 0, w + 0.5f, 0, -0.5f, CityPlan.G + 1 - s.y0(), w + 0.5f, CityPlan.G + 1 - s.y0(), col, 0.20f);   // down its wall
            float[] b0 = at(s, -1, CityPlan.G + 1.012f - s.y0()), b1 = at(s, w + 1, CityPlan.G + 1.012f - s.y0());
            float nx = 0, nz = 0, reach = 7.5f;
            switch (s.face()) { case 'S' -> nz = 1; case 'N' -> nz = -1; case 'E' -> nx = 1; default -> nx = -1; }
            vtx(b0[0], b0[1], b0[2], col, 0.24f); vtx(b1[0], b1[1], b1[2], col, 0.24f);   // and on the ground in front
            vtx(b1[0] + nx * reach, b1[1], b1[2] + nz * reach, col, 0); vtx(b0[0] + nx * reach, b0[1], b0[2] + nz * reach, col, 0);
        }
        for (int i = 0; i < Math.min(CityPlan.GIANT, CityPlan.SCREENS.size()); i++) {   // the giants glow the same way (down to the LED line, never over it)
            CityPlan.Screen s = CityPlan.SCREENS.get(i);
            if (!near(cam, s)) continue;
            lift = layer(cam, s, 0);
            rim(s, 4, 1, screenColor(i, s, t), 0.30f);
        }
        lift = 0;
        for (int[] tw : CityPlan.TOWERS) {   // the neon's glow, above and below its line
            float x0 = tw[0] - 0.08f, z0 = tw[1] - 0.08f, x1 = tw[2] + 1.08f, z1 = tw[3] + 1.08f, y = tw[4] + 1.05f, g = 1.6f, a = 0.30f;
            if (cam.distanceToSqr(Mth.clamp(cam.x, x0, x1), y, Mth.clamp(cam.z, z0, z1)) > 300 * 300) continue;
            int col = tw.length > 5 ? tw[5] : 0xFF1F3D;
            for (float d : new float[]{-g, g}) {
                vtx(x0, y, z0, col, a); vtx(x1, y, z0, col, a); vtx(x1, y + d, z0, col, 0); vtx(x0, y + d, z0, col, 0);
                vtx(x0, y, z1, col, a); vtx(x1, y, z1, col, a); vtx(x1, y + d, z1, col, 0); vtx(x0, y + d, z1, col, 0);
                vtx(x0, y, z0, col, a); vtx(x0, y, z1, col, a); vtx(x0, y + d, z1, col, 0); vtx(x0, y + d, z0, col, 0);
                vtx(x1, y, z0, col, a); vtx(x1, y, z1, col, a); vtx(x1, y + d, z1, col, 0); vtx(x1, y + d, z0, col, 0);
            }
        }
    }

    /** A soft round light: brightest in the middle, nothing at radius r; in the plane of the two axes (a and b). */
    static void disc(float x, float y, float z, float ax, float ay, float az, float bx, float by, float bz, float r, int rgb, float a) {
        int n = 14;
        float r1 = r * 0.38f, a1 = a * 0.55f;
        for (int k = 0; k < n; k++) {
            double t0 = k * Math.PI * 2 / n, t1 = (k + 1) * Math.PI * 2 / n;
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            float ix0 = x + (ax * c0 + bx * s0) * r1, iy0 = y + (ay * c0 + by * s0) * r1, iz0 = z + (az * c0 + bz * s0) * r1;
            float ix1 = x + (ax * c1 + bx * s1) * r1, iy1 = y + (ay * c1 + by * s1) * r1, iz1 = z + (az * c1 + bz * s1) * r1;
            float ox0 = x + (ax * c0 + bx * s0) * r, oy0 = y + (ay * c0 + by * s0) * r, oz0 = z + (az * c0 + bz * s0) * r;
            float ox1 = x + (ax * c1 + bx * s1) * r, oy1 = y + (ay * c1 + by * s1) * r, oz1 = z + (az * c1 + bz * s1) * r;
            vtx(x, y, z, rgb, a); vtx(x, y, z, rgb, a); vtx(ix1, iy1, iz1, rgb, a1); vtx(ix0, iy0, iz0, rgb, a1);
            vtx(ix0, iy0, iz0, rgb, a1); vtx(ix1, iy1, iz1, rgb, a1); vtx(ox1, oy1, oz1, rgb, 0); vtx(ox0, oy0, oz0, rgb, 0);
        }
    }

    /** A screen's glow round its edges: p out at the sides and on top, below out to b; lit at the edge, nothing at the end. */
    static void rim(CityPlan.Screen s, float p, float b, int rgb, float a) {
        float w = s.w(), h = s.h();
        fade(s, 0, 0, w, 0, -p, -b, w + p, -b, rgb, a);
        fade(s, 0, h, w, h, -p, h + p, w + p, h + p, rgb, a);
        fade(s, 0, 0, 0, h, -p, -b, -p, h + p, rgb, a);
        fade(s, w, 0, w, h, w + p, -b, w + p, h + p, rgb, a);
    }

    /** On a screen's plane: a band from the edge (u0, v0)-(u1, v1), lit, out to (u2, v2)-(u3, v3), dark. */
    static void fade(CityPlan.Screen s, float u0, float v0, float u1, float v1, float u2, float v2, float u3, float v3, int rgb, float a) {
        float[] p0 = at(s, u0, v0), p1 = at(s, u1, v1), p3 = at(s, u3, v3), p2 = at(s, u2, v2);
        vtx(p0[0], p0[1], p0[2], rgb, a); vtx(p1[0], p1[1], p1[2], rgb, a); vtx(p3[0], p3[1], p3[2], rgb, 0); vtx(p2[0], p2[1], p2[2], rgb, 0);
    }

    /** Your room: the pictures you bought on the walls (and faint frames where more can go). */
    static void room(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        var rs = NetClient.roomState;
        if (!rs.has("x")) { shaftGlows(e); return; }   // still in the intro: the room isn't known yet
        Vec3 cam = e.getCamera().getPosition();
        int ox = NetClient.i(rs, "x", 0), oy = NetClient.i(rs, "y", 0), oz = NetClient.i(rs, "z", 0);
        if (cam.distanceToSqr(ox + 5, oy + 3, oz + 6) > 40 * 40) { shaftGlows(e); return; }
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        var frames = NetClient.arr(rs, "frames");
        float t = (Util.getMillis() % 3_600_000L) / 1000f;
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        M = ps.last().pose();
        VC = buf.getBuffer(RenderType.debugQuads());
        for (int i = 0; i < Rooms.FRAMES.length; i++) {
            if (i >= frames.size()) continue;
            float[][] c = frame(ox, oy, oz, i, 0.16f, 0.012f);
            quadC(c, 0xFF2B1D12);   // a dark wooden frame
            float[][] in = frame(ox, oy, oz, i, 0f, 0.02f);
            quadC(in, 0xFF050505);
        }
        buf.endBatch(RenderType.debugQuads());
        VC = buf.getBuffer(RenderType.lightning());
        for (int i = frames.size(); i < Rooms.FRAMES.length; i++) {   // where more pictures can go: a faint dashed outline
            float[][] c = frame(ox, oy, oz, i, 0f, 0.015f);
            for (int k = 0; k < 4; k++) {
                float[] p = c[k], q = c[(k + 1) % 4];
                for (int d = 0; d < 6; d += 2) {
                    float f0 = d / 6f, f1 = (d + 1) / 6f;
                    float[] a = lerp(p, q, f0), b = lerp(p, q, f1);
                    float th = 0.03f;
                    quad(new float[]{a[0], a[1] - th, a[2], b[0], b[1] - th, b[2], b[0], b[1] + th, b[2], a[0], a[1] + th, a[2]}, 0xD8C8A8, 0.10f + 0.04f * Mth.sin(t * 1.5f + i));
                }
            }
        }
        buf.endBatch(RenderType.lightning());
        for (int i = 0; i < frames.size() && i < Rooms.FRAMES.length; i++) {
            String key = frames.get(i).getAsString();
            if (key.isEmpty()) continue;
            Images.Img img = Images.get(key);
            if (img == null) continue;
            net.minecraft.resources.ResourceLocation rl = Images.texture(img, img.frame(Util.getMillis()), 0, 1, 1);
            int[] f = Rooms.FRAMES[i];
            float aspect = img.w / (float) img.h, fw = f[3], fh = f[4], w = fw, h = w / aspect;
            if (h > fh) { h = fh; w = h * aspect; }
            float u0 = (fw - w) / 2, v0 = (fh - h) / 2;
            float[][] c = framePart(ox, oy, oz, i, u0, v0, u0 + w, v0 + h, 0.03f);
            VertexConsumer iv = buf.getBuffer(RenderType.entityTranslucentEmissive(rl));
            float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
            for (int k = 0; k < 4; k++) iv.addVertex(M, c[k][0], c[k][1], c[k][2]).setColor(255, 255, 255, 255).setUv(uv[k][0], uv[k][1])
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0, 0, 1);
            for (int k = 3; k >= 0; k--) iv.addVertex(M, c[k][0], c[k][1], c[k][2]).setColor(255, 255, 255, 255).setUv(uv[k][0], uv[k][1])
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0, 0, 1);
            buf.endBatch(RenderType.entityTranslucentEmissive(rl));
        }
        ps.popPose();
    }

    static float[] lerp(float[] a, float[] b, float f) { return new float[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f}; }

    /** Corners (bottom-left, bottom-right, top-right, top-left as you look at it) of picture slot i grown by `pad`, `off` off the wall. */
    static float[][] frame(int ox, int oy, int oz, int i, float pad, float off) {
        int[] f = Rooms.FRAMES[i];
        return framePart(ox, oy, oz, i, -pad, -pad, f[3] + pad, f[4] + pad, off);
    }

    static float[][] framePart(int ox, int oy, int oz, int i, float u0, float v0, float u1, float v1, float off) {
        int[] f = Rooms.FRAMES[i];
        float y0 = oy + f[2] + v0, y1 = oy + f[2] + v1;
        return switch (f[0]) {
            case 0 -> { float x = ox + 1 + off, za = oz + f[1] + f[3] - u0, zb = oz + f[1] + f[3] - u1; yield new float[][]{{x, y0, za}, {x, y0, zb}, {x, y1, zb}, {x, y1, za}}; }
            case 1 -> { float x = ox + 10 - off, za = oz + f[1] + u0, zb = oz + f[1] + u1; yield new float[][]{{x, y0, za}, {x, y0, zb}, {x, y1, zb}, {x, y1, za}}; }
            default -> { float z = oz + 12 - off, xa = ox + f[1] + f[3] - u0, xb = ox + f[1] + f[3] - u1; yield new float[][]{{xa, y0, z}, {xb, y0, z}, {xb, y1, z}, {xa, y1, z}}; }
        };
    }

    static void quadC(float[][] c, int argb) {
        for (int k = 0; k < 4; k++) VC.addVertex(M, c[k][0], c[k][1], c[k][2]).setColor(argb);
        for (int k = 3; k >= 0; k--) VC.addVertex(M, c[k][0], c[k][1], c[k][2]).setColor(argb);
    }

    /** The intro shaft's lit windows (the only light down there). */
    static void shaftGlows(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = e.getCamera().getPosition();
        if (Math.abs(cam.z - CityPlan.SHAFT_Z) > 60) return;
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        float t = (Util.getMillis() % 3_600_000L) / 1000f;
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        M = ps.last().pose();
        VC = buf.getBuffer(RenderType.lightning());
        for (int[] w : CityPlan.GLOWS) {
            if (cam.distanceToSqr(w[0], w[1], w[2]) > 120 * 120) continue;
            float a = 0.22f + 0.12f * Mth.sin(t * 0.7f + w[1] * 0.3f);
            if (Mth.sin(t * 9 + w[1] * 7 + w[0]) > 0.985f) a = 0.03f;   // a bulb that stutters
            float x = w[0] + 0.5f + w[3] * 1.05f, z = w[2] + 0.5f + w[4] * 1.05f, y = w[1] + 0.5f, r = 1.6f;
            if (w[3] != 0) quad(new float[]{x, y - r, z - r, x, y - r, z + r, x, y + r, z + r, x, y + r, z - r}, 0xFFF2D6, a * 0.6f);
            else quad(new float[]{x - r, y - r, z, x + r, y - r, z, x + r, y + r, z, x - r, y + r, z}, 0xFFF2D6, a * 0.6f);
            lamp(x, y, z, 0.6f, 0xFFF2D6, a * 0.25f);
        }
        buf.endBatch(RenderType.lightning());
        ps.popPose();
    }

    static Vec3 lastAt;
    static long movedAt;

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
        // your own lines get out of the way when you are on them, and come half back once you stand still (to find your edges while building)
        Vec3 me = mc.player == null ? cam : mc.player.position();
        long nowMs = Util.getMillis();
        if (lastAt == null || me.distanceToSqr(lastAt) > 0.0009) { lastAt = me; movedAt = nowMs; }
        float still = Ui.smooth((nowMs - movedAt - 900) / 700f);
        java.util.Set<Long> whole = new java.util.HashSet<>();   // your lots grown whole: two of them side by side are one big square, no line between
        for (String part : csv.split(";")) {
            String[] v = part.split(",");
            if (part.startsWith("H") || v.length < 3 || Integer.parseInt(v[2]) != 0 || (v.length > 4 ? Integer.parseInt(v[4]) : Plots.LOT) < Plots.LOT) continue;
            whole.add(Plots.key(Integer.parseInt(v[0]), Integer.parseInt(v[1])));
        }
        java.util.Map<Long, Double> near = new java.util.HashMap<>();   // joined lots fade as one: by how far you are from the nearest of them
        for (long k0 : whole) {
            if (near.containsKey(k0)) continue;
            java.util.List<Long> grp = new java.util.ArrayList<>(java.util.List.of(k0));
            java.util.Set<Long> seen = new java.util.HashSet<>(grp);
            for (int q = 0; q < grp.size(); q++) {
                int gi = Plots.ki(grp.get(q)), gj = Plots.kj(grp.get(q));
                for (int[] dd : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int ni = gi + dd[0], nj = gj + dd[1];
                    long nk = Plots.key(ni, nj);
                    if (whole.contains(nk) && Math.floorDiv(ni, Plots.PER) == Math.floorDiv(gi, Plots.PER) && Math.floorDiv(nj, Plots.PER) == Math.floorDiv(gj, Plots.PER) && seen.add(nk)) grp.add(nk);
                }
            }
            double best = Double.MAX_VALUE;
            for (long k : grp) { int gi = Plots.ki(k), gj = Plots.kj(k); best = Math.min(best, Math.hypot(Math.max(0, Math.max(Plots.lotX(gi) - me.x, me.x - Plots.lotX(gi) - Plots.LOT)), Math.max(0, Math.max(Plots.lotZ(gj) - me.z, me.z - Plots.lotZ(gj) - Plots.LOT)))); }
            for (long k : grp) near.put(k, best);
        }
        for (String part : csv.split(";")) {
            if (part.startsWith("H")) continue;
            String[] v = part.split(",");
            if (v.length < 3) continue;
            int i = Integer.parseInt(v[0]), j = Integer.parseInt(v[1]), kind = Integer.parseInt(v[2]);
            if (kind != 0) continue;   // only your own lots are outlined: buying is done in CIUDAD
            float area = v.length > 4 ? Integer.parseInt(v[4]) : Plots.LOT;
            float mine = 1;
            if (kind == 0) {   // how far you are from this lot, 0 on it .. 1 from eight blocks away
                double dx = Math.max(0, Math.max(Plots.lotX(i) - me.x, me.x - Plots.lotX(i) - Plots.LOT)), dz = Math.max(0, Math.max(Plots.lotZ(j) - me.z, me.z - Plots.lotZ(j) - Plots.LOT));
                float far = Ui.smooth((float) ((near.getOrDefault(Plots.key(i, j), Math.hypot(dx, dz)) - 1.5) / 6.5));
                mine = Math.max(far, 0.5f * still);
            }
            if (i == PlotHolo.growI && j == PlotHolo.growJ && Util.getMillis() - PlotHolo.growAt < 1400)   // the square grows after an upgrade
                area = PlotHolo.growFrom + (PlotHolo.growTo - PlotHolo.growFrom) * Ui.back((Util.getMillis() - PlotHolo.growAt) / 1400f);
            if (kind == 0 && area < Plots.LOT) {   // where it will grow to: the whole lot, very faint
                float fx0 = Plots.lotX(i) + 0.15f, fz0 = Plots.lotZ(j) + 0.15f, fx1 = fx0 + Plots.LOT - 0.3f, fz1 = fz0 + Plots.LOT - 0.3f;
                for (float s = 0; s < Plots.LOT - 0.3f; s += 2f) {
                    float e1 = Math.min(s + 1, Plots.LOT - 0.3f);
                    flat(fx0 + s, fz0, fx0 + e1, fz0 + 0.12f, y, 0xFFD23F, 0.18f * mine); flat(fx0 + s, fz1 - 0.12f, fx0 + e1, fz1, y, 0xFFD23F, 0.18f * mine);
                    flat(fx0, fz0 + s, fx0 + 0.12f, fz0 + e1, y, 0xFFD23F, 0.18f * mine); flat(fx1 - 0.12f, fz0 + s, fx1, fz0 + e1, y, 0xFFD23F, 0.18f * mine);
                }
            }
            int full = v.length > 4 ? Integer.parseInt(v[4]) : Plots.LOT;
            float mgx = v.length > 6 ? Integer.parseInt(v[5]) + (full - area) / 2f : (Plots.LOT - area) / 2f, mgz = v.length > 6 ? Integer.parseInt(v[6]) + (full - area) / 2f : (Plots.LOT - area) / 2f;
            float x0 = Plots.lotX(i) + mgx + 0.15f, z0 = Plots.lotZ(j) + mgz + 0.15f, x1 = x0 + area - 0.3f, z1 = z0 + area - 0.3f;
            boolean isWhole = whole.contains(Plots.key(i, j));
            boolean jw = isWhole && Math.floorDiv(i - 1, Plots.PER) == Math.floorDiv(i, Plots.PER) && whole.contains(Plots.key(i - 1, j)), je = isWhole && Math.floorDiv(i + 1, Plots.PER) == Math.floorDiv(i, Plots.PER) && whole.contains(Plots.key(i + 1, j));
            boolean jn = isWhole && Math.floorDiv(j - 1, Plots.PER) == Math.floorDiv(j, Plots.PER) && whole.contains(Plots.key(i, j - 1)), js = isWhole && Math.floorDiv(j + 1, Plots.PER) == Math.floorDiv(j, Plots.PER) && whole.contains(Plots.key(i, j + 1));
            if (jw) x0 -= 0.15f; if (je) x1 += 0.15f; if (jn) z0 -= 0.15f; if (js) z1 += 0.15f;   // (out to the shared edge, so the lines meet the neighbour's)
            boolean first = NetworkMod.clientPlot.myLots() == 0;   // with no house yet every lot is for sale: show them quietly
            int rgb = kind == 0 ? 0xFFD23F : kind == 1 ? 0xF4F4F2 : kind == 3 ? Ui.RED & 0xFFFFFF : 0x9A9A96;
            float a = kind == 0 ? (0.65f + 0.25f * Mth.sin(t * 2)) * mine : kind == 1 ? (first ? 0.22f : 0.8f) : kind == 3 ? 0.8f : 0.25f;
            if (a < 0.01f && kind != 0) continue;   // (yours: the fill and corners stay)
            float w = kind == 0 ? 0.3f : 0.2f;
            if (kind == 0) {   // yours: the line just outside where you can break, on the ground that is not yours to dig (it never floats over a hole)
                float ex0 = Plots.lotX(i) + mgx, ez0 = Plots.lotZ(j) + mgz, ex1 = ex0 + area, ez1 = ez0 + area;
                x0 = jw ? x0 : ex0 - w; z0 = jn ? z0 : ez0 - w; x1 = je ? x1 : ex1 + w; z1 = js ? z1 : ez1 + w;
                float ca = Math.max(0.55f, a), cw = w + 0.1f, cl = Math.min(2f, (x1 - x0) / 3);   // the corners, thicker, always seen
                if (!jn && !jw) { flat(x0, z0, x0 + cl, z0 + cw, y + 0.01f, 0xFFD23F, ca); flat(x0, z0 + cw, x0 + cw, z0 + cl, y + 0.01f, 0xFFD23F, ca); }   // (0.73: no two of them over each other: where they were, they flickered)
                if (!jn && !je) { flat(x1 - cl, z0, x1, z0 + cw, y + 0.01f, 0xFFD23F, ca); flat(x1 - cw, z0 + cw, x1, z0 + cl, y + 0.01f, 0xFFD23F, ca); }
                if (!js && !jw) { flat(x0, z1 - cw, x0 + cl, z1, y + 0.01f, 0xFFD23F, ca); flat(x0, z1 - cl, x0 + cw, z1 - cw, y + 0.01f, 0xFFD23F, ca); }
                if (!js && !je) { flat(x1 - cl, z1 - cw, x1, z1, y + 0.01f, 0xFFD23F, ca); flat(x1 - cw, z1 - cl, x1, z1 - cw, y + 0.01f, 0xFFD23F, ca); }
            }
            float lx = x1 - x0, lz = z1 - z0;
            for (float s = 0; s < Math.max(lx, lz); s += 1f) {
                if ((kind == 1 && !first || kind == 3) && ((int) (s + t * 3)) % 2 == 0) continue;   // marching dashes
                if (kind == 1 && first && ((int) s) % 2 == 0) continue;
                if (s < lx) { float e1 = Math.min(s + 1, lx); if (!jn) flat(x0 + s, z0, x0 + e1, z0 + w, y, rgb, a); if (!js) flat(x0 + s, z1 - w, x0 + e1, z1, y, rgb, a); }
                if (s < lz) { float za = Math.max(z0 + s, z0 + (jn ? 0 : w)), zb = Math.min(z0 + Math.min(s + 1, lz), z1 - (js ? 0 : w)); if (zb > za) { if (!jw) flat(x0, za, x0 + w, zb, y, rgb, a); if (!je) flat(x1 - w, za, x1, zb, y, rgb, a); } }   // (not over the other two sides' ends)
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

    /** How far in front of the screen's own plane the next things are drawn: set from layer() before drawing on a screen. */
    static float lift;

    /** Depth of a screen's layers: 0 its pixels, 1 what goes over them (logo, text, image), 2 the admin's outlines. Two
     *  things on the same plane fight and flicker in stripes, so each layer has its own; and from far away the depth
     *  buffer can't tell small gaps apart, so the gaps grow with the square of the distance. */
    static float layer(Vec3 cam, CityPlan.Screen s, int layer) {
        float d2 = dist2(cam, s);
        return 0.03f * Math.max(0, d2 / 25600 - 1) + layer * 0.025f * Math.max(1, d2 / 6400);
    }

    /** Edit mode: how thick a screen's outline is and how big its label, so both are seen from afar too. */
    static float edge(Vec3 cam, CityPlan.Screen s, boolean on) {
        return Math.min(Math.max(Math.max(0.08f, s.h() * 0.015f), Mth.sqrt(dist2(cam, s)) * 0.004f) * (on ? 2 : 1), Math.min(s.w(), s.h()) / 4f);
    }
    static float labelScale(Vec3 cam, CityPlan.Screen s) { return Math.max(Math.max(0.03f, Math.min(0.3f, s.w() / 70f)), Mth.sqrt(dist2(cam, s)) * 0.002f); }
    static Component label(int i) { String n = CityPlan.name(i); return ClientEvents.vt(String.format("%02d %s", i, n.length() > 20 ? n.substring(0, 19) + "…" : n)); }

    /** Squared distance from the camera to the middle of a screen. */
    static float dist2(Vec3 cam, CityPlan.Screen s) {
        boolean ns = s.face() == 'S' || s.face() == 'N';
        return (float) cam.distanceToSqr(ns ? s.x0() + s.w() / 2.0 : s.z0(), s.y0() + s.h() / 2.0, ns ? s.z0() : s.x0() + s.w() / 2.0);
    }

    /** World position of screen-local (u along the face as the viewer reads it, v up). */
    static float[] at(CityPlan.Screen s, float u, float v) {
        float y = s.y0() + v;
        return switch (s.face()) {
            case 'S' -> new float[]{s.x0() + u, y, s.z0() + 1.03f + lift};
            case 'N' -> new float[]{s.x0() + s.w() - u, y, s.z0() - 0.03f - lift};
            case 'E' -> new float[]{s.z0() + 1.03f + lift, y, s.x0() + s.w() - u};
            default -> new float[]{s.z0() - 0.03f - lift, y, s.x0() + u};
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
            case CityPlan.WAVE -> {   // a slow wave of the screen's own colour, dark troughs
                for (int u = 0; u < w; u++) for (int v = 0; v < h; v++) {
                    float wv = 0.5f + 0.5f * Mth.sin(u * 0.3f + t * 1.4f) * Mth.sin(v * 0.4f - t * 0.9f + u * 0.05f);
                    float br = 0.25f + 0.75f * wv;
                    int c0 = s.rgb(), cw = (int) ((c0 >> 16 & 255) * br) << 16 | (int) ((c0 >> 8 & 255) * br) << 8 | (int) ((c0 & 255) * br);
                    cell(s, u + 0.05f, v + 0.05f, u + 0.95f, v + 0.95f, cw, 0.35f + 0.5f * wv);
                }
            }
            case CityPlan.MOSAIC -> {   // tiles in the city's colours (red, bone, white, black), changing every couple of seconds
                int bucket = (int) (t / 1.6f);
                int[] pal = {0xFF1F3D, 0x8A1020, 0xD8C8A8, 0x2A0A10, 0xF4F4F2, 0x140608};
                for (int u = 0; u < w; u++) for (int v = 0; v < h; v++) {
                    int c = CityPlan.hash(u / 3, v / 2, bucket + s.x0());
                    float shimmer = 0.7f + 0.3f * Mth.sin(t * 3 + u * 0.7f + v);
                    int rgb = c % 5 == 0 ? s.rgb() : pal[c % pal.length];
                    cell(s, u + 0.05f, v + 0.05f, u + 0.95f, v + 0.95f, rgb, (c % 3 == 0 ? 0.25f : 0.7f) * shimmer);
                }
            }
            case CityPlan.TEXT -> {
                for (int u = 0; u < w; u++) {   // a light running along bars of the screen's own colour, faint scanlines between
                    float run = 0.35f + 0.65f * Math.max(0, Mth.sin(u * 0.25f - t * 3f));
                    cell(s, u, h - 1.6f, u + 1, h - 0.4f, mul(s.rgb(), run), 0.85f);
                    cell(s, u, 0.4f, u + 1, 1.6f, mul(s.rgb(), 1.35f - run), 0.85f);
                }
                for (int v = 2; v < h - 2; v += 2) cell(s, 0.2f, v, w - 0.2f, v + 0.1f, s.rgb(), 0.08f);
            }
            case CityPlan.LOGO -> {   // a slow bright band sweeping down behind the logo
                float band = h - (t * 3f) % (h + 3);
                for (int u = 0; u < w; u++) cell(s, u, Math.max(0, band), u + 1, Math.min(h, band + 1.5f), 0xF4F4F2, 0.18f);
            }
            default -> {   // DEST: a pulsing frame round its name (0.70: no more chevrons over the letters)
                float pulse = 0.6f + 0.4f * Mth.sin(t * 3);
                for (int u = 0; u < w; u++) { cell(s, u, 0, u + 1, 0.7f, s.rgb(), pulse); cell(s, u, h - 0.7f, u + 1, h, s.rgb(), pulse); }
                cell(s, 0, 0.7f, 0.7f, h - 0.7f, s.rgb(), pulse); cell(s, w - 0.7f, 0.7f, w, h - 0.7f, s.rgb(), pulse);   // the sides, between the two bars
            }
        }
    }

    static boolean off(String k) { return "off".equals(NetClient.cfg.get(k)); }

    /** The admin is editing screens: outlines on, and which screen the crosshair is on (-1: none). */
    static boolean edit;
    static int target = -1;
    static final java.util.Map<String, CityPlan.Spec> SPECS = new java.util.HashMap<>();
    static java.util.List<String> pool = java.util.List.of();
    static int poolOf;
    static CityPlan.Spec spec(int i) { String raw = NetClient.screens.get(Integer.toString(i)); return raw == null ? null : SPECS.computeIfAbsent(raw, CityPlan.Spec::parse); }

    /** Under a live on a screen of the ways: "● EN VIVO" and who, small, at its bottom left. */
    static void liveLabel(PoseStack ps, MultiBufferSource buf, Font font, CityPlan.Screen s, String name) {
        float scale = Math.max(0.05f, s.h() * 0.085f / 8f), u = 0.35f, v = 0.3f + 8 * scale;
        String[] parts = {"● EN VIVO  ", name.toUpperCase()};
        int[] cols = {0xFFFF1F3D, 0xFFF4F4F2};
        for (int k = 0; k < 2; k++) {
            Component c = ClientEvents.vt(parts[k]);
            float[] p = at(s, u, v);
            ps.pushPose();
            ps.translate(p[0], p[1], p[2]);
            switch (s.face()) { case 'N' -> ps.mulPose(Axis.YP.rotationDegrees(180)); case 'E' -> ps.mulPose(Axis.YP.rotationDegrees(90)); case 'W' -> ps.mulPose(Axis.YP.rotationDegrees(270)); default -> { } }
            ps.scale(scale, -scale, scale);
            font.drawInBatch(c, 0, 0, cols[k], true, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, 0xF000F0);
            ps.popPose();
            u += font.width(c) * scale;
        }
    }

    /** The screen draws its own animation: nothing else on it, or its image is not here (yet, or it failed): never a black screen. */
    static boolean own(int i) {
        if (Halls.tex(i) != null) return false;   // a live is on it
        String k = custom(i);
        return k == null || !k.equals("#chat") && Images.get(k) == null;
    }

    /** What screen i shows right now: a media key, "#chat", or null for its own animation. Every 8 seconds the next one,
     *  on the wall clock so everybody sees the same. Screens set to AZAR draw from the images of all the AZAR screens. */
    static String custom(int i) {
        if ("on".equals(NetClient.cfg.get("randAll"))) {   // the admin's AZAR TOTAL: every screen, one of the chosen images, changing every 8 s
            String[] ks = NetClient.cfg.getOrDefault("randKeys", "").split(",");
            if (!ks[0].isEmpty()) {   // each screen on its own beat (5 to 14 s, out of step), and now and then another mode: its own animation or the chat
                long per = 5000 + Math.floorMod(CityPlan.hash(i, 7, 13), 9000), t = System.currentTimeMillis() + Math.floorMod(CityPlan.hash(i, 3, 17), (int) per);
                int slot = (int) (t / per), mode = Math.floorMod(CityPlan.hash(slot, i, 23), 20);
                if (mode == 0) return null;
                if (mode == 1) return "#chat";
                return ks[Math.floorMod(CityPlan.hash(slot, i, 11), ks.length)];
            }
        }
        CityPlan.Spec sp = spec(i);
        if (sp == null) return null;
        java.util.List<String> from = sp.keys();
        if (sp.rand()) {
            if (poolOf != NetClient.screens.hashCode()) {
                poolOf = NetClient.screens.hashCode();
                java.util.List<String> all = new java.util.ArrayList<>();
                for (String raw : NetClient.screens.values()) { CityPlan.Spec o = CityPlan.Spec.parse(raw); if (o.rand()) for (String k : o.keys()) if (!all.contains(k)) all.add(k); }
                pool = all;
            }
            from = pool;
        }
        int n = from.size() + (sp.chat() ? 1 : 0);
        if (n == 0) return null;
        long slot = System.currentTimeMillis() / 8000L;
        int pick = sp.rand() ? CityPlan.hash((int) slot, i, 11) % n : (int) Math.floorMod(slot + i, (long) n);
        return pick < from.size() ? from.get(pick) : "#chat";
    }

    static float tri(float x) { x = Math.abs(x) % 2f; return x < 1 ? x * 2 - 1 : 3 - x * 2; }
    static float[] pt(CityPlan.Screen s, float cx, float cy, float lx, float ly, float tilt) { float c = Mth.cos(tilt), n = Mth.sin(tilt); return at(s, cx + lx * c - ly * n, cy + lx * n + ly * c); }

    /** One line of text on a screen, at screen-local (u, vTop). */
    static void line(PoseStack ps, MultiBufferSource buf, Font font, CityPlan.Screen s, float u, float vTop, float scale, Component c, int argb) {
        float[] p = at(s, u, vTop);
        ps.pushPose();
        ps.translate(p[0], p[1], p[2]);
        switch (s.face()) { case 'N' -> ps.mulPose(Axis.YP.rotationDegrees(180)); case 'E' -> ps.mulPose(Axis.YP.rotationDegrees(90)); case 'W' -> ps.mulPose(Axis.YP.rotationDegrees(270)); default -> { } }
        ps.scale(scale, -scale, scale);
        font.drawInBatch(c, 0, 0, argb, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, 0xF000F0);
        ps.popPose();
    }

    /** The chat on a screen: a red header and the last lines, the newest at the bottom. */
    static void chat(PoseStack ps, MultiBufferSource buf, Font font, CityPlan.Screen s) {
        float scale = Math.max(0.05f, Math.min(s.w() / 170f, s.h() / 64f));
        int rows = Math.max(1, (int) ((s.h() - 0.6f) / (10 * scale)) - 1), cols = Math.max(6, (int) ((s.w() - 0.6f) / (6.2f * scale)));
        line(ps, buf, font, s, 0.3f, s.h() - 0.3f, scale, ClientEvents.vt("CHAT"), 0xFFFF1F3D);
        java.util.List<String[]> all = new java.util.ArrayList<>(NetClient.chat);
        if (all.isEmpty()) { line(ps, buf, font, s, 0.3f, s.h() - 0.3f - 12 * scale, scale, ClientEvents.vt("todavía nadie escribió"), 0xFF8A8A86); return; }
        int from = Math.max(0, all.size() - rows);
        for (int i = from; i < all.size(); i++) {
            String[] m = all.get(i);
            String name = m[0].isEmpty() ? "" : m[0] + ": ", txt = m[1];
            float room = (s.w() - 0.6f) / scale;   // measured in the font's own width, not counted in letters: a long message stops at the screen's edge, with "…"
            if (font.width(ClientEvents.vt(name + txt)) > room) {
                while (txt.length() > 1 && font.width(ClientEvents.vt(name + txt + "…")) > room) txt = txt.substring(0, txt.length() - 1);
                txt = txt.stripTrailing() + "…";
            }
            float vTop = s.h() - 0.3f - (i - from + 1) * 10 * scale - 2 * scale;
            Component c = ClientEvents.vt(name).copy().withStyle(st -> st.withColor(0xFFD23F)).append(ClientEvents.vt(txt).copy().withStyle(st -> st.withColor(0xF4F4F2)));
            line(ps, buf, font, s, 0.3f, vTop, scale, c, 0xFFF4F4F2);
        }
    }

    /** An uploaded image or GIF frame, fit inside the screen and lit like a display, moving with the effect the admin chose. */
    /** What each screen showed last: {now, before, since when}; and how far the picture being drawn is slid (in screens: 1 a whole one up, -1 a whole one down). */
    static final java.util.Map<Integer, String[]> SWAP = new java.util.HashMap<>();
    static float slide;
    static void image(VertexConsumer v, CityPlan.Screen s, float aspect, int fx, float t) { image(v, s, aspect, fx, t, 0, null); }
    /** fit 1 or a crop: the image fills the screen and what does not fit is cut ({centre x, centre y, zoom} of the part shown).
     *  SUBE / BAJA: as wide as the screen, running up or down through it without end, like a digital sign. */
    static void image(VertexConsumer v, CityPlan.Screen s, float aspect, int fx, float t, int fit, float[] crop) {
        float w = s.w() - 0.4f, h = w / aspect;
        if (h > s.h() - 0.4f) { h = s.h() - 0.4f; w = h * aspect; }
        float bu0 = 0, bu1 = 1, bv0 = 0, bv1 = 1;   // the part of the image in use
        int scroll = fx == 13 ? 1 : fx == 14 ? -1 : 0;
        float wh = 1;
        if (scroll != 0) { w = s.w() - 0.4f; h = s.h() - 0.4f; wh = h * aspect / w; }
        else if (fit == 1 || crop != null) {
            w = s.w() - 0.4f; h = s.h() - 0.4f;
            float sa = w / h, z = crop == null ? 1 : crop[2], ww = Math.min(1, sa / aspect) / z, hh = Math.min(1, aspect / sa) / z;
            float ccx = crop == null ? 0.5f : Math.max(ww / 2, Math.min(1 - ww / 2, crop[0])), ccy = crop == null ? 0.5f : Math.max(hh / 2, Math.min(1 - hh / 2, crop[1]));
            bu0 = ccx - ww / 2; bu1 = ccx + ww / 2; bv0 = ccy - hh / 2; bv1 = ccy + hh / 2;
        }
        float cx = s.w() / 2f, cy = s.h() / 2f, sx = 1, sy = 1, tilt = 0, ua = 0, ub = 1, va = 0, vb = 1, alpha = 1;
        int strips = scroll != 0 ? 48 : 1;
        switch (fx) {
            case 1 -> { float z = 0.16f + 0.1f * Mth.sin(t * 0.4f); ua = z * (0.5f + 0.5f * Mth.sin(t * 0.23f)); ub = ua + 1 - z; va = z * (0.5f + 0.5f * Mth.cos(t * 0.19f)); vb = va + 1 - z; }   // slow zoom and pan
            case 2 -> sx = sy = 1 + 0.05f * Math.max(0, Mth.sin(t * 5));   // heartbeat
            case 3 -> tilt = 0.06f * Mth.sin(t * 1.2f);   // sway
            case 4 -> { sx = sy = 0.45f; cx += tri(t * 0.09f) * (s.w() - w * 0.45f - 0.4f) / 2; cy += tri(t * 0.13f + 0.3f) * (s.h() - h * 0.45f - 0.4f) / 2; }   // bounces around the screen
            case 5, 6, 9, 11 -> strips = 16;
            case 8 -> alpha = Mth.sin(t * 17) > 0.6f || Mth.sin(t * 2.3f) > 0.93f ? 0.35f : 1;   // a tube about to die
            case 10 -> cy += 0.35f * Mth.sin(t * 1.4f);   // floats
            case 12 -> sx = Mth.cos(t * 1.1f);   // turns like a coin
            default -> { }
        }
        ua = bu0 + ua * (bu1 - bu0); ub = bu0 + ub * (bu1 - bu0); va = bv0 + va * (bv1 - bv0); vb = bv0 + vb * (bv1 - bv0);
        float run = scroll * t * 0.18f * wh;
        for (int k = 0; k < strips; k++) {
            float f0 = k / (float) strips, f1 = (k + 1) / (float) strips, dx = 0, bright = 1, a = alpha;
            int rgb = 0xFFFFFF;
            switch (fx) {
                case 5 -> { int seed = CityPlan.hash((int) (t * 9), k, 3); if (seed % 7 == 0) { dx = ((seed >> 3) % 9 - 4) * 0.05f * w; rgb = (seed >> 5) % 2 == 0 ? 0xFF2020 : 0x60E0FF; } }   // glitch: slices jump sideways
                case 6 -> bright = 0.5f + 0.5f * Math.max(0, 1 - Math.abs(f0 - (t * 0.5f) % 1.2f) * 6);   // a scan line climbing
                case 7 -> rgb = hsv((t * 0.15f) % 1f, 0.55f, 1f);   // colours going round
                case 9 -> a = 0.5f + 0.5f * Mth.sin(t * 0.9f - k * 0.25f) < 0.35f ? 0.12f : 1;   // blinds
                case 11 -> dx = 0.05f * w * Mth.sin(t * 2.4f + k * 0.6f);   // a wave down the image
                default -> { }
            }
            float y0 = (f0 - 0.5f) * h * sy, y1 = (f1 - 0.5f) * h * sy, x0 = (-w / 2 + dx) * sx, x1 = (w / 2 + dx) * sx;
            float[][] c = {pt(s, cx, cy, x0, y0, tilt), pt(s, cx, cy, x1, y0, tilt), pt(s, cx, cy, x1, y1, tilt), pt(s, cx, cy, x0, y1, tilt)};
            float t0 = vb - (vb - va) * f0, t1 = vb - (vb - va) * f1;
            if (scroll != 0) {   // the window runs through the image and comes round again: each slice its own piece of it
                t0 = (float) Math.floorMod((long) ((run + (1 - f0) * wh) * 100000), 100000L) / 100000f;
                t1 = t0 - wh / strips;
                if (t1 < 0) { t1 = 0; }
            }
            if (slide != 0) {   // slid, and cut to the screen
                float Y0 = cy + y0 + slide * s.h(), Y1 = cy + y1 + slide * s.h(), a0 = Math.max(Math.min(Y0, Y1), 0), a1 = Math.min(Math.max(Y0, Y1), s.h());
                if (a1 <= a0 || Y1 == Y0) continue;
                float ta = t0 + (t1 - t0) * (a0 - Y0) / (Y1 - Y0), tb = t0 + (t1 - t0) * (a1 - Y0) / (Y1 - Y0);
                c = new float[][]{pt(s, cx, cy, x0, a0 - cy, tilt), pt(s, cx, cy, x1, a0 - cy, tilt), pt(s, cx, cy, x1, a1 - cy, tilt), pt(s, cx, cy, x0, a1 - cy, tilt)};
                t0 = ta; t1 = tb;
            }
            float[][] uv = {{ua, t0}, {ub, t0}, {ub, t1}, {ua, t1}};
            int r = (int) ((rgb >> 16 & 255) * bright), gr = (int) ((rgb >> 8 & 255) * bright), b = (int) ((rgb & 255) * bright);
            for (int pass = 0; pass < 2; pass++) for (int i = 0; i < 4; i++) {
                int q = pass == 0 ? i : 3 - i;
                v.addVertex(M, c[q][0], c[q][1], c[q][2]).setColor(r, gr, b, (int) (255 * a)).setUv(uv[q][0], uv[q][1])
                    .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0, 0, 1);
            }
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

    /** Neon tubes on every tower: the roof line and over the shop fronts (none up the corners: they crossed the billboards), palette colors, breathing and the odd flicker. */
    /** Each building's roof outlined in its neon: the towers red, the avenues' buildings in their avenue's colour (0.70). */
    static void neon(Vec3 cam, float t) {
        for (int[] tw : CityPlan.TOWERS) {
            float x0 = tw[0] - 0.08f, z0 = tw[1] - 0.08f, x1 = tw[2] + 1.08f, z1 = tw[3] + 1.08f, top = tw[4] + 1.05f;
            if (cam.distanceToSqr(Mth.clamp(cam.x, x0, x1), top, Mth.clamp(cam.z, z0, z1)) > 300 * 300) continue;
            int h = CityPlan.hash(tw[0], tw[1], tw[4]);
            int rgb = tw.length > 5 ? tw[5] : 0xFF1F3D;
            float a = 0.42f + 0.18f * Mth.sin(t * 1.3f + h % 7);
            if (Mth.sin(t * 17 + h) > 0.996f) a = 0.15f;   // a flicker, now and then
            float w = 0.2f, y = top;
            quad(new float[]{x0, y - w, z0, x1, y - w, z0, x1, y + w, z0, x0, y + w, z0}, rgb, a);
            quad(new float[]{x0, y - w, z1, x1, y - w, z1, x1, y + w, z1, x0, y + w, z1}, rgb, a);
            quad(new float[]{x0, y - w, z0, x0, y - w, z1, x0, y + w, z1, x0, y + w, z0}, rgb, a);
            quad(new float[]{x1, y - w, z0, x1, y - w, z1, x1, y + w, z1, x1, y + w, z0}, rgb, a);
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

    static void box(float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
        float[][] f = {{x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1}, {x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1}, {x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0},
            {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1}, {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0}, {x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0}};
        for (float[] q : f) for (int k = 0; k < 4; k++) VC.addVertex(M, q[k * 3], q[k * 3 + 1], q[k * 3 + 2]).setColor(argb);
    }

    /**
     * The lift, going down or up: an industrial cage around you, solid (it used to be lines of light, and from above or
     * below they read as a tangle): a plate with a grate on it under your feet, four posts, a roof with a red lamp, two cables.
     */
    static void cage(RenderLevelStageEvent e, Minecraft mc) {
        if (mc.player == null || !(ClientEvents.falling || ClientEvents.rising(Util.getMillis()))) return;
        Vec3 cam = e.getCamera().getPosition();
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(true);
        float px = (float) Mth.lerp(pt, mc.player.xo, mc.player.getX()), pz = (float) Mth.lerp(pt, mc.player.zo, mc.player.getZ());
        float y0 = (float) Mth.lerp(pt, mc.player.yo, mc.player.getY()) - 0.12f, y1 = y0 + 2.9f, s = 2.3f;
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        M = ps.last().pose();
        VC = buf.getBuffer(RenderType.debugQuads());
        box(px - s, y0 - 0.12f, pz - s, px + s, y0, pz + s, 0xFF0B0B0B);                                   // the plate
        for (float o = -s; o <= s + 0.01f; o += s / 4) {                                                    // the grate on it
            box(px - s, y0, pz + o - 0.04f, px + s, y0 + 0.04f, pz + o + 0.04f, 0xFF4A453C);
            box(px + o - 0.04f, y0, pz - s, px + o + 0.04f, y0 + 0.04f, pz + s, 0xFF4A453C);
        }
        for (float y : new float[]{y0, y1 - 0.1f}) {                                                        // red rims, floor and roof
            box(px - s, y, pz - s - 0.06f, px + s, y + 0.1f, pz - s, Ui.RED); box(px - s, y, pz + s, px + s, y + 0.1f, pz + s + 0.06f, Ui.RED);
            box(px - s - 0.06f, y, pz - s, px - s, y + 0.1f, pz + s, Ui.RED); box(px + s, y, pz - s, px + s + 0.06f, y + 0.1f, pz + s, Ui.RED);
        }
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2)                             // posts
            box(px + sx * s - 0.07f, y0, pz + sz * s - 0.07f, px + sx * s + 0.07f, y1, pz + sz * s + 0.07f, 0xFF8A8070);
        box(px - s, y1, pz - s, px + s, y1 + 0.1f, pz + s, 0xFF0B0B0B);                                     // the roof
        float lamp = 0.6f + 0.4f * Mth.sin(Util.getMillis() / 260f);
        box(px - 0.4f, y1 - 0.06f, pz - 0.4f, px + 0.4f, y1, pz + 0.4f, 0xFF000000 | (int) (255 * lamp) << 16);   // its red lamp, breathing
        box(px - 0.9f, y1 + 0.1f, pz - 0.03f, px - 0.84f, y1 + 40, pz + 0.03f, 0xFF2E2E2E);                 // the cables
        box(px + 0.84f, y1 + 0.1f, pz - 0.03f, px + 0.9f, y1 + 40, pz + 0.03f, 0xFF2E2E2E);
        buf.endBatch(RenderType.debugQuads());
        ps.popPose();
    }

    /** Light play: a red breath from the pozo, its rings, halos on the signs. (The lamps' light: softLights.) */
    static void glows(Vec3 cam, float t) {
        float px = CityPlan.CX + 0.5f, pz = CityPlan.CZ + 0.5f, breath = 0.25f + 0.2f * Mth.sin(t * 1.8f), r0 = CityPlan.POZO_R + 0.5f;
        for (int k = 1; k <= 5; k++) {   // stacked red squares rising out of the pozo
            float y = CityPlan.G + 0.2f + k * 1.1f, s = r0 + k * 0.6f, a = breath / k;
            quad(new float[]{px - s, y, pz - s, px + s, y, pz - s, px + s, y, pz + s, px - s, y, pz + s}, Ui.RED & 0xFFFFFF, a);
        }
        for (int ry : CityPlan.RINGS) {   // the red rings down the hole, brighter as they go deep
            float glow = 0.35f + 0.25f * Mth.sin(t * 2 - ry * 0.2f);
            float s = r0 - 0.05f, y = ry + 0.5f;
            for (float[] side : new float[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
                if (side[0] != 0) quad(new float[]{px + side[0] * s, y - 0.5f, pz - s, px + side[0] * s, y - 0.5f, pz + s, px + side[0] * s, y + 0.5f, pz + s, px + side[0] * s, y + 0.5f, pz - s}, Ui.RED & 0xFFFFFF, glow);
                else quad(new float[]{px - s, y - 0.5f, pz + side[1] * s, px + s, y - 0.5f, pz + side[1] * s, px + s, y + 0.5f, pz + side[1] * s, px - s, y + 0.5f, pz + side[1] * s}, Ui.RED & 0xFFFFFF, glow);
            }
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
        if (mc.level == null || mc.isPaused() || mc.level.dimension() != Plots.WORLD || off("steam")) return;
        if (mc.player.distanceToSqr(CityPlan.CX, CityPlan.G, CityPlan.CZ) > 160 * 160) return;
        var r = mc.level.random;
        for (int[] m : CityPlan.MANHOLES) if (r.nextInt(3) == 0)
            mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE, m[0] + 0.2 + r.nextDouble() * 0.6, CityPlan.G + 1.0, m[1] + 0.2 + r.nextDouble() * 0.6, 0, 0.03, 0);
        if (r.nextInt(3) == 0)   // a faint red haze climbing out of the pozo
            mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME, CityPlan.CX + 0.5 + (r.nextDouble() - 0.5) * 5, CityPlan.G - 2.5, CityPlan.CZ + 0.5 + (r.nextDouble() - 0.5) * 5, 0, 0.03, 0);
    }

    /** Big text: DEST centered and steady, TEXT scrolling across the screen. */
    static void text(PoseStack ps, MultiBufferSource buf, Font font, CityPlan.Screen s0, float t) {
        int ring = s0.kind() == CityPlan.TEXT && s0.w() == 48 && s0.h() == 4 && s0.y0() == CityPlan.G + 11 ? "SENW".indexOf(s0.face()) : -1;
        if (ring >= 0) { ticker(ps, buf, font, s0, t, ring); return; }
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

    // ------------------------------------------------------------------ the ticker

    static String tick = "";
    static int[] tickCol = new int[0];
    static float[] tickW = new float[0];
    static float tickTotal;
    static String tickOf = "";

    static void piece(StringBuilder b, java.util.List<Integer> cols, String txt, int col) { for (int i = 0; i < txt.length(); i++) { b.append(txt.charAt(i)); cols.add(col); } }

    /** The line that goes round the square: the newest things first, the two slogans between them. */
    static void tickBuild(Font font) {
        String led1 = NetClient.cfg.getOrDefault("led1", "RODSQUARE.ONLINE"), led2 = NetClient.cfg.getOrDefault("led2", "NETWORK"), of = NetClient.feedVer + led1 + led2;
        if (of.equals(tickOf)) return;
        tickOf = of;
        StringBuilder b = new StringBuilder();
        java.util.List<Integer> cols = new java.util.ArrayList<>();
        String sep = "   ◆   ";
        piece(b, cols, "● EN VIVO · " + led2.toUpperCase(), 0xFF1F3D);
        java.util.List<com.google.gson.JsonObject> l = new java.util.ArrayList<>(NetClient.feed);
        java.util.Collections.reverse(l);
        if (l.isEmpty()) { piece(b, cols, sep, 0x5A5A58); piece(b, cols, "TODAVÍA NO PASÓ NADA: SALÍ AL EXTERIOR", 0xD8C8A8); }
        int n = 0;
        for (com.google.gson.JsonObject e : l) {
            piece(b, cols, sep, 0x5A5A58);
            String name = NetClient.s(e, "n", "?").toUpperCase(), v = NetClient.s(e, "v", ""), id = NetClient.s(e, "i", "");
            int q = NetClient.i(e, "q", 0);
            String item = "";
            if (v.equals("a") || v.equals("c")) {
                var rl = net.minecraft.resources.ResourceLocation.tryParse(id);
                item = rl == null ? id : net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl).getDescription().getString().toUpperCase();
            }
            piece(b, cols, name + " ", 0xFFD23F);
            switch (v) {
                case "a" -> { piece(b, cols, "+" + q + " ", 0x53FC18); piece(b, cols, item, 0xF4F4F2); }
                case "c" -> { piece(b, cols, "FABRICÓ " + q + " ", 0x00E5FF); piece(b, cols, item, 0xF4F4F2); }
                case "d" -> piece(b, cols, "MURIÓ", 0xFF1F3D);
                case "l" -> { piece(b, cols, "LOGRO: ", 0xFFD23F); piece(b, cols, id.toUpperCase(), 0xF4F4F2); }
                case "in" -> piece(b, cols, "ENTRÓ", 0x9A9A96);
                default -> piece(b, cols, "SALIÓ", 0x9A9A96);
            }
            if (++n % 6 == 0) { piece(b, cols, sep, 0x5A5A58); piece(b, cols, led1.toUpperCase(), 0xF4F4F2); }
        }
        piece(b, cols, sep, 0x5A5A58);
        tick = b.toString();
        tickCol = cols.stream().mapToInt(Integer::intValue).toArray();
        tickW = new float[tick.length()];
        tickTotal = 0;
        for (int i = 0; i < tick.length(); i++) { tickW[i] = font.width(ClientEvents.vt(String.valueOf(tick.charAt(i)))); tickTotal += tickW[i]; }
    }

    /** The four LED lines under the giant screens are one band: what leaves one on the left comes in on the next. */
    static void ticker(PoseStack ps, MultiBufferSource buf, Font font, CityPlan.Screen s, float t, int ring) {
        tickBuild(font);
        float scale = s.h() * 0.62f / 8f, W = Math.max(4 * s.w(), tickTotal * scale), vTop = s.h() / 2f + 4 * scale;
        float start = s.w() - (float) Math.floorMod((long) ((t * 5f - ring * s.w()) * 100), (long) (W * 100)) / 100f;
        for (float base = start - W; base < s.w(); base += W) {
            float u = base;
            for (int i = 0; i < tick.length(); i++) {
                float cw = tickW[i] * scale;
                if (u >= 0 && u + cw <= s.w() && tick.charAt(i) != ' ') {
                    float[] p = at(s, u, vTop);
                    ps.pushPose();
                    ps.translate(p[0], p[1], p[2]);
                    switch (s.face()) { case 'N' -> ps.mulPose(Axis.YP.rotationDegrees(180)); case 'E' -> ps.mulPose(Axis.YP.rotationDegrees(90)); case 'W' -> ps.mulPose(Axis.YP.rotationDegrees(270)); default -> { } }
                    ps.scale(scale, -scale, scale);
                    font.drawInBatch(ClientEvents.vt(String.valueOf(tick.charAt(i))), 0, 0, 0xFF000000 | tickCol[i], false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, 0xF000F0);
                    ps.popPose();
                }
                u += cw;
                if (u > s.w()) break;
            }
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
