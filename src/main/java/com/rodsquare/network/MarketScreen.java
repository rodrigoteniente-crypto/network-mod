package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * MERCADO: what people put up for sale (only personalised things, worn or new), each at the diamonds its owner asks.
 * Left: what is for sale (yours marked, to take back). Right: what you carry that you can sell, and the price.
 */
final class MarketScreen extends DeckScreen {
    static JsonObject state;
    final long openedAt = Util.getMillis();
    static int page, pick = -1;
    static boolean mine;
    static String price = "";
    EditBox priceBox;

    MarketScreen() { super(Component.literal("MERCADO")); NetClient.send("mkGet", null); }
    @Override int tabIndex() { return RoomScreen.MERCADO; }

    /** Each listing: {id, seller, mine, price, thing, seller's uuid}. */
    static List<Object[]> listings() {
        List<Object[]> out = new ArrayList<>();
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (state == null || mc.level == null) return out;
        for (var e : NetClient.arr(state, "l")) {
            JsonObject c = e.getAsJsonObject();
            if (mine && !NetClient.b(c, "mine")) continue;
            try {
                ItemStack st = ItemStack.parseOptional(mc.level.registryAccess(), net.minecraft.nbt.TagParser.parseTag(NetClient.s(c, "item", "{}")));
                if (!st.isEmpty()) out.add(new Object[]{NetClient.i(c, "id", 0), NetClient.s(c, "who", ""), NetClient.b(c, "mine"), NetClient.i(c, "p", 0), st, NetClient.s(c, "u", "")});
            } catch (Exception ignored) { }
        }
        return out;
    }
    static int[] cell(int k) { return new int[]{16 + k % 4 * 92, 82 + k / 4 * 72, 88, 68}; }
    static int[] sRect(int k) { return new int[]{396 + k % 8 * 23, 82 + k / 8 * 23, 21, 21}; }
    /** Your sellable things: the inventory's slots with personalised things in them. */
    List<Integer> sellable() {
        List<Integer> out = new ArrayList<>();
        if (minecraft.player == null) return out;
        for (int i = 0; i < 36; i++) { ItemStack st = minecraft.player.getInventory().getItem(i); if (Market.sellable(st) && StickerScreen.mine(st) || StickerScreen.myCopy(st)) out.add(i); }
        return out;
    }

    @Override
    void build() {
        tabs(tabIndex());
        addRenderableWidget(new NButton(16, 60, 70, 14, ClientEvents.vt("TODO"), b -> { mine = false; page = 0; rebuildWidgets(); }, !mine));
        addRenderableWidget(new NButton(90, 60, 70, 14, ClientEvents.vt("LO MÍO"), b -> { mine = true; page = 0; rebuildWidgets(); }, mine));
        List<Object[]> l = listings();
        for (int k = 0; k < 8 && page * 8 + k < l.size(); k++) {
            Object[] x = l.get(page * 8 + k);
            int[] r = cell(k);
            int id = (Integer) x[0];
            if ((Boolean) x[2]) addRenderableWidget(new NButton(r[0] + 4, r[1] + r[3] - 18, r[2] - 8, 14, ClientEvents.vt("RETIRAR"), b -> NetClient.send("mkTake", Map.of("id", id)), false));
            else addRenderableWidget(new NButton(r[0] + 4, r[1] + r[3] - 18, r[2] - 8, 14, ClientEvents.vt("COMPRAR"), b -> NetClient.send("mkBuy", Map.of("id", id)), false).primary(RED));
        }
        if (page > 0) addRenderableWidget(new NButton(16, 304, 30, 16, ClientEvents.vt("◀"), b -> { page--; rebuildWidgets(); }, false));
        if ((page + 1) * 8 < l.size()) addRenderableWidget(new NButton(350, 304, 30, 16, ClientEvents.vt("▶"), b -> { page++; rebuildWidgets(); }, false));
        priceBox = addRenderableWidget(new EditBox(font, 396, 246, 90, 16, Component.literal("precio")));
        priceBox.setMaxLength(4); priceBox.setValue(price); priceBox.setHint(Component.literal("precio ◆")); priceBox.setFilter(v -> v.matches("\\d*")); priceBox.setResponder(v -> price = v);
        addRenderableWidget(new NButton(490, 246, 94, 16, ClientEvents.vt("PONER EN VENTA"), b -> {
            int p = price.isEmpty() ? 0 : Integer.parseInt(price);
            if (pick >= 0 && p > 0) { NetClient.send("mkSell", Map.of("slot", pick, "p", p)); pick = -1; price = ""; rebuildWidgets(); }
        }, false).primary(RED));
    }

    /** The listing clicked: its thing keeps turning beside it (-1: none; the mouse over one shows it too). */
    static int open = -1;

