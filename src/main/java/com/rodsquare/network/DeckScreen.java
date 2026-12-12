package com.rodsquare.network;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;

/**
 * Every screen that lives on the notebook. The screen draws itself flat, in the notebook's own 600×338 units, into a
 * texture; that texture is then shown on a real notebook standing in front of you in perspective (lid, keys, glow),
 * with the world behind. The mouse is carried back from the window onto the notebook's screen, so the screens
 * themselves never know they are tilted.
 *
 * Three ways of showing it: FRONT (your PC, big, the world zoomed in and blurred behind), SIDE (small and to the
 * right, for the map while you keep walking) and FLAT (the whole window, no notebook: the menu when you enter).
 */
abstract class DeckScreen extends Screen {
    static final int VW = 600, VH = 338, SS = 4;   // 4: the fonts are drawn four times over, so each of their dots lands on one of the texture's
    static final int FRONT = 0, SIDE = 1, FLAT = 2;
    /** The notebook's measures, in its own units: screen 6 × 3.38, a bezel around it, the deck with the keys. */
    static final float SX = 3f, S0 = 0.30f, S1 = S0 + 3.38f, LX = 3.16f, LTOP = S1 + 0.14f, BX = 3.22f, BZ = 4.3f;

    static TextureTarget fb;
    /** The screen as it was a frame ago, small: what the laptop in your figure's hands shows (the screen cannot be read while it is being drawn). */
    static TextureTarget mirror;

    static void mirror(Minecraft mc) {
        if (mirror == null) {
            mirror = new TextureTarget(VW, VH, false, Minecraft.ON_OSX);
            mirror.setClearColor(0, 0, 0, 1);
            mc.getTextureManager().register(Laptop.LIVE, new net.minecraft.client.renderer.texture.AbstractTexture() {
                @Override public void load(net.minecraft.server.packs.resources.ResourceManager m) { }
                @Override public int getId() { return mirror.getColorTextureId(); }
            });
        }
        mirror.clear(Minecraft.ON_OSX);
        mirror.bindWrite(true);
        fb.blitToScreen(VW, VH, true);
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.enableDepthTest(); RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();   // (the copy leaves both off)
    }
    static long lidAt, closedAt;
    static int closedMode = -1;
    /** The lid's place in front of the eye as it was last drawn, and the lens it was drawn with: the mouse uses them. */
    static final Matrix4f LID = new Matrix4f();
    static float tan = 0.34f, aspect = 1.78f;
    /** 0 in front of you .. 1 small at the side: the notebook glides from one place to the other. */
    static float sideF, closedFront;
    static long placedAt;
    /** True while a screen draws itself into the notebook's texture: cut-outs are then in the notebook's units. */
    static boolean inFb;

    protected DeckScreen(Component title) { super(title); }

    /** The widgets to draw on the notebook's screen (the game would draw them on the window). */
    final java.util.List<Renderable> drawn = new java.util.ArrayList<>();
    @Override protected <T extends net.minecraft.client.gui.components.events.GuiEventListener & Renderable & net.minecraft.client.gui.narration.NarratableEntry> T addRenderableWidget(T w) { drawn.add(w); return super.addRenderableWidget(w); }
    @Override protected void clearWidgets() { drawn.clear(); super.clearWidgets(); }

    int mode() { return NetClient.entryOn ? FLAT : SIDE; }   // (from the entry menu every page stays whole-window, as that menu is)
    /** Widgets, in notebook units. */
    abstract void build();
    /** The screen's picture, in notebook units; the widgets are drawn after it. */
    abstract void drawUi(GuiGraphics g, int mx, int my, float pt);

    @Override
    protected void init() {
        width = VW; height = VH;
        long now = Util.getMillis();
        if (now - closedAt > 200) { lidAt = now; sideF = mode() == SIDE ? 1 : 0; }   // it was shut: the lid opens again, already where it goes
        closedAt = Long.MAX_VALUE / 2;
        build();
    }

    @Override public void removed() { if (RadioClient.on) RadioClient.cardAt = Util.getMillis(); closedAt = Util.getMillis(); closedMode = mode(); closedFront = mode() == FLAT ? 0 : (1 - sideF) * open(); super.removed(); }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
    @Override public boolean isPauseScreen() { return false; }

