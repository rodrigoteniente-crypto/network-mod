package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import com.mojang.math.Axis;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** TIENDA → MOCHILAS: the five there are, turning, each with its price. Bought, it is a thing in your inventory; worn from INVENTARIO, over your own. */
final class BagShop extends DeckScreen {
    final long openedAt = Util.getMillis();
    BagShop() { super(Component.literal("MOCHILAS")); NetClient.send("stGet", null); }
    @Override int tabIndex() { return RoomScreen.TIENDA; }
    static int[] rect(int i) { return new int[]{16 + i * 115, 66, 108, 214}; }

    @Override
    void build() {
        tabs(tabIndex());
        addRenderableWidget(new NButton(16, 304, 80, 16, ClientEvents.vt("◀ TIENDA"), b -> { RoomScreen.tab = RoomScreen.TIENDA; RoomScreen.warm = true; NetClient.send("roomPc", Map.of("quiet", 1)); }, false));
        for (int i = 0; i < Geo.FILES.length; i++) {
            int m = i + 1;
            int[] r = rect(i);
            addRenderableWidget(new NButton(r[0] + 20, r[1] + 186, 68, 16, ClientEvents.vt(String.valueOf(Geo.PRICES[i])), b -> NetClient.send("bagBuy", Map.of("m", m)), false).primary(RED).icon(net.minecraft.world.item.Items.DIAMOND));
        }
    }

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float a = easeOut((now - openedAt) / 300f);
        g.fill(0, 0, VW, VH, 0xFF070707);
        header(g, 1);
        label(g, "MOCHILAS  ·  SE LLEVAN ENCIMA DE LA TUYA (QUE GUARDA SUS PARCHES Y COLGANTES)", 16, 48, 0.8f, alpha(MUTED, a));
        for (int i = 0; i < Geo.FILES.length; i++) {
            int[] r = rect(i);
            boolean hot = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], alpha(hot ? 0xFF181818 : 0xFF101010, a));
            g.renderOutline(r[0], r[1], r[2], r[3], alpha(hot ? TEXT : LINE, a));
            g.fill(r[0], r[1], r[0] + r[2], r[1] + 2, alpha(RED, a));
            Geo geo = Geo.get(i + 1);
            if (geo != null && a > 0.5f) {
                g.flush();
                scissor(g, r[0] + 1, r[1] + 3, r[0] + r[2] - 1, r[1] + 150);
                var ps = g.pose();
                ps.pushPose();
                ps.translate(r[0] + r[2] / 2f, r[1] + 80, 300);
                float s = i < 1 ? 120 : i < 3 ? 100 : 78;
                ps.scale(s, s, -s);
                ps.mulPose(Axis.XP.rotation(-0.25f));
                ps.mulPose(Axis.YP.rotation((hot ? now / 600f : now / 1500f) + i + (float) Math.PI));
                ps.translate(0, -6f / 16, -5f / 16);
                com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
                geo.render(ps, g.bufferSource(), 0xF000F0);
                g.flush();
                com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
                ps.popPose();
                unscissor(g);
            }
            float sc = Math.min(1.1f, (r[2] - 8) / (float) Math.max(1, width(Geo.NAMES[i], 1f)));
            label(g, Geo.NAMES[i], r[0] + (r[2] - width(Geo.NAMES[i], sc)) / 2, r[1] + 160, sc, alpha(TEXT, a));
            String sub = i < 1 ? "chica" : i < 3 ? "mediana" : "grande";
            label(g, sub, r[0] + (r[2] - width(sub, 0.8f)) / 2, r[1] + 174, 0.8f, alpha(MUTED, a));
        }
        if (now - StickerScreen.saidAt < 6000 && !StickerScreen.said.isEmpty()) label(g, StickerScreen.said.toUpperCase(java.util.Locale.ROOT), 104, 308, 0.85f, alpha(StickerScreen.saidOk ? CYAN : RED, a));
        else body(g, "Modelos: Modern Backpacks, de nokosse (GPL-3.0).", 104, 308, alpha(MUTED, a));
    }
}