    @Override
    boolean down(double mx, double my, int b) {
        List<Object[]> l = listings();
        for (int k = 0; k < 8 && page * 8 + k < l.size(); k++) { int[] r = cell(k); if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3] - 20) { int id = (Integer) l.get(page * 8 + k)[0]; open = open == id ? -1 : id; click(); return true; } }
        List<Integer> s = sellable();
        for (int k = 0; k < s.size() && k < 48; k++) { int[] r = sRect(k); if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) { pick = s.get(k); click(); return true; } }
        return super.down(mx, my, b);
    }

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float a = easeOut((now - openedAt) / 300f);
        g.fill(0, 0, VW, VH, 0xFF070707);
        header(g, 1);
        if (state == null) { body(g, "Cargando…", 16, 90, alpha(MUTED, a)); return; }
        List<Object[]> l = listings();
        ItemStack hover = ItemStack.EMPTY;
        if (l.isEmpty()) body(g, mine ? "No tenés nada en venta." : "Nadie vende nada todavía.", 16, 90, alpha(MUTED, a));
        int showK = -1;
        for (int k = 0; k < 8 && page * 8 + k < l.size(); k++) {
            Object[] x = l.get(page * 8 + k);
            int[] r = cell(k);
            ItemStack st = (ItemStack) x[4];
            boolean over = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3] - 20, on = (Integer) x[0] == open;
            int rar = RAR_OF(st);
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], alpha(over || on ? 0xFF181818 : 0xFF101010, a));
            g.renderOutline(r[0], r[1], r[2], r[3], alpha(on ? RED : (Boolean) x[2] ? YELLOW : over ? TEXT : LINE, a));
            g.fill(r[0], r[1], r[0] + r[2], r[1] + 2, alpha(rar, a));
            if (StickerScreen.data(st).getInt(Stickers.BAGSKIN) > 0) Geo.icon(g, st, r[0] + 16, r[1] + 19, 24); else { g.pose().pushPose(); g.pose().translate(r[0] + 5, r[1] + 7, 0); g.pose().scale(1.4f, 1.4f, 1); g.renderItem(st, 0, 0); g.renderItemDecorations(font, st, 0, 0); g.pose().popPose(); }   // (the bar shows how worn it is)
            String nm = st.getHoverName().getString().toUpperCase(java.util.Locale.ROOT);
            label(g, nm.length() > 12 ? nm.substring(0, 11) + "…" : nm, r[0] + 30, r[1] + 8, 0.7f, alpha(TEXT, a));
            ClientEvents.icon(g, net.minecraft.world.item.Items.DIAMOND, r[0] + 30, r[1] + 16, 0.6f);   // the price, with its diamond
            label(g, String.valueOf(x[3]), r[0] + 42, r[1] + 18, 1.1f, alpha(CYAN, a));
            face(g, (String) x[5], (String) x[1], r[0] + 5, r[1] + 33, 9);   // who sells it
            label(g, (Boolean) x[2] ? "TUYO" : (String) x[1], r[0] + 17, r[1] + 35, 0.65f, alpha((Boolean) x[2] ? YELLOW : SOFT, a));
            if (over || on && showK < 0) showK = k;
        }
        card(g, 388, 60, 196, 240, a);
        label(g, "VENDER", 396, 66, 1f, alpha(TEXT, a));
        List<Integer> s = sellable();
        if (s.isEmpty()) { body(g, "Solo se venden cosas", 396, 84, alpha(MUTED, a)); body(g, "personalizadas (con stickers).", 396, 96, alpha(MUTED, a)); }
        for (int k = 0; k < s.size() && k < 48; k++) {
            int[] r = sRect(k);
            ItemStack st = minecraft.player.getInventory().getItem(s.get(k));
            boolean sel = s.get(k) == pick, over = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], sel ? 0xFF2A1418 : 0xFF0C0C0C);
            g.renderOutline(r[0], r[1], r[2], r[3], alpha(sel ? RED : over ? TEXT : LINE, a));
            if (StickerScreen.data(st).getInt(Stickers.BAGSKIN) > 0) Geo.icon(g, st, r[0] + 10, r[1] + 10, 18); else { g.renderItem(st, r[0] + 2, r[1] + 2); g.renderItemDecorations(font, st, r[0] + 2, r[1] + 2); }
            if (over) hover = st;
        }
        if (pick >= 0 && minecraft.player != null) {
            ItemStack st = minecraft.player.getInventory().getItem(pick);
            label(g, "ELEGISTE: " + st.getHoverName().getString().toUpperCase(java.util.Locale.ROOT), 396, 226, 0.75f, alpha(SOFT, a));
        } else body(g, "Tocá una y poné el precio.", 396, 226, alpha(MUTED, a));
        body(g, "1 a 5000 ◆ · hasta 10 · sin comisión.", 396, 268, alpha(MUTED, a));
        body(g, "En venta, lo guarda el server.", 396, 280, alpha(MUTED, a));
        if (now - StickerScreen.saidAt < 6000 && !StickerScreen.said.isEmpty()) label(g, StickerScreen.said.toUpperCase(java.util.Locale.ROOT), 104, 308, 0.8f, alpha(StickerScreen.saidOk ? CYAN : RED, a));
        if (showK >= 0) show(g, l.get(page * 8 + showK), cell(showK), a, now);
        if (!hover.isEmpty() && showK < 0) { g.pose().pushPose(); g.pose().translate(0, 0, 400); label(g, hover.getHoverName().getString().toUpperCase(java.util.Locale.ROOT), Math.min(mx + 10, 470), my - 12, 0.9f, alpha(TEXT, a)); g.pose().popPose(); }
        if (state != null && tick != NetClient.arr(state, "l").size() + (mine ? 1000 : 0)) { tick = NetClient.arr(state, "l").size() + (mine ? 1000 : 0); rebuildWidgets(); }   // a new answer: the buttons follow
    }
    int tick = -1;

    /** A seller's face: their skin if they are around, the default one for their uuid if not. */
    void face(GuiGraphics g, String uuid, String name, int x, int y, int size) {
        try {
            java.util.UUID u = java.util.UUID.fromString(uuid);
            var info = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(u);
            var skin = info != null ? info.getSkin() : net.minecraft.client.resources.DefaultPlayerSkin.get(u);
            net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, skin, x, y, size);
        } catch (Exception e) { g.fill(x, y, x + size, y + size, 0xFF2A2A2A); }
    }

    /** The thing turning in 3D with what is stuck on it, its name, who sells it and for how much, beside its card. */
    void show(GuiGraphics g, Object[] x, int[] r, float a, long now) {
        ItemStack st = (ItemStack) x[4];
        int w = 150, h = 176, px = r[0] + r[2] + 6 + w > 384 ? r[0] - w - 6 : r[0] + r[2] + 6, py = Math.max(40, Math.min(VH - h - 8, r[1] - 30));
        g.pose().pushPose(); g.pose().translate(0, 0, 450);
        g.fill(px, py, px + w, py + h, 0xF5080808);
        g.renderOutline(px, py, w, h, alpha(RAR_OF(st), a));
        g.fill(px, py, px + w, py + 2, alpha(RAR_OF(st), a));
        g.pose().popPose();
        if (StickerScreen.data(st).getInt(Stickers.BAGSKIN) > 0) { g.pose().pushPose(); g.pose().translate(0, 0, 200); Geo.icon(g, st, px + w / 2f, py + 62, 96); g.pose().popPose(); }   // a backpack: itself, its setups one after another
        else if (StickerScreen.data(st).getCompound(Stickers.STICKER).getInt("t") == 3) Uniform.floating(g, StickerScreen.data(st).getCompound(Stickers.STICKER).getString("k"), px + w / 2f, py + 62, 110, now, Uniform.patches(st));   // a shirt: with its patches on
        else StickerScreen.turning(g, st, px + w / 2f, py + 64, 64, now);
        g.pose().pushPose(); g.pose().translate(0, 0, 700);
        String nm = st.getHoverName().getString().toUpperCase(java.util.Locale.ROOT);
        float ns = Math.min(1f, (w - 12f) / Math.max(1, width(nm, 1f)));
        label(g, nm, px + (w - Math.round(width(nm, ns))) / 2, py + 120, ns, alpha(TEXT, a));
        int n = StickerScreen.data(st).getList(Stickers.TAG, 10).size(), np = StickerScreen.data(st).getList(Stickers.TEEDATA, 10).size();
        boolean tee = StickerScreen.data(st).getCompound(Stickers.STICKER).getInt("t") == 3, bagT = StickerScreen.data(st).getInt(Stickers.BAGSKIN) > 0;
        String ps = tee ? (np == 0 ? "SIN PARCHES" : np == 1 ? "1 PARCHE" : np + " PARCHES") : bagT ? "MOCHILA" : n == 0 ? "SIN STICKERS" : n == 1 ? "1 STICKER" : n + " STICKERS";   // (a shirt only takes patches)
        label(g, ps, px + (w - width(ps, 0.7f)) / 2, py + 132, 0.7f, alpha(RAR_OF(st), a));
        face(g, (String) x[5], (String) x[1], px + 8, py + 146, 20);
        label(g, (Boolean) x[2] ? "VENDÉS VOS" : "VENDE", px + 34, py + 146, 0.65f, alpha(MUTED, a));
        label(g, (String) x[1], px + 34, py + 155, 0.9f, alpha(TEXT, a));
        ClientEvents.icon(g, net.minecraft.world.item.Items.DIAMOND, px + w - 44, py + 148, 0.8f);
        label(g, String.valueOf(x[3]), px + w - 30, py + 151, 1.2f, alpha(CYAN, a));
        g.pose().popPose();
    }

    static int RAR_OF(ItemStack st) { int b = StickerScreen.best(st); return StickerScreen.RAR[Math.max(0, Math.min(3, b))]; }
}
