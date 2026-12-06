package com.rodsquare.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static com.rodsquare.network.Ui.*;

/**
 * STICKERS: stick the ones you have on what you hold or on your notebook, open capsules, and (the admin) make them from
 * a picture, choose what the capsule costs and gives, and see and refund what people bought.
 */
public class StickerScreen extends DeckScreen {
    static final int PEGAR = 0, CAPSULA = 1, CREAR = 2, CATALOGO = 3, COMPRAS = 4;
    static final String[] TABS = {"PEGAR", "CÁPSULA", "CREAR", "CATÁLOGO", "COMPRAS"};
    static final int[] RAR = {0xFF9A9A96, 0xFF3B82F6, 0xFF9B4DFF, 0xFFFF8A1F};
    static final String[] RAR_NAME = {"COMÚN", "RARO", "ÉPICO", "LEGENDARIO"};

    static JsonObject state = new JsonObject();
    static int tab, stamp, page, pick = -1, wonId;
    static boolean onNotebook;
    static float rot, size = 0.3f;
    static long wonAt;
    int seen = stamp;
    final long openedAt = Util.getMillis();
    EditBox to, name;

    StickerScreen() { super(Component.literal("STICKERS")); NetClient.send("stGet", null); }

    static void onState(JsonObject o) {
        state = o; stamp++;
        StickerFx.REVOKED.clear();
        NetClient.arr(o, "revoked").forEach(e -> StickerFx.REVOKED.add(e.getAsInt()));
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.player != null) StickerFx.NOTEBOOKS.put(mc.player.getUUID(), placed(NetClient.arr(o, "nb")));
    }

    static Object[][] placed(JsonArray a) {
        Object[][] out = new Object[a.size()][];
        for (int i = 0; i < a.size(); i++) { JsonObject c = a.get(i).getAsJsonObject(); out[i] = new Object[]{NetClient.s(c, "k", ""), (float) NetClient.d(c, "x", 0.5), (float) NetClient.d(c, "y", 0.5), (float) NetClient.d(c, "r", 0), (float) NetClient.d(c, "s", 0.3), NetClient.i(c, "i", 0)}; }
        return out;
    }

    static JsonObject def(int id) {
        for (var e : NetClient.arr(state, "defs")) if (NetClient.i(e.getAsJsonObject(), "id", -1) == id) return e.getAsJsonObject();
        return null;
    }

    /** The loose stickers you have: kind -> how many. */
    static Map<Integer, Integer> mine() {
        Map<Integer, Integer> m = new LinkedHashMap<>();
        for (var e : NetClient.arr(state, "mine")) m.merge(e.getAsJsonArray().get(0).getAsInt(), 1, Integer::sum);
        return m;
    }

    boolean op() { return minecraft.player != null && minecraft.player.hasPermissions(2); }
    ItemStack held() { return minecraft.player == null ? ItemStack.EMPTY : minecraft.player.getMainHandItem(); }

    /** What is stuck on the thing you are looking at: {key, x, y, rot, size, id}. */
    Object[][] stuck() {
        if (onNotebook) return placed(NetClient.arr(state, "nb"));
        var cd = held().get(DataComponents.CUSTOM_DATA);
        if (cd == null || !cd.contains(Stickers.TAG)) return new Object[0][];
        ListTag l = cd.copyTag().getList(Stickers.TAG, 10);
        Object[][] out = new Object[l.size()][];
        for (int i = 0; i < l.size(); i++) { CompoundTag c = l.getCompound(i); out[i] = new Object[]{c.getString("k"), c.getFloat("x"), c.getFloat("y"), c.getFloat("r"), c.getFloat("s"), c.getInt("i")}; }
        return out;
    }

    NButton btn(String s, int x, int y, int w, Runnable r) { return addRenderableWidget(new NButton(x, y, w, 16, ClientEvents.vt(s), b -> r.run(), false)); }

    @Override
    void build() {
        tabs(RoomScreen.INVENTARIO);
        if (tab > CAPSULA && !op()) tab = PEGAR;
        int x = 16;
        for (int i = 0; i < (op() ? TABS.length : 2); i++) {
            int idx = i;
            Tab t = addRenderableWidget(new Tab(x, 41, TABS[i], 1.1f, i == tab, b -> { tab = idx; page = 0; rebuildWidgets(); }));
            x += t.getWidth() + 2;
        }
        switch (tab) {
            case PEGAR -> {
                addRenderableWidget(new NButton(16, 250, 88, 16, ClientEvents.vt("EN LA MANO"), b -> { onNotebook = false; rebuildWidgets(); }, !onNotebook));
                addRenderableWidget(new NButton(108, 250, 88, 16, ClientEvents.vt("NOTEBOOK"), b -> { onNotebook = true; rebuildWidgets(); }, onNotebook));
                Object[][] st = stuck();
                for (int i = 0; i < st.length; i++) { int idx = i; btn("DESPEGAR", 316, 82 + i * 30, 64, () -> NetClient.send("stPeel", Map.of("i", idx, "nb", onNotebook))); }
                btn("↺", 206, 250, 20, () -> rot += 15); btn("↻", 228, 250, 20, () -> rot -= 15);
                btn("−", 256, 250, 20, () -> size = Math.max(0.1f, size - 0.05f)); btn("+", 278, 250, 20, () -> size = Math.min(0.8f, size + 0.05f));
                to = addRenderableWidget(new EditBox(font, 396, 268, 120, 16, Component.literal("jugador")));
                to.setMaxLength(16); to.setHint(Component.literal("jugador"));
                btn("DAR", 520, 268, 60, () -> { if (pick >= 0 && !to.getValue().isBlank()) NetClient.send("stGive", Map.of("id", pick, "to", to.getValue().trim())); });
            }
            case CAPSULA -> addRenderableWidget(new NButton(36, 252, 180, 24, ClientEvents.vt("ABRIR  ·  " + NetClient.i(state, "price", 1)), b -> NetClient.send("stBuy", null), false).primary(RED).icon(Items.DIAMOND).big(1.3f));
            case CREAR -> {
                String[] shapes = {"CUADRADO", "REDONDO", "BORDES REDONDOS", "SILUETA"}, brushes = {"NINGUNO", "RELIEVE", "HOLO", "BRILLO", "BORRAR"};
                int y = 62, s = 19;
                btn("ELEGIR IMAGEN (O SOLTALA ACÁ)", 226, y, 160, () -> { java.nio.file.Path p = Pick.file(); if (p != null) Maker.open(p); });
                btn("FORMA: " + shapes[Maker.shape], 226, y + s, 160, () -> { Maker.shape = (Maker.shape + 1) % 4; Maker.dirtyBase = true; rebuildWidgets(); });
                btn("BORDE BLANCO: " + Maker.border, 226, y + s * 2, 160, () -> { Maker.border = (Maker.border + 4) % 20; Maker.dirtyBase = true; rebuildWidgets(); });
                btn("PIXELADO: " + (Maker.pixel == 0 ? "NO, HD" : Maker.pixel + " PX"), 226, y + s * 3, 160, () -> { Maker.pixel = Maker.pixel == 0 ? 64 : Maker.pixel == 64 ? 32 : Maker.pixel == 32 ? 16 : 0; Maker.dirtyBase = true; rebuildWidgets(); });
                btn("PINCEL: " + brushes[Maker.brush], 226, y + s * 4, 160, () -> { Maker.brush = (Maker.brush + 1) % 5; rebuildWidgets(); });
                btn("TAMAÑO DEL PINCEL: " + Maker.bsize, 226, y + s * 5, 160, () -> { Maker.bsize = Maker.bsize >= 48 ? 6 : Maker.bsize * 2; rebuildWidgets(); });
                btn("EFECTO EN TODO EL STICKER", 226, y + s * 6, 160, () -> { java.util.Arrays.fill(Maker.mask, (byte) (Maker.brush == 4 ? 0 : Maker.brush)); Maker.dirtyOut = true; });
                btn("RAREZA: " + RAR_NAME[Maker.rar], 226, y + s * 7, 160, () -> { Maker.rar = (Maker.rar + 1) % 4; rebuildWidgets(); }).accent(RAR[Maker.rar]);
                name = addRenderableWidget(new EditBox(font, 226, y + s * 8 + 2, 160, 16, Component.literal("nombre")));
                name.setMaxLength(24); name.setValue(Maker.name); name.setHint(Component.literal("nombre del sticker")); name.setResponder(v -> Maker.name = v);
                addRenderableWidget(new NButton(226, y + s * 9 + 6, 160, 22, ClientEvents.vt("APROBAR: A LA CÁPSULA"), b -> Maker.approve(), false).primary(RED)).active = Maker.src != null;
            }
            case CATALOGO -> {
                JsonArray defs = NetClient.arr(state, "defs");
                for (int i = page * 8; i < Math.min(defs.size(), page * 8 + 8); i++) {
                    JsonObject f = defs.get(i).getAsJsonObject();
                    int id = NetClient.i(f, "id", 0), rar = NetClient.i(f, "rar", 0), y = 66 + (i - page * 8) * 28;
                    boolean on = NetClient.b(f, "on");
                    btn(RAR_NAME[rar], 190, y + 4, 80, () -> NetClient.send("stDef", Map.of("id", id, "rar", (rar + 1) % 4))).accent(RAR[rar]);
                    addRenderableWidget(new NButton(274, y + 4, 86, 16, ClientEvents.vt(on ? "EN LA CÁPSULA" : "AFUERA"), b -> NetClient.send("stDef", Map.of("id", id, "on", !on)), on));
                }
                pager(defs.size(), 8, 16, 296);
                int price = NetClient.i(state, "price", 1);
                int[] steps = {-10, -1, 1, 10};
                for (int k = 0; k < 4; k++) { int d = steps[k]; btn((d > 0 ? "+" : "") + d, 468 + k * 29, 80, 27, () -> cfg("price", price + d)); }
                JsonArray odds = NetClient.arr(state, "odds");
                for (int r = 0; r < 4 && r < odds.size(); r++) for (int k = 0; k < 4; k++) { int d = steps[k], rr = r, v = odds.get(r).getAsInt(); btn((d > 0 ? "+" : "") + d, 468 + k * 29, 124 + r * 22, 27, () -> cfg("o" + rr, v + d)); }
            }
            case COMPRAS -> {
                JsonArray log = NetClient.arr(state, "log");
                for (int i = page * 10; i < Math.min(log.size(), page * 10 + 10); i++) {
                    JsonObject c = log.get(i).getAsJsonObject();
                    int n = NetClient.i(c, "n", 0);
                    boolean back = NetClient.b(c, "back");
                    btn(back ? "REEMBOLSADO" : "REEMBOLSAR", 490, 64 + (i - page * 10) * 22, 94, () -> NetClient.send("stRefund", Map.of("n", n))).active = !back;
                }
                pager(log.size(), 10, 16, 296);
            }
            default -> { }
        }
    }

    void cfg(String k, int v) { NetClient.send("stCfg", Map.of(k, Math.max(0, v))); }

    void pager(int n, int per, int x, int y) {
        if (n <= per) return;
        btn("◀", x, y, 20, () -> { page--; rebuildWidgets(); }).active = page > 0;
        btn("▶", x + 24, y, 20, () -> { page++; rebuildWidgets(); }).active = (page + 1) * per < n;
    }

    @Override public void tick() { super.tick(); if (seen != stamp) { seen = stamp; rebuildWidgets(); } }

    // where the thing you stick on is drawn: the item fills a square; the notebook's lid is wider than tall
    int bx() { return 16; }
    int by() { return onNotebook ? 89 : 62; }
    int bw() { return 180; }
    int bh() { return onNotebook ? 126 : 180; }

    @Override
    boolean down(double mx, double my, int b) {
        if (tab == PEGAR && b == 0) {
            int i = 0;
            for (var e : mine().entrySet()) {   // choose one of yours
                int x = 396 + (i % 5) * 37, y = 78 + (i / 5) * 37;
                if (mx >= x && mx < x + 34 && my >= y && my < y + 34) { pick = e.getKey(); click(); return true; }
                i++;
            }
            if (pick >= 0 && mx >= bx() && mx < bx() + bw() && my >= by() && my < by() + bh() && (onNotebook || !held().isEmpty())) {
                NetClient.send("stPut", Map.of("id", pick, "nb", onNotebook, "x", (mx - bx()) / bw(), "y", (my - by()) / bh(), "r", rot, "s", size));
                if (mine().getOrDefault(pick, 0) <= 1) pick = -1;
                return true;
            }
        }
        if (tab == CREAR && Maker.over(mx, my) && Maker.src != null) { Maker.touch(mx, my, b); return true; }
        return super.down(mx, my, b);
    }

    @Override
    boolean dragged(double mx, double my, int b, double dx, double dy) {
        if (tab == CREAR && Maker.over(mx, my) && Maker.src != null) {
            if (b == 1) { float k = Math.min(Maker.sw, Maker.sh) / Maker.zoom / 200f; Maker.ox -= (float) dx * k; Maker.oy -= (float) dy * k; Maker.dirtyBase = true; } else Maker.touch(mx, my, b);
            return true;
        }
        return super.dragged(mx, my, b, dx, dy);
    }

    @Override
    boolean wheeled(double mx, double my, double sx, double sy) {
        if (tab == CREAR && Maker.over(mx, my)) { Maker.zoom = Math.max(0.3f, Math.min(8, Maker.zoom * (sy > 0 ? 1.1f : 1 / 1.1f))); Maker.dirtyBase = true; return true; }
        if (tab == PEGAR) { size = Math.max(0.1f, Math.min(0.8f, size + (sy > 0 ? 0.02f : -0.02f))); return true; }
        return super.wheeled(mx, my, sx, sy);
    }

    @Override public void onFilesDrop(List<java.nio.file.Path> files) { if (op() && !files.isEmpty()) { tab = CREAR; Maker.open(files.get(0)); rebuildWidgets(); } }

    static void thumb(GuiGraphics g, String key, int x, int y, int s) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        Images.draw(g, key, s, s, 0, 1, 1, 1);
        g.pose().popPose();
    }

    /** A sticker on the flat picture: its middle at cx, cy, turned as it will be on the thing. */
    static void turned(GuiGraphics g, String key, float cx, float cy, float s, float deg, float a) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 300);
        g.pose().mulPose(Axis.ZP.rotationDegrees(-deg));
        g.pose().translate(-s / 2, -s / 2, 0);
        Images.draw(g, key, s, s, 0, 1, 1, a);
        g.pose().popPose();
    }

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float a = easeOut((now - openedAt) / 300f);
        g.fill(0, 0, VW, VH, 0xFF070707);
        header(g, 1);
        g.fill(16, 56, VW - 16, 57, alpha(LINE, a));
        switch (tab) {
            case PEGAR -> stick(g, mx, my, a);
            case CAPSULA -> capsule(g, a, now);
            case CREAR -> Maker.draw(g, this, a);
            case CATALOGO -> catalog(g, a);
            case COMPRAS -> purchases(g, a);
            default -> { }
        }
        if (now - wonAt < 6200) reveal(g, now);
    }

    void stick(GuiGraphics g, int mx, int my, float a) {
        ItemStack st = held();
        Object[][] on = stuck();
        if (onNotebook) {   // the lid from behind: what the others see
            g.fill(bx(), by(), bx() + bw(), by() + bh(), 0xFF1A1A1A);
            g.renderOutline(bx(), by(), bw(), bh(), alpha(TEXT, a));
            for (Object[] s : on) turned(g, (String) s[0], bx() + (Float) s[1] * bw(), by() + (Float) s[2] * bh(), (Float) s[4] * bh(), (Float) s[3], 1);
        } else {
            g.renderOutline(bx() - 1, by() - 1, bw() + 2, bh() + 2, alpha(LINE, a));
            if (st.isEmpty() || st.getMaxStackSize() != 1) body(g, "Tené en la mano una herramienta,", 24, 140, alpha(MUTED, a));
            if (st.isEmpty() || st.getMaxStackSize() != 1) body(g, "un arma o una armadura.", 24, 152, alpha(MUTED, a));
            else { g.pose().pushPose(); g.pose().translate(bx(), by(), 0); g.pose().scale(bw() / 16f, bh() / 16f, 1); g.renderItem(st, 0, 0); g.pose().popPose(); }
        }
        JsonObject pk = def(pick);
        if (pk != null && mx >= bx() && mx < bx() + bw() && my >= by() && my < by() + bh()) turned(g, NetClient.s(pk, "key", ""), mx, my, size * bh(), rot, 0.75f);   // where it will go
        label(g, "PEGADOS  " + on.length + "/" + Stickers.MAX, 206, 64, 1f, alpha(TEXT, a));
        for (int i = 0; i < on.length; i++) {
            int y = 78 + i * 30;
            thumb(g, (String) on[i][0], 206, y, 24);
            JsonObject f = def((Integer) on[i][5]);
            label(g, f == null ? "STICKER" : NetClient.s(f, "name", ""), 236, y + 3, 1f, alpha(TEXT, a));
            label(g, f == null ? "" : RAR_NAME[NetClient.i(f, "rar", 0)], 236, y + 13, 0.8f, alpha(f == null ? MUTED : RAR[NetClient.i(f, "rar", 0)], a));
        }
        if (on.length > 0) body(g, "Despegado, se pierde.", 206, 234, alpha(MUTED, a));
        label(g, "GIRO " + Math.round(rot) + "°   TAMAÑO " + Math.round(size * 100), 304, 254, 0.8f, alpha(MUTED, a));
        body(g, onNotebook ? "Elegí un sticker y tocá la tapa." : "Elegí un sticker y tocá el ítem. Todos los que", 16, 276, alpha(SOFT, a));
        if (!onNotebook) body(g, "fabriques de ese tipo salen con los mismos.", 16, 288, alpha(SOFT, a));
        card(g, 388, 60, 196, 232, a);
        label(g, "TUS STICKERS", 396, 66, 1f, alpha(TEXT, a));
        int i = 0;
        for (var e : mine().entrySet()) {
            JsonObject f = def(e.getKey());
            int x = 396 + (i % 5) * 37, y = 78 + (i / 5) * 37, rar = f == null ? 0 : NetClient.i(f, "rar", 0);
            g.fill(x, y, x + 34, y + 34, 0xFF0C0C0C);
            if (f != null) thumb(g, NetClient.s(f, "key", ""), x + 3, y + 2, 28);
            g.fill(x, y + 32, x + 34, y + 34, alpha(RAR[rar], a));
            g.renderOutline(x, y, 34, 34, alpha(e.getKey() == pick ? TEXT : LINE, a));
            if (e.getValue() > 1) label(g, "×" + e.getValue(), x + 2, y + 2, 0.8f, TEXT);
            if (++i >= 25) break;
        }
        if (i == 0) body(g, "No tenés. Salen de la cápsula.", 396, 84, alpha(MUTED, a));
        label(g, "DARLE EL ELEGIDO A", 396, 257, 0.8f, alpha(MUTED, a));
    }

    void capsule(GuiGraphics g, float a, long now) {
        card(g, 16, 62, 220, 222, a);
        float bob = (float) Math.sin(now / 600.0) * 2;
        int cx = 126, cy = Math.round(112 + bob);
        g.fill(cx - 46, cy - 30, cx + 46, cy + 30, alpha(0xFF1C1C1C, a)); g.renderOutline(cx - 46, cy - 30, 92, 60, alpha(TEXT, a));
        for (int r = 0; r < 4; r++) g.fill(cx - 46 + r * 23, cy + 24, cx - 23 + r * 23, cy + 30, alpha(RAR[r], a));
        g.fill(cx - 7, cy - 9, cx + 7, cy + 5, alpha(TEXT, a)); g.fill(cx - 2, cy - 4, cx + 2, cy, alpha(RED, a));
        label(g, "CÁPSULA RODSQUARE", 126 - width("CÁPSULA RODSQUARE", 1.2f) / 2, 152, 1.2f, alpha(TEXT, a));
        JsonArray odds = NetClient.arr(state, "odds");
        int total = 0;
        for (var e : odds) total += e.getAsInt();
        for (int r = 0; r < 4 && r < odds.size(); r++) {
            int y = 174 + r * 16;
            g.fill(36, y + 2, 44, y + 10, alpha(RAR[r], a));
            label(g, RAR_NAME[r], 50, y, 1f, alpha(RAR[r], a));
            String pc = total == 0 ? "—" : String.format("%.1f%%", odds.get(r).getAsInt() * 100f / total);
            label(g, pc, 216 - width(pc, 1f), y, 1f, alpha(SOFT, a));
        }
        label(g, "ADENTRO", 248, 64, 1f, alpha(TEXT, a));
        int i = 0;
        for (var e : NetClient.arr(state, "defs")) {
            JsonObject f = e.getAsJsonObject();
            if (!NetClient.b(f, "on")) continue;
            int x = 248 + (i % 7) * 48, y = 78 + (i / 7) * 48;
            g.fill(x, y, x + 44, y + 44, 0xFF0C0C0C);
            thumb(g, NetClient.s(f, "key", ""), x + 4, y + 2, 36);
            g.fill(x, y + 41, x + 44, y + 44, alpha(RAR[NetClient.i(f, "rar", 0)], a));
            if (++i >= 28) break;
        }
        if (i == 0) body(g, "Todavía no hay stickers.", 248, 84, alpha(MUTED, a));
        body(g, "Cada cápsula da un sticker al azar. Se paga con los diamantes que llevás.", 16, 296, alpha(MUTED, a));
    }

    /** The capsule opening: the stickers run past and slow down on yours. */
    void reveal(GuiGraphics g, long now) {
        List<JsonObject> pool = new ArrayList<>();
        for (var e : NetClient.arr(state, "defs")) if (NetClient.b(e.getAsJsonObject(), "on")) pool.add(e.getAsJsonObject());
        JsonObject won = def(wonId);
        if (won == null || pool.isEmpty()) return;
        long t = now - wonAt;
        g.pose().pushPose();
        g.pose().translate(0, 0, 500);
        g.fill(0, 36, VW, VH, 0xF0070707);
        java.util.Random rnd = new java.util.Random(wonAt);
        float off = easeOut(t / 4200f) * 40 * 72;
        for (int i = 0; i < 46; i++) {
            JsonObject f = i == 40 ? won : pool.get(rnd.nextInt(pool.size()));
            float x = 300 - 32 + i * 72 - off;
            if (x < -70 || x > VW) continue;
            int xi = Math.round(x);
            g.fill(xi, 130, xi + 64, 198, 0xFF141414);
            thumb(g, NetClient.s(f, "key", ""), xi + 4, 132, 56);
            g.fill(xi, 194, xi + 64, 198, RAR[NetClient.i(f, "rar", 0)]);
        }
        g.fill(299, 120, 301, 208, TEXT);
        if (t > 4300) {
            int rar = NetClient.i(won, "rar", 0);
            String n = NetClient.s(won, "name", "");
            label(g, n, 300 - width(n, 2f) / 2, 222, 2f, TEXT);
            label(g, RAR_NAME[rar], 300 - width(RAR_NAME[rar], 1.3f) / 2, 246, 1.3f, RAR[rar]);
        }
        g.pose().popPose();
    }

    void catalog(GuiGraphics g, float a) {
        JsonArray defs = NetClient.arr(state, "defs");
        for (int i = page * 8; i < Math.min(defs.size(), page * 8 + 8); i++) {
            JsonObject f = defs.get(i).getAsJsonObject();
            int y = 66 + (i - page * 8) * 28;
            thumb(g, NetClient.s(f, "key", ""), 16, y, 24);
            label(g, NetClient.s(f, "name", ""), 46, y + 7, 1f, alpha(TEXT, a));
        }
        if (defs.isEmpty()) body(g, "Todavía no aprobaste ninguno: hacelos en CREAR.", 16, 70, alpha(MUTED, a));
        card(g, 388, 60, 196, 160, a);
        label(g, "PRECIO DE LA CÁPSULA", 396, 66, 1f, alpha(TEXT, a));
        label(g, String.valueOf(NetClient.i(state, "price", 1)), 414, 82, 1.3f, alpha(CYAN, a));
        if (a > 0.5f) ClientEvents.icon(g, Items.DIAMOND, 396, 80, 0.9f);
        label(g, "PROBABILIDAD (PESO DE CADA RAREZA)", 396, 108, 0.8f, alpha(MUTED, a));
        JsonArray odds = NetClient.arr(state, "odds");
        for (int r = 0; r < 4 && r < odds.size(); r++) { label(g, RAR_NAME[r], 396, 128 + r * 22, 0.8f, alpha(RAR[r], a)); label(g, odds.get(r).getAsString(), 444, 127 + r * 22, 1f, alpha(TEXT, a)); }
    }

    void purchases(GuiGraphics g, float a) {
        JsonArray log = NetClient.arr(state, "log");
        var fmt = java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(java.time.ZoneId.systemDefault());
        for (int i = page * 10; i < Math.min(log.size(), page * 10 + 10); i++) {
            JsonObject c = log.get(i).getAsJsonObject(), f = def(NetClient.i(c, "id", 0));
            int y = 64 + (i - page * 10) * 22;
            boolean back = NetClient.b(c, "back");
            if (f != null) thumb(g, NetClient.s(f, "key", ""), 16, y - 1, 18);
            label(g, "#" + NetClient.i(c, "n", 0) + "  " + NetClient.s(c, "who", ""), 40, y + 4, 1f, alpha(back ? MUTED : TEXT, a));
            label(g, f == null ? "?" : NetClient.s(f, "name", ""), 180, y + 4, 1f, alpha(f == null ? MUTED : RAR[NetClient.i(f, "rar", 0)], a));
            label(g, NetClient.i(c, "price", 0) + " ◆", 350, y + 4, 1f, alpha(CYAN, a));
            label(g, fmt.format(java.time.Instant.ofEpochMilli(NetClient.l(c, "at", 0))), 400, y + 4, 1f, alpha(MUTED, a));
        }
        if (log.isEmpty()) body(g, "Nadie abrió una cápsula todavía.", 16, 70, alpha(MUTED, a));
    }

    /** The admin's sticker maker: a picture cut to a shape, a white edge, blocky or sharp, and effects painted by hand. */
    static final class Maker {
        static final int N = 256, CX = 16, CY = 62, CS = 200;
        static final ResourceLocation PREVIEW = ResourceLocation.fromNamespaceAndPath("network", "sticker_preview");
        static int[] src, base = new int[N * N], out = new int[N * N];
        static final byte[] mask = new byte[N * N];
        static int sw, sh, shape, border = 8, pixel, brush, bsize = 12, rar;
        static float zoom = 1, ox, oy;
        static boolean dirtyBase, dirtyOut;
        static String name = "", pendingKey = "";
        static DynamicTexture tex;

        static boolean over(double mx, double my) { return mx >= CX && mx < CX + CS && my >= CY && my < CY + CS; }

        static void open(java.nio.file.Path p) {
            try {
                Images.Decoded d = Images.decodeRaw(java.nio.file.Files.readAllBytes(p));
                src = d.frames()[0]; sw = d.w(); sh = d.h(); zoom = 1; ox = oy = 0;
                java.util.Arrays.fill(mask, (byte) 0);
                dirtyBase = true;
            } catch (Exception e) {
                NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "STICKERS", e.getMessage() == null ? "No se pudo abrir la imagen." : e.getMessage()));
            }
        }

        /** Left button: paint (or rub out) the effect under the brush. */
        static void touch(double mx, double my, int b) {
            if (b != 0 || brush == 0) return;
            int px = (int) ((mx - CX) / CS * N), py = (int) ((my - CY) / CS * N);
            for (int y = Math.max(0, py - bsize); y <= Math.min(N - 1, py + bsize); y++) for (int x = Math.max(0, px - bsize); x <= Math.min(N - 1, px + bsize); x++)
                if ((x - px) * (x - px) + (y - py) * (y - py) <= bsize * bsize) mask[y * N + x] = (byte) (brush == 4 ? 0 : brush);
            dirtyOut = true;
        }

        static int sample(float x, float y) {
            if (x < 0 || y < 0 || x >= sw || y >= sh) return 0;
            return src[(int) y * sw + (int) x];
        }

        /** The picture in its shape, blocky if asked, with its white edge. */
        static void bakeBase() {
            int m = border + 2;
            float inner = N - 2 * m, side = Math.min(sw, sh) / zoom;
            int[] cut = new int[N * N];
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                float u = (x - m + 0.5f) / inner, v = (y - m + 0.5f) / inner;
                if (u < 0 || u >= 1 || v < 0 || v >= 1) continue;
                float su = u, sv = v;
                if (pixel > 0) { su = ((int) (u * pixel) + 0.5f) / pixel; sv = ((int) (v * pixel) + 0.5f) / pixel; }
                int s = sample(sw / 2f + ox + (su - 0.5f) * side, sh / 2f + oy + (sv - 0.5f) * side);
                float du = Math.abs(su - 0.5f), dv = Math.abs(sv - 0.5f), rr = 0.18f;
                boolean in = switch (shape) {
                    case 1 -> du * du + dv * dv <= 0.25f;
                    case 2 -> du <= 0.5f - rr || dv <= 0.5f - rr || (du - 0.5f + rr) * (du - 0.5f + rr) + (dv - 0.5f + rr) * (dv - 0.5f + rr) <= rr * rr;
                    case 3 -> (s >>> 24) > 127;
                    default -> true;
                };
                if (!in) continue;
                int al = s >>> 24;   // over white paper, so a cut-out picture still makes a whole sticker
                int r = ((s >> 16 & 255) * al + 255 * (255 - al)) / 255, gr = ((s >> 8 & 255) * al + 255 * (255 - al)) / 255, bl = ((s & 255) * al + 255 * (255 - al)) / 255;
                cut[y * N + x] = shape == 3 ? s | 0xFF000000 : 0xFF000000 | r << 16 | gr << 8 | bl;
            }
            System.arraycopy(cut, 0, base, 0, N * N);
            for (int y = 0; border > 0 && y < N; y++) for (int x = 0; x < N; x++) {
                if (cut[y * N + x] != 0) continue;
                edge:
                for (int dy = -border; dy <= border; dy++) for (int dx = -border; dx <= border; dx++) {
                    int xx = x + dx, yy = y + dy;
                    if (dx * dx + dy * dy <= border * border && xx >= 0 && yy >= 0 && xx < N && yy < N && cut[yy * N + xx] != 0) { base[y * N + x] = 0xFFFFFFFF; break edge; }
                }
            }
        }

        static int mix(int c, int to, float t) {
            int r = (int) ((c >> 16 & 255) + ((to >> 16 & 255) - (c >> 16 & 255)) * t), g = (int) ((c >> 8 & 255) + ((to >> 8 & 255) - (c >> 8 & 255)) * t), b = (int) ((c & 255) + ((to & 255) - (c & 255)) * t);
            return 0xFF000000 | r << 16 | g << 8 | b;
        }

        static int lum(int c) { return ((c >> 16 & 255) * 3 + (c >> 8 & 255) * 6 + (c & 255)) / 10; }

        /** The printing effects, where they were painted: relief, holographic, gloss. */
        static void bakeOut() {
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                int i = y * N + x, c = base[i];
                if ((c >>> 24) != 0) switch (mask[i]) {
                    case 1 -> { int d = (int) ((lum(base[Math.max(0, y - 1) * N + Math.max(0, x - 1)]) - lum(base[Math.min(N - 1, y + 1) * N + Math.min(N - 1, x + 1)])) * 1.4f); c = d > 0 ? mix(c, 0xFFFFFFFF, Math.min(1, d / 255f)) : mix(c, 0xFF000000, Math.min(1, -d / 255f)); }
                    case 2 -> c = mix(c, java.awt.Color.HSBtoRGB(((x + y) * 1.6f % 360) / 360f, 0.75f, 1f), 0.38f);
                    case 3 -> c = mix(c, 0xFFFFFFFF, (x - y + 512) % 64 < 14 ? 0.55f : 0.08f);
                    default -> { }
                }
                out[i] = c;
            }
            if (tex == null) { tex = new DynamicTexture(N, N, true); net.minecraft.client.Minecraft.getInstance().getTextureManager().register(PREVIEW, tex); }
            NativeImage img = tex.getPixels();
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) { int c = out[y * N + x]; img.setPixelRGBA(x, y, (c & 0xFF00FF00) | (c >> 16 & 0xFF) | (c & 0xFF) << 16); }
            tex.upload();
        }

        static void draw(GuiGraphics g, StickerScreen sc, float a) {
            for (int y = 0; y < 10; y++) for (int x = 0; x < 10; x++) g.fill(CX + x * 20, CY + y * 20, CX + x * 20 + 20, CY + y * 20 + 20, (x + y) % 2 == 0 ? 0xFF1C1C1C : 0xFF121212);
            g.renderOutline(CX - 1, CY - 1, CS + 2, CS + 2, alpha(LINE, a));
            if (src == null) { body(g, "Soltá un PNG o una imagen acá.", CX + 20, CY + 94, alpha(MUTED, a)); return; }
            if (dirtyBase) { bakeBase(); dirtyBase = false; dirtyOut = true; }
            if (dirtyOut) { bakeOut(); dirtyOut = false; }
            RenderSystem.enableBlend();
            g.blit(PREVIEW, CX, CY, CS, CS, 0, 0, N, N, N, N);
            body(g, "rueda: zoom · botón derecho: mover", CX, CY + CS + 6, alpha(MUTED, a));
            body(g, "botón izquierdo: pintar el efecto", CX, CY + CS + 18, alpha(MUTED, a));
            // on a thing: the one in your hand (or an axe), big and at the size of a slot
            ItemStack st = sc.held().isEmpty() || sc.held().getMaxStackSize() != 1 ? new ItemStack(Items.WOODEN_AXE) : sc.held();
            label(g, "PRUEBA EN EL ÍTEM", 396, 64, 1f, alpha(TEXT, a));
            int[][] at = {{412, 80, 144}, {412, 236, 32}, {456, 244, 16}};
            for (int[] p : at) {
                g.pose().pushPose(); g.pose().translate(p[0], p[1], 0); g.pose().scale(p[2] / 16f, p[2] / 16f, 1); g.renderItem(st, 0, 0); g.pose().popPose();
                g.flush();
                g.pose().pushPose(); g.pose().translate(0, 0, 300);
                RenderSystem.enableBlend();
                int s = Math.round(p[2] * 0.34f);
                g.blit(PREVIEW, p[0] + p[2] / 2 - s / 2, p[1] + p[2] / 2 - s / 2, s, s, 0, 0, N, N, N, N);
                g.pose().popPose();
            }
        }

        /** Approved: the picture goes to the server, and when it has it, into the capsule. */
        static void approve() {
            try {
                java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(N, N, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                bi.setRGB(0, 0, N, N, out, 0, N);
                java.nio.file.Path tmp = java.nio.file.Files.createTempFile("network-sticker", ".png");
                javax.imageio.ImageIO.write(bi, "png", tmp.toFile());
                pendingKey = Images.importFile(tmp);
                java.nio.file.Files.deleteIfExists(tmp);
                Images.upload(pendingKey);
            } catch (Exception e) {
                NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "STICKERS", e.getMessage() == null ? "No se pudo guardar el sticker." : e.getMessage()));
            }
        }

        static void uploaded(String key) {
            if (!key.equals(pendingKey)) return;
            pendingKey = "";
            NetClient.send("stAdd", Map.of("key", key, "name", name, "rar", rar));
        }
    }
}
