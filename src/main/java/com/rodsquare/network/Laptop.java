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
        MeshDefinition md = new MeshDefinition();
        var b = md.getRoot().addOrReplaceChild("base", CubeListBuilder.create().texOffs(0, 0).addBox(-5f, -0.35f, -3.5f, 10f, 0.7f, 7f), PartPose.ZERO);
        b.addOrReplaceChild("lid", CubeListBuilder.create().texOffs(0, 8).addBox(-5f, -7f, -0.25f, 10f, 7f, 0.5f), PartPose.offsetAndRotation(0f, -0.35f, -3.5f, 0.26f, 0f, 0f));
        base = LayerDefinition.create(md, 64, 32).bakeRoot().getChild("base");
        lid = base.getChild("lid");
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

    static boolean holds(Player p) {
        Minecraft mc = Minecraft.getInstance();
        if (p == mc.player) return mc.screen instanceof DeckScreen d && d.mode() != DeckScreen.FLAT && (gui || !mc.options.getCameraType().isFirstPerson());   // in first person the notebook is the one in front of you
        return OPEN.contains(p.getUUID());
    }

    /** Painted once, in code: the dark body with its keys, the red mark on the cover; and the screen other people's laptops show. */
    static void paint() {
        if (ready) return;
        var tm = Minecraft.getInstance().getTextureManager();
        NativeImage body = new NativeImage(64, 32, true);
        for (int x = 0; x < 64; x++) for (int y = 0; y < 32; y++) {   // ABGR
            boolean keys = y < 7 && x >= 7 && x < 17;
            body.setPixelRGBA(x, y, keys ? ((x + y) % 2 == 0 ? 0xFF0E0E0E : 0xFF262626) : 0xFF1A1A1A);
        }
        for (int x = 9; x <= 11; x++) body.setPixelRGBA(x, 3, 0xFF3D1FFF);   // A S D, and W over them
        body.setPixelRGBA(10, 2, 0xFF3D1FFF);
        for (int x = 4; x <= 6; x++) for (int y = 11; y <= 13; y++) body.setPixelRGBA(x, y, x == 5 && y == 12 ? 0xFF3D1FFF : 0xFFF2F4F4);   // the mark on the cover
        tm.register(TEX, new DynamicTexture(body));
        NativeImage idle = new NativeImage(32, 18, true);
        for (int x = 0; x < 32; x++) for (int y = 0; y < 18; y++) {
            boolean ring = x >= 12 && x <= 19 && y >= 5 && y <= 12 && (x == 12 || x == 19 || y == 5 || y == 12), dot = x >= 15 && x <= 16 && y >= 8 && y <= 9;
            idle.setPixelRGBA(x, y, dot ? 0xFF3D1FFF : ring ? 0xFFF2F4F4 : y == 1 && x > 1 && x < 30 ? 0xFF3A3A3A : 0xFF0A0A0A);
        }
        tm.register(IDLE, new DynamicTexture(idle));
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
        base.render(ps, buf.getBuffer(RenderType.entityCutoutNoCull(TEX)), light, OverlayTexture.NO_OVERLAY);
        base.translateAndRotate(ps);
        lid.translateAndRotate(ps);
        // the screen: a lit sheet a hair in front of the lid's inner face (a framebuffer's picture has its first row at the bottom)
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(live ? LIVE : IDLE));
        PoseStack.Pose pose = ps.last();
        float x0 = 4.6f / 16, x1 = -4.6f / 16, y0 = -6.7f / 16, y1 = -0.3f / 16, z = 0.28f / 16, vt = live ? 1 : 0, vb = live ? 0 : 1;
        float[][] q = {{x0, y0, 0, vt}, {x0, y1, 0, vb}, {x1, y1, 1, vb}, {x1, y0, 1, vt}};
        for (float[] v : q) vc.addVertex(pose, v[0], v[1], z).setColor(-1).setUv(v[2], v[3]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0, 0, 1);
        Object[][] st = StickerFx.NOTEBOOKS.get(p.getUUID());   // its stickers, on the cover
        if (st != null) for (int i = 0; i < st.length; i++)
            StickerFx.quad(pose, buf, light, (String) st[i][0], (-5 + (Float) st[i][1] * 10) / 16, (-7 + (Float) st[i][2] * 7) / 16, 7f / 16, -7f / 16, (Float) st[i][3], (Float) st[i][4], -(0.27f + i * 0.004f) / 16, true);
        ps.popPose();
    }
}
