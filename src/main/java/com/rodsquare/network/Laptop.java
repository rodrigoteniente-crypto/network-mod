package com.rodsquare.network;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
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
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * With the notebook open your figure holds one: both arms forward (ClientEvents sets the pose) and a small laptop on
 * them, its screen lit. Yours shows what your notebook shows, a frame late (DeckScreen.mirror); other people's show the
 * NETWORK mark, because what they are reading stays on their side. Seen in third person, by the others, and on the
 * figure of INICIO and INVENTARIO.
 */
public final class Laptop extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("network", "laptop_dyn"),
        LIVE = ResourceLocation.fromNamespaceAndPath("network", "laptop_live"), IDLE = ResourceLocation.fromNamespaceAndPath("network", "laptop_idle");
    /** Who else has it open: the server tells. */
    static final Set<UUID> OPEN = new HashSet<>();
    /** Set while your figure is drawn on the notebook's own pages (there the first-person rule below does not count). */
    static boolean gui;
    static boolean ready;
    final ModelPart base, lid;

    Laptop(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
        base = mesh();
        lid = base.getChild("lid");
    }

    static ModelPart mesh() {
        MeshDefinition md = new MeshDefinition();
        var b = md.getRoot().addOrReplaceChild("base", CubeListBuilder.create().texOffs(0, 0).addBox(-5f, -0.35f, -3.5f, 10f, 0.7f, 7f), PartPose.ZERO);
        b.addOrReplaceChild("lid", CubeListBuilder.create().texOffs(0, 8).addBox(-5f, -7f, -0.25f, 10f, 7f, 0.5f), PartPose.offsetAndRotation(0f, -0.35f, -3.5f, LID_TILT, 0f, 0f));
        return LayerDefinition.create(md, 64, 32).bakeRoot().getChild("base");
    }

    static final float LID_TILT = 0.26f;
    // the cover, seen from outside: its top-left corner, its width, its height, the way it faces (the model's units: y grows downwards)
    static final float[] CO = {-5f / 16, -7f / 16, -0.25f / 16}, CU = {10f / 16, 0, 0}, CV = {0, 7f / 16, 0}, CN = {0, 0, -1};
    /** The cover as a place for stickers: each half the cover's height across. */
    /** The screen, seen from in front of it (the lid's inner side, where the lit sheet is). */
    static final float[] SO = {4.6f / 16, -6.7f / 16, 0.3f / 16}, SU = {-9.2f / 16, 0, 0}, SV = {0, 6.4f / 16, 0}, SN = {0, 0, 1};
    static final StickerFx.Surf LID = new StickerFx.Surf(new float[][]{CO, SO}, new float[][]{CU, SU}, new float[][]{CV, SV}, new float[][]{CN, SN}, StickerFx.FULL, 0.5f * 7 / 16, false);   // face 0 the cover, 1 the screen
    static final ResourceLocation KEYS = ResourceLocation.fromNamespaceAndPath("network", "laptop_keys");
    static ModelPart shown;
    static ResourceLocation tex(int k) { return ResourceLocation.fromNamespaceAndPath("network", "laptop_dyn" + k); }
    static ResourceLocation idle(int k) { return ResourceLocation.fromNamespaceAndPath("network", "laptop_idle" + k); }
    static int colOf(java.util.UUID u) { return (StickerFx.LOOKS.getOrDefault(u, 1) >> 5) & 7; }

    /** The stickers on a cover (the pose is the lid's): {key, x, y, rot, ...}. */
    static void stickers(PoseStack.Pose pose, MultiBufferSource buf, int light, Object[][] st) {
        if (st != null) for (int i = 0; i < st.length; i++) {
            RenderType rt = StickerFx.type((String) st[i][0]);
            StickerFx.shine = st[i].length > 4 && StickerFx.holo((Integer) st[i][4]);
            if (rt != null) for (int ps2 = 0; ps2 < 2; ps2++) {   // the picture, then its light on top: holographic colours or a gloss
                RenderType use = ps2 == 0 ? rt : StickerFx.light((String) st[i][0]);
                if (use == null) break;
                StickerFx.pass = ps2 == 0 ? 0 : StickerFx.shine ? 1 : 2;
                float sz = st[i].length > 7 ? (Float) st[i][7] : 1;   // each its own size
                int f = st[i].length > 5 && (Integer) st[i][5] == 1 ? 1 : 0;   // on the cover or on the screen
                StickerFx.face(pose, buf.getBuffer(use), f == 1 ? 0xF000F0 : light, LID.o()[f], LID.u()[f], LID.v()[f], LID.n()[f], LID, f, (Float) st[i][1], (Float) st[i][2], LID.su(f) * sz, LID.sv(f) * sz, (Float) st[i][3], (0.03f + i * 0.004f + ps2 * 0.04f) / 16, 0);
            }
            StickerFx.pass = 0;
        }
        StickerFx.shine = false;
    }

    /** The keyboard, as on the notebook you open with N: dark red keys in rows, W A S D lit (the pose is the base's). */
    static void deck(PoseStack.Pose pose, MultiBufferSource buf, int light, int rgb) { deck(pose, buf, light, rgb, 0); }
    static void deck(PoseStack.Pose pose, MultiBufferSource buf, int light, int rgb, int style) {   // as the big notebook draws them: W A S D lit in your colour, the rest dark and filling up with the radio's beat
        Uniform.white();
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(Uniform.WHITE));
        float x0 = -4.7f / 16, x1 = 4.7f / 16, z0 = -3.0f / 16, z1 = 3.2f / 16, y = -0.37f / 16;
        quad(vc, pose, x0, z0, x1, z1, y, 0xFF0C0C0C, light);
        int cols = 14, rows = 5;
        float kw = (x1 - x0) / cols, kd = (z1 - z0) * 5 / 7 / rows;
        for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) {
            boolean red = (r == 1 && c == 2) || (r == 2 && c >= 1 && c <= 3);
            float lvl = (c < cols / 2 ? RadioClient.bass : RadioClient.treble) * (0.75f + 0.25f * ((c * 17) % 7) / 6f);
            float beat = !RadioClient.on || red ? 0 : Math.max(0, Math.min(1, lvl * rows * 1.2f - (rows - 1 - r)));
            int edge = red ? 0xFF000000 | rgb : NbStyle.key(style, r, c, 0xFF000000 | rgb, beat, net.minecraft.Util.getMillis());
            float kx = x0 + c * kw + kw * 0.1f, kz = z0 + r * kd + kd * 0.1f;
            quad(vc, pose, kx, kz, kx + kw * 0.8f, kz + kd * 0.8f, y - 0.004f, edge, light);
            quad(vc, pose, kx + kw * 0.15f, kz + kd * 0.15f, kx + kw * 0.65f, kz + kd * 0.65f, y - 0.006f, red ? 0xFF000000 | rgb : 0xFF0A0A0A, light);
        }
    }
    /** The body: as painted (black, the colour's mark on it), or another shell's colour all over. */
    static void body(ModelPart m, PoseStack ps, MultiBufferSource buf, int light, int col, int shell) {
        if (shell == 0 || NbStyle.gone(shell)) { m.render(ps, buf.getBuffer(RenderType.entityCutoutNoCull(tex(col))), light, OverlayTexture.NO_OVERLAY); return; }
        Uniform.white();
        m.render(ps, buf.getBuffer(RenderType.entityCutoutNoCull(Uniform.WHITE)), light, OverlayTexture.NO_OVERLAY, NbStyle.shell(shell, net.minecraft.Util.getMillis(), 0));
    }
    static void quad(VertexConsumer vc, PoseStack.Pose pose, float x0, float z0, float x1, float z1, float y, int col, int light) {
        for (float[] v : new float[][]{{x0, z0}, {x0, z1}, {x1, z1}, {x1, z0}}) vc.addVertex(pose, v[0], y, v[1]).setColor(col).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, -1, 0);
    }

    /** The notebook on its own, for looking at it from every side. */
    static void show(PoseStack ps, MultiBufferSource buf, int light, Object[][] st) {
        paint();
        if (shown == null) shown = mesh();
        var me = Minecraft.getInstance().player;
        int[] sty = me == null ? new int[]{0, 0} : StickerFx.nbStyle(me.getUUID());
        body(shown, ps, buf, light, me == null ? 0 : colOf(me.getUUID()), sty[0]);
        ps.pushPose();
        shown.translateAndRotate(ps);
        deck(ps.last(), buf, light, me == null ? StickerFx.KEYCOLS[0] : StickerFx.keyCol(me.getUUID()), sty[1]);
        shown.getChild("lid").translateAndRotate(ps);
        stickers(ps.last(), buf, light, st);
        ps.popPose();
    }

    /** The game's own layer for what you hold, let through except while the hands are busy with the notebook. */
    static final class Gate extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        final RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> inner;
        Gate(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent, RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> inner) { super(parent); this.inner = inner; }
        @Override
        public void render(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p, float limb, float amount, float partial, float age, float yaw, float pitch) {
            if (!holds(p)) inner.render(ps, buf, light, p, limb, amount, partial, age, yaw, pitch);
        }
    }

    public static boolean holds(Player p) {
        Minecraft mc = Minecraft.getInstance();
        if (p == mc.player) return mc.screen instanceof SkinScreen || mc.screen instanceof DeckScreen d && d.mode() != DeckScreen.FLAT && (gui || !mc.options.getCameraType().isFirstPerson());   // (on your whole figure too, open)   // in first person the notebook is the one in front of you
        return OPEN.contains(p.getUUID());
    }

    /** Painted once, in code: the dark body with its keys, the red mark on the cover; and the screen other people's laptops show. */
    static void paint() {
        if (ready) return;
        var tm = Minecraft.getInstance().getTextureManager();
        for (int k = 0; k < 8; k++) {   // one of each for each colour a player can pick: its mark, its lit keys, its idle screen
        int rgb = StickerFx.KEYCOLS[k], col = 0xFF000000 | (rgb & 0xFF) << 16 | rgb & 0xFF00 | rgb >> 16 & 0xFF;
        NativeImage body = new NativeImage(64, 32, true);
        for (int x = 0; x < 64; x++) for (int y = 0; y < 32; y++) {   // ABGR
            boolean keys = y < 7 && x >= 7 && x < 17;
            body.setPixelRGBA(x, y, keys ? 0xFF121212 : 0xFF1A1A1A);   // (a checker here showed as dashed lines round the keys)
        }
        for (int x = 9; x <= 11; x++) body.setPixelRGBA(x, 3, col);   // A S D, and W over them
        body.setPixelRGBA(10, 2, col);
        for (int x = 4; x <= 6; x++) for (int y = 11; y <= 13; y++) body.setPixelRGBA(x, y, x == 5 && y == 12 ? col : 0xFFF2F4F4);   // the mark on the cover
        tm.register(tex(k), new DynamicTexture(body));
        NativeImage idle = new NativeImage(32, 18, true);
        for (int x = 0; x < 32; x++) for (int y = 0; y < 18; y++) {
            boolean ring = x >= 12 && x <= 19 && y >= 5 && y <= 12 && (x == 12 || x == 19 || y == 5 || y == 12), dot = x >= 15 && x <= 16 && y >= 8 && y <= 9;
            idle.setPixelRGBA(x, y, dot ? col : ring ? 0xFFF2F4F4 : y == 1 && x > 1 && x < 30 ? 0xFF3A3A3A : 0xFF0A0A0A);
        }
        tm.register(idle(k), new DynamicTexture(idle));
        }
        NativeImage keys = new NativeImage(112, 56, true);   // 14 x 5 keys and a strip below them; ABGR
        for (int x = 0; x < 112; x++) for (int y = 0; y < 56; y++) {
            int c = x / 8, r = y / 8;
            boolean edge = r < 5 && (x % 8 == 1 || x % 8 == 6 || y % 8 == 1 || y % 8 == 6) && x % 8 >= 1 && x % 8 <= 6 && y % 8 >= 1 && y % 8 <= 6;
            boolean wasd = r == 1 && c == 2 || r == 2 && c >= 1 && c <= 3;
            keys.setPixelRGBA(x, y, edge ? (wasd ? 0xFFFFFFFF : 0xFF5E5E5E) : 0xFF1E1E1E);   // grey: each player's colour tints it (red gives the old look)
        }
        tm.register(KEYS, new DynamicTexture(keys));
        ready = true;
    }

    @Override
    public void render(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p, float limb, float amount, float partial, float age, float yaw, float pitch) {
        if (p.isInvisible() || p.isSpectator() || !holds(p)) return;
        paint();
        var m = getParentModel();
        boolean live = p == Minecraft.getInstance().player && DeckScreen.mirror != null;
        ps.pushPose();
        m.body.translateAndRotate(ps);
        ps.translate(3.2f / 16, 6.2f / 16, -6.5f / 16);   // over the left forearm, level, a little turned towards you
        ps.mulPose(Axis.YP.rotation(-0.18f));
        int[] sty = StickerFx.nbStyle(p.getUUID());
        body(base, ps, buf, light, colOf(p.getUUID()), sty[0]);
        base.translateAndRotate(ps);
        deck(ps.last(), buf, light, StickerFx.keyCol(p.getUUID()), sty[1]);
        lid.translateAndRotate(ps);
        // the screen: a lit sheet a hair in front of the lid's inner face (a framebuffer's picture has its first row at the bottom)
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(live ? LIVE : idle(colOf(p.getUUID()))));
        PoseStack.Pose pose = ps.last();
        float x0 = 4.6f / 16, x1 = -4.6f / 16, y0 = -6.7f / 16, y1 = -0.3f / 16, z = 0.28f / 16, vt = live ? 1 : 0, vb = live ? 0 : 1;
        float[][] q = {{x0, y0, 0, vt}, {x0, y1, 0, vb}, {x1, y1, 1, vb}, {x1, y0, 1, vt}};
        for (float[] v : q) vc.addVertex(pose, v[0], v[1], z).setColor(-1).setUv(v[2], v[3]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0, 0, 1);
        stickers(pose, buf, light, StickerFx.NOTEBOOKS.get(p.getUUID()));
        ps.popPose();
    }
}