    /** How open the lid is, 0..1. */
    float open() {
        if (mode() == FLAT) return 1;
        float o = Ui.easeOut((Util.getMillis() - lidAt) / 620f);
        float c = closing();
        return c >= 0 ? o * (1 - Ui.smooth(c / 0.4f)) : o;   // (0.75.1) shutting: the lid comes down in the first part of it
    }
    /** Shutting: since when (0: not), and how long the lid takes. While it does, nothing on it answers. */
    /** For the photos: the shutting held at this point of it, 0..1 (-1: as it goes). */
    static float shotClose = -1;
    long closingAt;
    static final float SHUT = 520f;
    /** How far into shutting, 0..1 (-1: not shutting). */
    float closing() { return shotClose >= 0 ? shotClose : closingAt > 0 ? Math.min(1, (Util.getMillis() - closingAt) / SHUT) : -1; }
    /** (0.75.1) Shut, the notebook is lifted and tipped towards you, so its cover (and what you stuck on it) is seen; then it goes down out of sight. */
    static float tip;
    @Override public void onClose() {
        if (mode() == FLAT || closingAt > 0 || minecraft == null) { super.onClose(); return; }
        closingAt = Util.getMillis();
    }

    /** The world behind zooms in while your PC is open in front of you (and comes back when it shuts). */
    static float fovFactor() {
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        float o = mc.screen instanceof DeckScreen d ? (d.mode() == FLAT ? 0 : Ui.easeOut((now - lidAt) / 700f) * (1 - sideF)) : closedFront * (1 - Ui.easeOut((now - closedAt) / 380f));
        return 1 - 0.5f * Math.max(0, Math.min(1, o));
    }

