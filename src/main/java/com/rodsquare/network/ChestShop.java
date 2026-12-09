package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import com.mojang.math.Axis;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** TIENDA → COFRES: the six skins, each on a chest turning. Bought once, worn by any chest of yours (PERSONALIZAR on the chest). */
final class ChestShop extends DeckScreen {
    final long openedAt = Util.getMillis();
    ChestShop() { super(Component.literal("COFRES")); NetClient.send("ckMine", null); }
    @Override int tabIndex() { return RoomScreen.TIENDA; }
    static int[] rect(int i) { return new int[]{16 + i * 96, 66, 90, 214}; }
    void rebuild() { rebuildWidgets(); }

    @Override
    void build() {
        tabs(tabIndex());
        addRenderableWidget(new NButton(16, 304, 80, 16, ClientEvents.vt("◀ TIENDA"), b -> { RoomScreen.tab = RoomScreen.TIENDA; RoomScreen.warm = true; NetClient.send("roomPc", Map.of("quiet", 1)); }, false));
        for (int i = 1; i < ChestLooks.SKIN.length; i++) {
            int s = i;
            int[] r = rect(i - 1);
            if (ChestSkin.owns(s)) addRenderableWidget(new NButton(r[0] + 11, r[1] + 186, 68, 16, ClientEvents.vt("TUYA"), b -> { }, true));
            else addRenderableWidget(new NButton(r[0] + 11, r[1] + 186, 68, 16, ClientEvents.vt(String.valueOf(ChestLooks.PRICE)), b -> NetClient.send("ckBuy", Map.of("s", s)), false).primary(RED).icon(net.minecraft.world.item.Items.DIAMOND));
        }
    }

    static net.minecraft.world.level.block.entity.ChestBlockEntity chest;

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float a = easeOut((now - openedAt) / 300f);
        g.fill(0, 0, VW, VH, 0xFF070707);
        header(g, 1);
        label(g, "SKINS DE COFRE  ·  SE COMPRAN UNA VEZ Y VAN EN TODOS TUS COFRES  ·  EL COLOR ES GRATIS", 16, 48, 0.8f, alpha(MUTED, a));
        if (chest == null) chest = new net.minecraft.world.level.block.entity.ChestBlockEntity(BlockPos.ZERO, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        var rd = minecraft.getBlockEntityRenderDispatcher().getRenderer(chest);
        for (int i = 1; i < ChestLooks.SKIN.length; i++) {
            int[] r = rect(i - 1);
            boolean hot = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3], mine = ChestSkin.owns(i);
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], alpha(hot ? 0xFF181818 : 0xFF101010, a));
            g.renderOutline(r[0], r[1], r[2], r[3], alpha(mine ? YELLOW : hot ? TEXT : LINE, a));
            g.fill(r[0], r[1], r[0] + r[2], r[1] + 2, alpha(mine ? YELLOW : RED, a));
            if (rd != null && a > 0.5f) {   // the chest, turning, wearing it
                g.flush();
                scissor(g, r[0] + 1, r[1] + 3, r[0] + r[2] - 1, r[1] + 150);
                var ps = g.pose();
                ps.pushPose();
                ps.translate(r[0] + r[2] / 2f, r[1] + 78, 300);
                ps.scale(46, -46, 46);
                ps.mulPose(Axis.XP.rotationDegrees(22));
                ps.mulPose(Axis.YP.rotation((hot ? now / 600f : now / 1500f) + i));
                ps.translate(-0.5f, -0.5f, -0.5f);
                ChestSkin.preview = new int[]{i, 0};
                com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
                try { rd.render(chest, 0, ps, g.bufferSource(), 0xF000F0, OverlayTexture.NO_OVERLAY); } catch (Exception ignored) { }
                ChestSkin.preview = null;
                g.flush();
                com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
                ps.popPose();
                unscissor(g);
            }
            String nm = ChestLooks.SKIN[i];
            float sc = Math.min(1.1f, (r[2] - 8) / (float) Math.max(1, width(nm, 1f)));
            label(g, nm, r[0] + (r[2] - width(nm, sc)) / 2, r[1] + 160, sc, alpha(TEXT, a));
            String sub = mine ? "ya es tuya" : "para tus cofres";
            label(g, sub, r[0] + (r[2] - width(sub, 0.8f)) / 2, r[1] + 174, 0.8f, alpha(mine ? YELLOW : MUTED, a));
        }
        if (now - StickerScreen.saidAt < 6000 && !StickerScreen.said.isEmpty()) label(g, StickerScreen.said.toUpperCase(java.util.Locale.ROOT), 104, 308, 0.85f, alpha(StickerScreen.saidOk ? CYAN : RED, a));
        else body(g, "Abrí un cofre tuyo y tocá PERSONALIZAR: ahí le ponés la skin y el color.", 104, 308, alpha(MUTED, a));
    }
}