    @Override
    public final void render(GuiGraphics g, int rmx, int rmy, float pt) {
        Minecraft mc = minecraft;
        if (closingAt > 0 && Util.getMillis() - closingAt >= SHUT) { mc.setScreen(null); return; }
        int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
        float open = open();
        place(W, H, open);
        float[] m = toUi(rmx, rmy);
        int mx = Math.round(m[0]), my = Math.round(m[1]);

        // behind: the world, blurred and darker when the PC is in front; untouched for the map at the side
        if (mode() == FRONT) { renderBlurredBackground(pt); g.fill(0, 0, W, H, Ui.alpha(0xFF000000, 0.45f * open)); }
        if (mode() == FLAT && this instanceof MenuScreen ms && ms.flat() && mc.level != null) { g.flush(); Noir.apply(pt); }
        if (mode() == FLAT) backdrop(g, W, H);
        g.flush();

        // the screen's picture, flat, into its own texture
        if (fb == null) { fb = new TextureTarget(VW * SS, VH * SS, true, Minecraft.ON_OSX); fb.setFilterMode(9729); }
        boolean clear = mode() == FLAT;
        fb.setClearColor(0.027f, 0.027f, 0.027f, clear ? 0 : 1);
        fb.clear(Minecraft.ON_OSX);
        fb.bindWrite(true);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, VW, VH, 0, 1000, 300000), VertexSorting.ORTHOGRAPHIC_Z);
        g.pose().pushPose();
        inFb = true;
        if (RadioClient.on) g.pose().translate(0, -RadioClient.level * 1.6f, 0);   // everything on the screen nods with the music, a little, more the louder it is
        drawUi(g, mx, my, pt);
        for (Renderable r : drawn) r.render(g, mx, my, pt);
        g.pose().popPose();
        onScreen(g);
        g.flush();
        inFb = false;
        RenderSystem.restoreProjectionMatrix();
        mc.getMainRenderTarget().bindWrite(true);
        if (mode() != FLAT) mirror(mc);

        if (mode() == FLAT) flat(g, W, H); else notebook(W, H, open);
    }

    /** What is behind the FLAT menu. */
    void backdrop(GuiGraphics g, int W, int H) { }

    // ------------------------------------------------------------------ where the notebook is

    void place(int W, int H, float open) {
        aspect = W / (float) H;
        tan = (float) Math.tan(Math.toRadians(19));
        long now = Util.getMillis();
        float t = (now % 100000) / 1000f;
        float phi = (float) Math.toRadians(88 - 95 * open);   // shut on its keys -> a little past upright
        sideF += ((mode() == SIDE ? 1 : 0) - sideF) * Math.min(1, (now - placedAt) / 110f);
        placedAt = now;
        float s = Ui.smooth(sideF);
        // in front: the lid takes four fifths of the window's width if its height fits, and a strip of keys shows under it
        float df = Math.max(2 * LX / (0.80f * 2 * tan * aspect), (LTOP + 0.75f) / (2 * tan));
        // at the side: about half the window, turned towards you, all of it inside the right edge (its right side comes nearer, so it is measured there)
        float ds = Math.max(7.17f, 2 * LX / (0.576f * 2 * tan * aspect));   // (a fifth bigger than it was)
        float sy = (float) Math.sin(Math.toRadians(17)), cy = (float) Math.cos(Math.toRadians(17));
        float xs = (ds - LX * sy) * tan * aspect - LX * cy - 0.22f;
        float d = df + (ds - df) * s, x = xs * s, y = (-df * tan + 0.62f) * (1 - s) + (-ds * tan + 0.9f) * s;
        float cl = closing(), show = cl < 0 ? 0 : Ui.smooth((cl - 0.15f) / 0.4f), drop = cl < 0 ? 0 : Ui.smooth((cl - 0.8f) / 0.2f);
        tip = (float) Math.toRadians(40) * show;
        d += 3.4f * show; y += 2.4f * show - 6f * drop; x *= 1 - 0.5f * show;
        x += FirstPerson.hudX() * 0.012f + (float) Math.sin(t * 0.9) * 0.015f;   // it is in your hand: it trails the look and the step a little
        y += -FirstPerson.hudY() * 0.012f + (float) Math.sin(t * 1.3) * 0.012f;
        LID.identity().translate(x, y, -d).rotateY((float) Math.toRadians(-5 - 12 * s + Math.sin(t * 0.6) * 0.5)).rotateX(phi + tip);
    }

    /** Window point -> the notebook screen's own units (it may fall outside the screen: then nothing is under it). */
    float[] toUi(double mx, double my) {
        Minecraft mc = Minecraft.getInstance();
        int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
        if (mode() == FLAT) { float[] r = flatRect(W, H); return new float[]{(float) ((mx - r[0]) / r[2] * VW), (float) ((my - r[1]) / r[3] * VH)}; }
        Vector3f dir = new Vector3f((float) (2 * mx / W - 1) * tan * aspect, (float) (1 - 2 * my / H) * tan, -1);
        Matrix4f inv = new Matrix4f(LID).invert();
        Vector3f o = inv.transformPosition(new Vector3f()), d = inv.transformDirection(dir);
        if (Math.abs(d.z) < 1e-5f) return new float[]{-999, -999};
        float k = -o.z / d.z;
        if (k <= 0) return new float[]{-999, -999};
        float lx = o.x + d.x * k, ly = o.y + d.y * k;
        return new float[]{(lx + SX) / (2 * SX) * VW, (S1 - ly) / (S1 - S0) * VH};
    }

    /** The way back of toUi, through the very lens the notebook is drawn with (the screenshot run clicks with it and checks one against the other). */
    float[] toWindow(float ux, float uy) {
        Minecraft mc = Minecraft.getInstance();
        int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
        if (mode() == FLAT) { float[] r = flatRect(W, H); return new float[]{r[0] + ux / VW * r[2], r[1] + uy / VH * r[3]}; }
        Vector3f n = new Matrix4f().setPerspective((float) Math.toRadians(38), aspect, 0.1f, 200f).mul(LID).transformProject(new Vector3f(-SX + ux / VW * 2 * SX, S1 - uy / VH * (S1 - S0), 0));
        return new float[]{(n.x + 1) / 2 * W, (1 - n.y) / 2 * H};
    }

    /** Where the flat picture goes on the window: as big as fits, in the middle. */
    float[] flatRect(int W, int H) {
        float s = Math.min(W / (float) VW, H / (float) VH), w = VW * s, h = VH * s;
        return new float[]{(W - w) / 2, (H - h) / 2, w, h};
    }

    // ------------------------------------------------------------------ putting the picture on the window

    void flat(GuiGraphics g, int W, int H) {
        float[] r = flatRect(W, H);
        Matrix4f pm = g.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(1, 771);   // the texture already carries its own transparency
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, fb.getColorTextureId());
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bb.addVertex(pm, r[0], r[1] + r[3], 0).setUv(0, 0); bb.addVertex(pm, r[0] + r[2], r[1] + r[3], 0).setUv(1, 0);
        bb.addVertex(pm, r[0] + r[2], r[1], 0).setUv(1, 1); bb.addVertex(pm, r[0], r[1], 0).setUv(0, 1);
        BufferUploader.drawWithShader(bb.buildOrThrow());
        RenderSystem.defaultBlendFunc();
    }

    void notebook(int W, int H, float open) {
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setPerspective((float) Math.toRadians(38), aspect, 0.1f, 200f), VertexSorting.DISTANCE_TO_ORIGIN);
        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix(); mv.identity(); RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest(); RenderSystem.disableCull(); RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, 1);

        // the deck: same hinge as the lid, lying towards you
        Vector3f hinge = LID.transformPosition(new Vector3f());
        float yaw = (float) Math.atan2(LID.m02(), LID.m00());   // the lid's turn, without its tilt
        Matrix4f deck = new Matrix4f().translate(hinge).rotateY(-yaw).rotateX((float) Math.toRadians(7) + tip);
        float lit = Math.max(0, (open - 0.5f) * 2);   // the screen's light comes on in the second half of the opening
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int[] sty = Minecraft.getInstance().player == null ? new int[]{0, 0} : StickerFx.nbStyle(Minecraft.getInstance().player.getUUID());
        long tnow = net.minecraft.Util.getMillis();
        int sh = NbStyle.shell(sty[0], tnow, 0), sh2 = NbStyle.shell(sty[0], tnow, 0.5f);   // its shell (the black one as it always was)
        boolean plain = sty[0] == 0 || NbStyle.gone(sty[0]);
        xz(bb, deck, -BX, 0, BX, BZ, 0, plain ? 0xFF1C1C1C : sh, plain ? 0xFF0C0C0C : NbStyle.dark(sh2, 0.55f));
        xz(bb, deck, -BX, 0, BX, 0.05f, 0, plain ? 0xFF3A3A3A : NbStyle.mix(sh, 0xFFFFFFFF, 0.2f), plain ? 0xFF2A2A2A : sh);                       // the hinge's edge
        xz(bb, deck, -BX, BZ - 0.06f, BX, BZ, 0, plain ? 0xFF2E2E2E : NbStyle.dark(sh, 0.8f), plain ? 0xFF3A3A3A : NbStyle.mix(sh, 0xFFFFFFFF, 0.15f));                 // the front edge
        int cols = 14, rows = 5;
        float kw = (2 * BX - 0.9f) / cols, kd = 0.44f;
        for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) {
            float x = -BX + 0.45f + c * kw, z = 0.42f + r * (kd + 0.08f);
            boolean red = (r == 1 && c == 2) || (r == 2 && c >= 1 && c <= 3);   // W over A S D
            var op = Minecraft.getInstance().options;
            boolean held = red && raw(r == 1 ? op.keyUp : c == 1 ? op.keyLeft : c == 2 ? op.keyDown : op.keyRight);   // the key you walk with goes down, lit
            int kc = mine();
            float lvl = (c < cols / 2 ? RadioClient.bass : RadioClient.treble) * (0.75f + 0.25f * ((c * 17) % 7) / 6f);
            float beat = !RadioClient.on || red ? 0 : Math.max(0, Math.min(1, lvl * rows * 1.2f - (rows - 1 - r)));   // each column fills from the row nearest you upwards, as the bars of a mixer
            int edge = red ? Ui.alpha(kc, held ? 1 : 0.35f + 0.65f * lit) : NbStyle.key(sty[1], r, c, kc, beat, tnow);
            float dn = held ? 0.003f : 0;
            xz(bb, deck, x, z, x + kw - 0.08f, z + kd, 0.004f - dn, edge, edge);
            xz(bb, deck, x + 0.03f, z + 0.03f, x + kw - 0.11f, z + kd - 0.03f, 0.006f - dn, held ? mixRgb(0xFF070707, kc, 0.5f) : 0xFF070707, held ? mixRgb(0xFF070707, kc, 0.36f) : 0xFF0A0A0A);   // (pressed: lit in your colour, not always red)
        }
        xz(bb, deck, -1.0f, 3.1f, 1.0f, BZ - 0.25f, 0.004f, 0xFF2A2A2A, 0xFF2A2A2A);       // the touchpad
        xz(bb, deck, -0.97f, 3.13f, 0.97f, BZ - 0.28f, 0.006f, 0xFF101010, 0xFF0D0D0D);
        xz(bb, deck, -BX, 0, BX, 2.6f, 0.008f, Ui.alpha(mine(), 0.20f * lit), mine() & 0xFFFFFF);   // the screen's light on the keys

        // the lid: its cover while it is still shut over the keys, its inside once it faces you
        Vector3f n = LID.transformDirection(new Vector3f(0, 0, 1)), c = LID.transformPosition(new Vector3f(0, LTOP / 2, 0));
        boolean inside = -(n.x * c.x + n.y * c.y + n.z * c.z) > 0;
        if (!inside) {
            xy(bb, LID, -LX, 0, LX, LTOP, plain ? 0xFF1A1A1A : sh, plain ? 0xFF101010 : NbStyle.dark(sh2, 0.6f));
            xy(bb, LID, -0.22f, LTOP / 2 - 0.22f, 0.22f, LTOP / 2 + 0.22f, mine(), mine());
        } else {
            xy(bb, LID, -LX, 0, LX, LTOP, plain ? 0xFF141414 : NbStyle.dark(sh, 0.7f), plain ? 0xFF1C1C1C : sh2);
            xy(bb, LID, -SX - 0.03f, S0 - 0.03f, SX + 0.03f, S1 + 0.03f, 0xFF000000, 0xFF000000);
        }
        BufferUploader.drawWithShader(bb.buildOrThrow());
        if (!inside) cover(tnow);

        if (inside) {
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, fb.getColorTextureId());
            RenderSystem.setShaderColor(lit, lit, lit, 1);
            BufferBuilder tb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            tb.addVertex(LID, -SX, S0, 0).setUv(0, 0); tb.addVertex(LID, SX, S0, 0).setUv(1, 0);
            tb.addVertex(LID, SX, S1, 0).setUv(1, 1); tb.addVertex(LID, -SX, S1, 0).setUv(0, 1);
            BufferUploader.drawWithShader(tb.buildOrThrow());
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder gb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            // glass: a soft light across the top left corner
            gb.addVertex(LID, -SX, S1, 0).setColor(Ui.alpha(0xFFFFFFFF, 0.07f * lit)); gb.addVertex(LID, -SX + 3.4f, S1, 0).setColor(0x00FFFFFF);
            gb.addVertex(LID, -SX + 1.2f, S0, 0).setColor(0x00FFFFFF); gb.addVertex(LID, -SX, S0, 0).setColor(Ui.alpha(0xFFFFFFFF, 0.03f * lit));
            BufferUploader.drawWithShader(gb.buildOrThrow());
        }

        RenderSystem.enableCull(); RenderSystem.enableDepthTest();
        mv.popMatrix(); RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
    }

    /** A quad standing in the lid's plane: colour a at the top, b at the bottom. */
    static void xy(BufferBuilder bb, Matrix4f m, float x0, float y0, float x1, float y1, int top, int bottom) {
        bb.addVertex(m, x0, y0, 0).setColor(bottom); bb.addVertex(m, x1, y0, 0).setColor(bottom);
        bb.addVertex(m, x1, y1, 0).setColor(top); bb.addVertex(m, x0, y1, 0).setColor(top);
    }

    /** A quad lying on the deck: colour a at the hinge side, b towards you. */
    static void xz(BufferBuilder bb, Matrix4f m, float x0, float z0, float x1, float z1, float y, int far, int near) {
        bb.addVertex(m, x0, y, z0).setColor(far); bb.addVertex(m, x1, y, z0).setColor(far);
        bb.addVertex(m, x1, y, z1).setColor(near); bb.addVertex(m, x0, y, z1).setColor(near);
    }

    // ------------------------------------------------------------------ the mouse, carried onto the screen

    /** At the side: a drag that begins off the notebook turns your head, as the mouse does when no screen is up. */
    boolean look;

    @Override public final boolean mouseClicked(double x, double y, int b) {
        if (closingAt > 0) return true;
        float[] m = toUi(x, y);
        look = mode() == SIDE && (m[0] < 0 || m[1] < 0 || m[0] >= VW || m[1] >= VH);
        if (!look && b == 0 && m[1] >= 8 && m[1] < 30 && m[0] >= VW - 70 && m[0] < VW - 8 && minecraft.player != null && minecraft.player.hasPermissions(2) && !NetClient.asUser) {   // the clock, for the admin: the hidden page
            StickerScreen.admin = true; StickerScreen.tab = StickerScreen.CREAR; StickerScreen.page = 0; minecraft.setScreen(new StickerScreen()); return true;
        }
        return look || down(m[0], m[1], b);
    }
    @Override public final boolean mouseReleased(double x, double y, int b) {
        if (look) { look = false; return true; }
        float[] m = toUi(x, y);
        return up(m[0], m[1], b);
    }
    @Override public final boolean mouseDragged(double x, double y, int b, double dx, double dy) {
        if (look) {
            double f = minecraft.options.sensitivity().get() * 0.6 + 0.2, k = f * f * f * 8 * minecraft.getWindow().getGuiScale();
            if (minecraft.player != null) minecraft.player.turn(dx * k, dy * k);
            return true;
        }
        float[] m = toUi(x, y), p = toUi(x - dx, y - dy);
        return dragged(m[0], m[1], b, m[0] - p[0], m[1] - p[1]);
    }
    @Override public final boolean mouseScrolled(double x, double y, double sx, double sy) { float[] m = toUi(x, y); return wheeled(m[0], m[1], sx, sy); }
    @Override public final void mouseMoved(double x, double y) { float[] m = toUi(x, y); pointed(m[0], m[1]); }

    /** The same, already in the notebook's units: what its screens override. */
    boolean down(double mx, double my, int b) { return super.mouseClicked(mx, my, b); }
    boolean up(double mx, double my, int b) { return super.mouseReleased(mx, my, b); }
    boolean dragged(double mx, double my, int b, double dx, double dy) { return super.mouseDragged(mx, my, b, dx, dy); }
    boolean wheeled(double mx, double my, double sx, double sy) { return super.mouseScrolled(mx, my, sx, sy); }
    void pointed(double mx, double my) { super.mouseMoved(mx, my); }

    // ------------------------------------------------------------------ what every screen of the notebook shares

    /** NETWORK, then (as widgets) the tabs; on the right your saved diamonds, who is in the city, the time; a white rule under it all. */
    static void header(GuiGraphics g, float a) {
        Brand.network(g, 16 + 44, 9, 88, a, 0);
        java.time.LocalTime lt = java.time.LocalTime.now();
        String clock = String.format("%02d:%02d", lt.getHour(), lt.getMinute());
        int cx = VW - 16 - Ui.width(clock, 1.3f);
        Ui.label(g, clock, cx, 13, 1.3f, Ui.alpha(Ui.SOFT, a));
        var conn = Minecraft.getInstance().getConnection();   // (0.74.2) everyone on the server: the ones outside too
        String on = String.valueOf(conn != null ? conn.getOnlinePlayers().size() : NetClient.i(NetClient.roomPc, "city", 0));
        int ox = cx - 12 - Ui.width(on, 1.3f);
        Ui.label(g, on, ox, 13, 1.3f, Ui.alpha(Ui.TEXT, a));
        g.fill(ox - 9, 15, ox - 3, 21, Ui.alpha(Ui.GREEN, a));
        String d = String.valueOf(NetClient.i(NetClient.roomPc, "safe", NetClient.i(NetClient.me, "safe", 0)));
        int dx = ox - 20 - Ui.width(d, 1.3f);
        Ui.label(g, d, dx, 13, 1.3f, Ui.alpha(Ui.CYAN, a));
        if (a > 0.5f) ClientEvents.icon(g, net.minecraft.world.item.Items.DIAMOND, dx - 14, 10, 0.75f);
        g.fill(16, 34, VW - 16, 35, Ui.alpha(Ui.TEXT, a));
    }

    /** Which of TU PC's tabs this screen is (-1: none). */
    int tabIndex() { return -1; }

    void goTab(int idx) {
        var j = RoomScreen.jump(idx);
        if (j != null) { minecraft.setScreen(j); return; }
        RoomScreen.tab = idx;
        RoomScreen.warm = true;
        NetClient.send("roomPc", java.util.Map.of("quiet", 1));
    }

    /** Q and E walk the tabs, in the order they stand, from any of their screens. */
    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (super.keyPressed(key, scan, mods)) return true;
        int at = tabIndex();
        boolean q = key == org.lwjgl.glfw.GLFW.GLFW_KEY_Q, e = key == org.lwjgl.glfw.GLFW.GLFW_KEY_E;
        if (at < 0 || !q && !e || getFocused() instanceof net.minecraft.client.gui.components.EditBox) return false;
        java.util.List<Integer> shown = new java.util.ArrayList<>();
        for (int i : RoomScreen.ORDER) if (RoomScreen.shown(i)) shown.add(i);
        int i = Math.max(0, shown.indexOf(at));
        goTab(shown.get((i + (e ? 1 : shown.size() - 1)) % shown.size()));
        return true;
    }

    /** The tabs of TU PC on a screen that is not theirs (a map): choosing one goes back to them. */
    /** How TU PC's tabs fit between the logo and the diamonds: {letter size, gap}. */
    static float[] tabFit() {
        var font = Minecraft.getInstance().font;
        int x = 112, text = 0, n = 0;
        for (int i : RoomScreen.ORDER) if (RoomScreen.shown(i)) { text += font.width(ClientEvents.vt(RoomScreen.TABS[i])); n++; }
        int right = VW - 16 - Ui.width("00:00", 1.3f) - 12 - Ui.width("99", 1.3f) - 20 - Ui.width("9999", 1.3f) - 14 - 12;
        int pad = Math.max(5, Math.min(10, (right - x - Math.round(text * RoomScreen.TAB)) / Math.max(1, n)));
        return new float[]{Math.min(RoomScreen.TAB, (right - x - pad * n - n) / (float) Math.max(1, text)), pad};
    }
    void tabs(int on) {
        int x = 112, text = 0, n = 0;
        for (int i : RoomScreen.ORDER) if (RoomScreen.shown(i)) { text += minecraft.font.width(ClientEvents.vt(RoomScreen.TABS[i])); n++; }
        // they end clear of the diamonds: the room there is to the count's left (as header() lays it out), shared out; the letters shrink only if even tight they do not fit
        java.time.LocalTime lt = java.time.LocalTime.now();
        int right = VW - 16 - Ui.width("00:00", 1.3f) - 12 - Ui.width("99", 1.3f) - 20 - Ui.width("9999", 1.3f) - 14 - 12;   // (fixed, as for the widest numbers: the gaps stay the same on every page)
        float[] fit = tabFit();
        int pad = (int) fit[1];
        float sc = fit[0];
        for (int i : RoomScreen.ORDER) {
            int idx = i;
            if (!RoomScreen.shown(i)) continue;
            Ui.Tab t = addRenderableWidget(new Ui.Tab(x, 11, RoomScreen.TABS[i], sc, i == on, pad, b -> {
                var j = RoomScreen.jump(idx);
                if (j != null) { minecraft.setScreen(j); return; }
                RoomScreen.tab = idx;
                RoomScreen.warm = true;
                NetClient.send("roomPc", java.util.Map.of("quiet", 1));   // its numbers come fresh, and it opens on that tab
            }));
            t.dot = i == RoomScreen.TELE && !TvClient.live.isEmpty();   // (0.75) someone is showing their screen right now
            x += t.getWidth();
        }
    }

    /** A cut-out that works on the notebook and on the plain window alike (the HUD's minimap draws the same map). */
    static void scissor(GuiGraphics g, int x0, int y0, int x1, int y1) { if (inFb) clip(g, x0, y0, x1, y1); else g.enableScissor(x0, y0, x1, y1); }
    static void unscissor(GuiGraphics g) { if (inFb) unclip(g); else g.disableScissor(); }

    /** A cut-out for what follows, in notebook units (the game's own works in window pixels, not on this texture). */
    static void clip(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.flush();
        RenderSystem.enableScissor(x0 * SS, (VH - y1) * SS, Math.max(0, x1 - x0) * SS, Math.max(0, y1 - y0) * SS);
    }
    static void unclip(GuiGraphics g) { g.flush(); RenderSystem.disableScissor(); }

    /** (0.75) The stickers on your notebook's cover, on the lid while it is shut or shutting: where the others see them (face 0 of Laptop.LID: from its top left, seen from outside). */
    static void cover(long now) {
        var p = Minecraft.getInstance().player;
        Object[][] l = p == null ? null : StickerFx.NOTEBOOKS.get(p.getUUID());
        if (l == null) return;
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        for (Object[] e : l) {
            if (e.length < 6 || (Integer) e[5] != 0) continue;
            Images.Img im = Images.get((String) e[0]);
            if (im == null) continue;
            float side = 0.5f * LTOP * (e.length > 7 ? (Float) e[7] : 1), cx = LX * (1 - 2 * (Float) e[1]), cy = LTOP * (1 - (Float) e[2]);
            float cos = (float) Math.cos(Math.toRadians((Float) e[3])), sin = (float) Math.sin(Math.toRadians((Float) e[3]));
            RenderSystem.setShaderTexture(0, Images.texture(im, im.frame(now), 0, 1, 1));
            BufferBuilder tb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
            for (float[] q : uv) {   // (as StickerFx.face turns it: the picture's corner, back to where it lies on the cover; outside's right is our left)
                float s2 = q[0] - 0.5f, t2 = q[1] - 0.5f, a = cos * s2 - sin * t2, b = sin * s2 + cos * t2;
                tb.addVertex(LID, cx - a * side, cy - b * side, -0.004f).setUv(q[0], q[1]);
            }
            BufferUploader.drawWithShader(tb.buildOrThrow());
        }
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
    }

    /** The stickers you stuck on your notebook's screen (PERSONALIZAR → NOTEBOOK, its inside): over everything, where you put them. */
    static void onScreen(GuiGraphics g) {
        var p = Minecraft.getInstance().player;
        Object[][] l = p == null ? null : StickerFx.NOTEBOOKS.get(p.getUUID());
        if (l == null) return;
        for (Object[] e : l) {
            if (e.length < 6 || (Integer) e[5] != 1) continue;
            float sz = e.length > 7 ? (Float) e[7] : 1, side = Laptop.LID.size() / Laptop.SV[1] * VH * sz;   // as big as on the screen in 3D: its height against the screen's
            g.pose().pushPose();
            g.pose().translate((Float) e[1] * VW, (Float) e[2] * VH, 900);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((Float) e[3]));
            g.pose().translate(-side / 2, -side / 2, 0);
            StickerScreen.thumb(g, (String) e[0], 0, 0, Math.round(side));
            g.pose().popPose();
        }
    }

    /** Your colour as the others see it on your notebook (what you chose in PERSONALIZAR): the one in front of you matches. */
    static int mine() { var p = Minecraft.getInstance().player; return p == null ? Settings.keys : 0xFF000000 | StickerFx.keyCol(p.getUUID()); }

    static int mixRgb(int a, int b, float t) {
        int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t), g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t), bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** A key as the keyboard has it right now (the game's own "is down" is off while any screen is up). */
    static boolean raw(KeyMapping k) {
        return k.getKey().getType() == InputConstants.Type.KEYSYM && InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), k.getKey().getValue());
    }

    /** With the notebook at the side you keep walking: the movement is read straight from the keyboard while this screen is up. */
    static void walk(net.minecraft.client.player.Input in) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof DeckScreen ds) || ds.mode() != SIDE || NetClient.entryOn || ds.getFocused() instanceof EditBox) return;   // (not from the entry menu: there you are waiting for the lift)
        var o = mc.options;
        in.up = raw(o.keyUp); in.down = raw(o.keyDown); in.left = raw(o.keyLeft); in.right = raw(o.keyRight);
        in.jumping = raw(o.keyJump); in.shiftKeyDown = raw(o.keyShift);
        float slow = in.shiftKeyDown ? 0.3f : 1;
        in.forwardImpulse = (in.up == in.down ? 0 : in.up ? 1 : -1) * slow;
        in.leftImpulse = (in.left == in.right ? 0 : in.left ? 1 : -1) * slow;
        if (mc.player != null && in.up && !in.shiftKeyDown && raw(o.keySprint)) mc.player.setSprinting(true);
    }
}
