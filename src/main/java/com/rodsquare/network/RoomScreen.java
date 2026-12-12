package com.rodsquare.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import static com.rodsquare.network.Ui.*;

/**
 * TU PC: the notebook's screen. A header (NETWORK, the tabs, your diamonds, who is online, the clock) and one tab at a
 * time: INICIO (you turning, your numbers, the way in), INVENTARIO (what you wear, pointed at with lines; what you
 * carry; your chests), TIENDA, MAPA. AMIGOS is its own screen. When you have just entered the server the same
 * screen is shown flat over the city seen from the air, and its big button takes you in.
 */
public class RoomScreen extends DeckScreen {
    /** Images being uploaded for a picture: media key -> picture index. */
    static final Map<String, Integer> PENDING = new HashMap<>();
    static int target = -1;   // the picture a dropped file goes to
    static boolean viaNotebook;   // (older callers set it; the notebook is always what you see now)

    /** Coming from another page of the notebook (AMIGOS): it is already on, so no start-up line and no hum again. */
    static boolean warm;
    static long entryLeftAt;
    final boolean wasWarm = warm || NetClient.entryOn && Util.getMillis() - entryLeftAt < 120_000 || Util.getMillis() - DeckScreen.closedAt < 1500;   // (or just another page of the notebook: a tab, not opening it)   // (back from the ESC options at the entry menu: no start-up again)
    final long openedAt = Util.getMillis() - (wasWarm ? 3000 : 0);
    final List<AbstractWidget> anim = new ArrayList<>();
    final List<Long> animAt = new ArrayList<>();
    final boolean entry = NetClient.entryOn;
    final int boot = entry ? 1500 : 320;
    int hum, mouseX, mouseY;

    static int tab;
    /** The slot of INVENTARIO you touched (its little menu is up); NB: the notebook; -1: none. */
    static int menuSlot = -1;
    static final int NB = StickerScreen.NB, BAG = StickerScreen.BAG, FX = 300, FY = 56, FS = 36;   // your backpack and notebook: drawn as two more things, at FX.., FY
    @Override int tabIndex() { return tab; }
    @Override void goTab(int idx) { go(idx); }
    void look(int target) { open(-1, target, true); }
    void stickers(int from, int target) { open(from, target, false); }
    void open(int from, int target, boolean look) { menuSlot = -1; StickerScreen.teeItem = null; StickerScreen.inspect = look; StickerScreen.from = from; StickerScreen.target = target; StickerScreen.yaw = 0.5f; StickerScreen.pitch = 0.35f; StickerScreen.tzoom = StickerScreen.izoom = 1; StickerScreen.tpanX = StickerScreen.tpanY = StickerScreen.panX = StickerScreen.panY = StickerScreen.vyaw = 0; StickerScreen.tab = StickerScreen.PEGAR; minecraft.setScreen(new StickerScreen()); }

    /** Where INICIO's bar is, and how big: its nine slots can be clicked to take that thing in hand. */
    float barX, barY, barS = 1;
    static final int MW = 150;
    int[] menuAt() {
        if (menuSlot == BAG || menuSlot == NB) return new int[]{menuSlot == BAG ? FX : FX + FS + 6, FY + FS + 2};
        if (menuSlot <= -100) { int[] r = bagRect(-100 - menuSlot); return new int[]{Math.min(r[0], 434), r[1] + r[3] + 2}; }
        int gi = menuSlot < 9 ? menuSlot + 27 : menuSlot - 9;
        return new int[]{Math.min(394 + (gi % 9) * 21, 434), 66 + (gi / 9) * 21 + (gi >= 27 ? 4 : 0) + 21};
    }

    /** Yours (0) and the shop's you own. */
    int[] bagRow() {
        int[] own = minecraft.player == null ? null : StickerFx.BAGS_OWNED.get(minecraft.player.getUUID());
        if (own == null || own.length == 0) return new int[]{0};
        int[] out = new int[own.length + 1];
        System.arraycopy(own, 0, out, 1, own.length);
        return out;
    }
    static int[] bagRect(int i) { return new int[]{394 + i * 31, 166, 29, 40}; }

    /** COLOR DE PIEL, small, over your figure: where it is, whether its own-colour bars are out, and where they are. */
    static final int SKX = 284, SKY = 198;   // between OTRA MANO and the clothes, a piece like the others
    static boolean skinOpen;
    static float skinHue = 0.07f, skinBri = 0.35f;
    /** Down the field: 0 white, 0.5 the full colour, 1 almost black. */
    static float skinSat(float t) { return Math.min(1, 2 * t); }
    static float skinLum(float t) { return Math.max(0.08f, Math.min(1, 2 - 2 * t)); }
    static int skinRgb() { return java.awt.Color.HSBtoRGB(skinHue, skinSat(skinBri), skinLum(skinBri)) & 0xFFFFFF; }

    /** What can be done with the thing you touched: {word, what it does}. */
    List<Object[]> menu() {
        List<Object[]> opts = new ArrayList<>();
        int slot = menuSlot;
        if (slot <= -100) {   // one of the backpacks in the row
            int[] bags = bagRow();
            int i = -100 - slot, m = i < bags.length ? bags[i] : 0;
            if (m != StickerFx.BAGM.getOrDefault(minecraft.player.getUUID(), 0)) opts.add(new Object[]{"PONÉRMELA", (Runnable) () -> NetClient.send(m == 0 ? "bagOff" : "bagWear", Map.of("m", m))});
            if (m == StickerFx.BAGM.getOrDefault(minecraft.player.getUUID(), 0)) opts.add(new Object[]{"INSPECCIONAR", (Runnable) () -> look(BAG)});
            else opts.add(new Object[]{"EQUIPAR", (Runnable) () -> { NetClient.send(m == 0 ? "bagOff" : "bagWear", Map.of("m", m)); look(BAG); }});
            if (m > 0) opts.add(new Object[]{"SACAR", (Runnable) () -> NetClient.send("bagPack", Map.of("m", m))});
            return opts;
        }
        if (slot == BAG) {
            opts.add(new Object[]{"INSPECCIONAR", (Runnable) () -> look(BAG)});
            if (StickerFx.BAGM.getOrDefault(minecraft.player.getUUID(), 0) > 0) opts.add(new Object[]{"SACARME LA COMPRADA", (Runnable) () -> NetClient.send("bagOff", null)});
            opts.add(new Object[]{"APLICAR PARCHES Y COLGANTES", (Runnable) () -> {
                int from = -1;
                for (int i = 0; i < 41 && from < 0; i++) { var c = StickerScreen.data(minecraft.player.getInventory().getItem(i)).getCompound(Stickers.STICKER); if (!c.isEmpty() && c.getInt("t") != 0) from = i; }
                stickers(from, BAG);
            }});
            return opts;
        }
        ItemStack st = slot == NB ? ItemStack.EMPTY : minecraft.player.getInventory().getItem(slot);
        var d = StickerScreen.data(st);
        if (d.getInt(Stickers.BAGSKIN) > 0) { opts.add(new Object[]{"PONÉRMELA", (Runnable) () -> NetClient.send("bagWear", Map.of("m", d.getInt(Stickers.BAGSKIN), "slot", slot))}); opts.add(new Object[]{"GUARDAR EN MOCHILAS", (Runnable) () -> NetClient.send("bagStore", Map.of("slot", slot))}); }
        else if (d.contains(Stickers.CAPSULE)) opts.add(new Object[]{"ABRIR", (Runnable) () -> NetClient.send("stOpenCap", Map.of("slot", slot))});
        else if (d.getCompound(Stickers.STICKER).getInt("t") == 3) { opts.add(new Object[]{"PONÉRMELA", (Runnable) () -> NetClient.send("stWear", Map.of("from", slot))}); opts.add(new Object[]{"INSPECCIONAR", (Runnable) () -> { look(StickerScreen.TEE); StickerScreen.teeItem = minecraft.player.getInventory().getItem(slot).copy(); }}); }   // the shirt on its own (and its zoom), not on your figure
        else if (d.contains(Stickers.STICKER)) opts.add(d.getCompound(Stickers.STICKER).getInt("t") == 0 ? new Object[]{"PEGAR ESTE STICKER", (Runnable) () -> stickers(slot, -1)} : new Object[]{"PONERLO EN LA MOCHILA", (Runnable) () -> stickers(slot, BAG)});
        else {
            if (slot >= 0 && slot < 36) opts.add(new Object[]{st.getItem() instanceof ArmorItem || st.getItem() instanceof net.minecraft.world.item.ElytraItem ? "EQUIPAR" : "LLEVAR EN LA MANO", (Runnable) () -> NetClient.send("stEquip", Map.of("slot", slot))});
            opts.add(new Object[]{"INSPECCIONAR", (Runnable) () -> look(slot)});
            if (slot == NB || Stickers.allowed(st) && StickerFx.surf(st, StickerFx.model(st)) != null) opts.add(new Object[]{"PERSONALIZAR", (Runnable) () -> {
                int from = -1;
                for (int i = 0; i < 41 && from < 0; i++) if (StickerScreen.data(minecraft.player.getInventory().getItem(i)).contains(Stickers.STICKER)) from = i;
                stickers(from, slot);
            }});
        }
        return opts;
    }

    @Override
    boolean down(double mx, double my, int b) {
        if (tab == RADIO && b == 0) for (int i = 0; i < Math.min(6, RadioClient.stations.size()); i++) {
            int[] r = radioCard(i);
            if (mx < r[0] || mx >= r[0] + r[2] || my < r[1] || my >= r[1] + r[3]) continue;
            var st = RadioClient.stations.get(i);
            click();
            boolean arm = st.id.equals(radioDel) && Util.getMillis() - radioDelAt < 4000;
            if (radioBoss() && my < r[1] + 16 && mx >= r[0] + r[2] - (arm ? 52 : 16)) {   // the X; a second touch, on ¿BORRAR?, does it
                if (arm) { NetClient.send("rmDel", Map.of("st", st.id)); radioDel = ""; } else { radioDel = st.id; radioDelAt = Util.getMillis(); }
            } else { RadioClient.select(st.id); rebuildWidgets(); }
            return true;
        }
        if (tab == TIENDA && b == 0 && capView == 0 && !shopEdit) {   // (0.73.3) a capsule's card, not its price: what it can give
            List<JsonObject> cs = capsOn() ? caps() : List.of();
            int n = Math.min(3, cs.size() - capPage * 3);
            float[][] cr = n > 0 ? capRects(n, shopShown().isEmpty()) : new float[0][];
            for (int i = 0; i < n; i++) {
                float k = cr[i][2];
                boolean in = mx >= cr[i][0] && mx < cr[i][0] + 132 * k && my >= cr[i][1] && my < cr[i][1] + 60 * k, price = mx >= cr[i][0] + 44 * k && mx < cr[i][0] + 126 * k && my >= cr[i][1] + 40 * k && my < cr[i][1] + 54 * k;
                if (in && !price) { click(); capView = NetClient.i(cs.get(capPage * 3 + i), "id", 0); viewPage = 0; rebuildWidgets(); return true; }
            }
        }
        if (tab == INICIO && b == 0 && mx >= 16 && mx < 186 && my >= 46 && my < 184) { click(); minecraft.setScreen(new SkinScreen()); return true; }   // your figure, up close
        if (tab == INICIO && b == 0 && my >= 98 && my < 98 + 76 && mx >= 204 + 129 && mx < 204 + 129 + 121) { click(); minecraft.setScreen(jump(CASA)); return true; }   // TU CASA: to CASA
        if (tab == INICIO && b == 0 && my >= 98 && my < 98 + 76 && mx >= 204 + 2 * 129 && mx < 204 + 2 * 129 + 121) { click(); minecraft.setScreen(jump(CIUDAD)); return true; }   // LA CIUDAD: to CIUDAD
        if (tab == INICIO && b == 0 && miniMap != null && mx >= miniMap[0] && mx < miniMap[0] + miniMap[2] && my >= miniMap[1] && my < miniMap[1] + miniMap[2]) { click(); minecraft.setScreen(new MapScreen()); return true; }   // the little map: the whole one
        if (tab == INVENTARIO && b == 0 && menuSlot != -1 && minecraft.player != null) {   // the little menu is on top of everything
            List<Object[]> o = menu();
            int[] at = menuAt();
            for (int i = 0; i < o.size(); i++) if (mx >= at[0] && mx < at[0] + MW && my >= at[1] + i * 17 && my < at[1] + i * 17 + 16) { click(); menuSlot = -1; ((Runnable) o.get(i)[1]).run(); return true; }
        }
        if (super.down(mx, my, b)) return true;
        if (tab == INICIO && b == 0 && minecraft.player != null) for (int i = 0; i < 9; i++) {
            float sx = barX + i * 20 * barS, sy = barY + 12 * barS;
            if (mx >= sx && mx < sx + 19 * barS && my >= sy && my < sy + 19 * barS) { minecraft.player.getInventory().selected = i; click(); return true; }
        }
        if (tab != INVENTARIO || b != 0 || minecraft.player == null) return false;
        if (zoomHide() < 0.5f) {   // PIEL: the square, the five tones, your own, freckles; with your own out, the field beside the square
            int[] cur = StickerFx.SKINS.getOrDefault(minecraft.player.getUUID(), new int[]{-1, 0});
            if (mx >= SKX && mx < SKX + 22 && my >= SKY && my < SKY + 22) { click(); skinOpen = !skinOpen; return true; }
            if (skinOpen && mx >= SKX + 27 && mx < SKX + 91 && my >= SKY && my < SKY + 22) {
                skinHue = (float) ((mx - SKX - 27) / 64); skinBri = (float) ((my - SKY) / 22);   // across: every hue; down: white, the colour, dark
                NetClient.send("stSkin", Map.of("rgb", skinRgb(), "tex", cur[1]));
                StickerFx.SKINS.put(minecraft.player.getUUID(), new int[]{skinRgb(), cur[1]});   // (seen at once; the server confirms)
                return true;
            }
            for (int k = 0; k < 6; k++) if (mx >= SKX + k * 11 && mx < SKX + k * 11 + 9 && my >= SKY + 26 && my < SKY + 35) {
                click();
                int look = StickerFx.LOOKS.getOrDefault(minecraft.player.getUUID(), 1);
                if (k < 5) { NetClient.send("stLook", Map.of("v", look & ~7 | k)); NetClient.send("stSkin", Map.of("rgb", -1, "tex", cur[1])); StickerFx.SKINS.put(minecraft.player.getUUID(), new int[]{-1, cur[1]}); skinOpen = false; }
                else if (k == 5) skinOpen = !skinOpen;
                else { NetClient.send("stSkin", Map.of("rgb", cur[0], "tex", 1 - cur[1])); StickerFx.SKINS.put(minecraft.player.getUUID(), new int[]{cur[0], 1 - cur[1]}); }
                return true;
            }
        }
        if (zoomHide() < 0.5f && mx >= 140 && mx < 162 && my >= 258 && my < 280) { Object[][] sh = StickerFx.SHIRTS.get(minecraft.player.getUUID()); if (sh != null && sh.length > 0) { click(); NetClient.send("stUnwear", null); return true; } }
        int[] bags = bagRow();
        for (int i = 0; bags.length > 1 && i < bags.length; i++) { int[] r = bagRect(i); if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) { click(); menuSlot = menuSlot == -100 - i ? -1 : -100 - i; return true; } }   // PONÉRMELA / SACAR
        int was = menuSlot;
        menuSlot = -1;
        for (int k = 0; k < 2 && zoomHide() < 0.5f; k++) if (mx >= FX + k * (FS + 6) && mx < FX + k * (FS + 6) + FS && my >= FY && my < FY + FS) menuSlot = k == 0 ? BAG : NB;
        for (int i = 0; i < 36; i++) {
            int x = 394 + (i % 9) * 21, y = 66 + (i / 9) * 21 + (i >= 27 ? 4 : 0), slot = i < 27 ? i + 9 : i - 27;
            if (mx >= x && mx < x + 20 && my >= y && my < y + 20 && !minecraft.player.getInventory().getItem(slot).isEmpty()) menuSlot = slot;
        }
        if (menuSlot != -1 && menuSlot != was) click();
        return menuSlot != -1;
    }

    /** The order the tabs stand in (CASA beside INVENTARIO). */
    static final int[] ORDER = {0, 1, 11, 9, 2, 12, 3, 4, 5, 13, 6, 7, 10, 8};   // (MERCADO beside TIENDA)
    static final String[] TABS = {"INICIO", "INVENTARIO", "TIENDA", "CIUDAD", "MAPA", "RADIO", "RANKING", "AMIGOS", "AJUSTES", "CASA", "CLAN", "PERSONALIZAR", "MERCADO", "TVS EN VIVO"};
    static final int INICIO = 0, INVENTARIO = 1, TIENDA = 2, CIUDAD = 3, MAPA = 4, RADIO = 5, RANKING = 6, AMIGOS = 7, PERSONALIZAR = 8, CASA = 9, CLAN = 10, DRESS = 11, TELE = 13, MERCADO = 12;   // (8 is the settings page of the ESC menu; 11 the stickers and the rest, next to INVENTARIO)
    /** Ten tabs fit at this size. CASA shows once you have a house; neither of the last two on the entry menu. */
    static final float TAB = 1f;
    static boolean shown(int t) { return t < PERSONALIZAR || t == CASA || t == CLAN || t == DRESS || t == MERCADO || t == TELE; }   // (PERSONALIZAR is in the ESC menu only; CASA has the pictures even before the house)

    /** The tabs that are screens of their own: CIUDAD (the lots: buy, grow), MAPA (the place you are in), RANKING, AMIGOS. */
    static final int[] PAGES = {INICIO, INVENTARIO, TIENDA, RADIO};   // the ones Q and E walk
    static net.minecraft.client.gui.screens.Screen jump(int t) {
        return t == TELE ? new TvLiveScreen() : t == MERCADO ? new MarketScreen() : t == CIUDAD ? new CityMapScreen() : t == MAPA ? new MapScreen() : t == RANKING ? MenuScreen.open(MenuScreen.RANKING) : t == AMIGOS ? MenuScreen.open(MenuScreen.AMIGOS) : t == CLAN ? new ClanScreen() : t == PERSONALIZAR ? MenuScreen.open(MenuScreen.AJUSTES) : t == CASA ? MenuScreen.open(MenuScreen.CASA) : t == DRESS ? dress() : null;
    }
    static net.minecraft.client.gui.screens.Screen dress() { StickerScreen.tab = StickerScreen.HUB; return new StickerScreen();
    }

    RoomScreen() { super(Component.literal("TU PC")); zoomTo = zoomNow = 1; NetClient.send("stGet", null); viaNotebook = false; warm = false; if (wasWarm) hum = 1; if (tab == MAPA || tab == CIUDAD) tab = INICIO; }   // (MAPA is the world map now: the PC never opens on the old page)

    @Override int mode() { return entry ? FLAT : SIDE; }
    @Override public void removed() { if (entry) entryLeftAt = Util.getMillis(); super.removed(); }
    @Override public boolean shouldCloseOnEsc() { return !entry; }

    JsonObject me() { return NetClient.me; }
    boolean owned() { return NetClient.i(me(), "house", -1) >= 0; }
    boolean paid() { return NetClient.b(NetClient.roomPc, "parcel"); }
    JsonArray frames() { return NetClient.arr(NetClient.roomState, "frames"); }
    int safe() { return NetClient.i(NetClient.roomPc, "safe", NetClient.i(me(), "safe", 0)); }

    <T extends AbstractWidget> T add(T w, int delay) { addRenderableWidget(w); anim.add(w); animAt.add((long) boot + delay); return w; }

    /** The server sent fresh numbers while the screen was open. */
    void refresh() { rebuildWidgets(); }

    /** When the tab last changed and which one it was: the page comes in again, and you walk from INICIO to your place on INVENTARIO. */
    static long tabAt;
    static int tabFrom;

    void go(int t) {
        var j = jump(t);
        if (j != null) { minecraft.setScreen(j); return; }
        if (t != tab) { tabFrom = tab; tabAt = Util.getMillis(); }
        if (t == RADIO) NetClient.send("radioGet", null);
        tab = t;
        rebuildWidgets();
    }

    /** Into the city (by the lift) or straight home, from the entry menu, from your room, or from anywhere in NETWORK. */
    void enter(String to) {
        if (entry) { NetClient.entryOn = false; NetClient.send("entryGo", Map.of("to", to)); }
        else if (to.equals("home")) PacketDistributor.sendToServer(new NetworkMod.Action(NetworkMod.GO_PLOT, ""));
        else NetClient.send("roomGo", null);
        minecraft.setScreen(null);
    }

    @Override
    void build() {
        anim.clear(); animAt.clear();
        if (tab > RADIO) tab = INICIO;
        int x = 112;
        float[] fit = tabFit();   // all of them fit, as on the other pages
        for (int i : ORDER) {
            int idx = i;
            if (!shown(i)) continue;
            Tab t = add(new Tab(x, 11, TABS[i], fit[0], i == tab, (int) fit[1], b -> go(idx)), 0);
            x += t.getWidth();
        }
        boolean inRoom = NetClient.b(NetClient.roomPc, "inRoom");
        int next = NetClient.i(me(), "next", 0);
        boolean network = minecraft.level != null && (minecraft.level.dimension() == Plots.WORLD || minecraft.level.dimension() == Lobby.WORLD);
        switch (tab) {
            case RADIO -> radioBuild();
            case INICIO -> {
                {   // (0.74) the looks of your name that you have: one back, one on
                    var own = NetClient.arr(StickerScreen.state, "names");
                    if (own.size() > 1) for (int dir = -1; dir <= 1; dir += 2) { int dd = dir; add(new NButton(dir < 0 ? 556 : 571, 44, 13, 13, ClientEvents.vt(dir < 0 ? "<" : ">"), b -> {
                        int cur = StickerFx.NAMESTYLE.getOrDefault(minecraft.player.getUUID(), 0), at = 0;
                        for (int k = 0; k < own.size(); k++) if (own.get(k).getAsInt() == cur) at = k;
                        int nx = own.get(Math.floorMod(at + dd, own.size())).getAsInt();
                        StickerFx.NAMESTYLE.put(minecraft.player.getUUID(), nx);
                        NetClient.send("stName", java.util.Map.of("n", nx));
                    }, false), 160); }
                }
                if (entry || inRoom) {
                    add(new NButton(204, 218, 380, 34, ClientEvents.vt("ENTRAR A LA CIUDAD"), b -> enter("city"), false).primary(RED).big(2f), 120);
                    if (owned()) add(new NButton(204, 256, 380, 22, ClientEvents.vt("IR A MI CASA"), b -> enter("home"), false).accent(BONE), 200);
                } else {
                    boolean city = minecraft.level != null && minecraft.level.dimension() == Plots.WORLD;
                    if (!network) add(new NButton(204, 218, 380, 30, ClientEvents.vt("BUSCAR UNA TERMINAL"), b -> minecraft.setScreen(new MapScreen()), false).primary(RED).big(1.5f), 120);
                    else if (city && owned()) { }   // (at home in the city: only the numbers and the bar)
                    else if (owned() && next > 0) add(new NButton(204, 218, 380, 30, ClientEvents.vt("AGRANDAR TU CASA · " + next), b -> NetClient.send("houseUp", null), false).primary(RED).icon(Items.DIAMOND).big(1.5f), 120);
                    else if (!owned() && paid()) add(new NButton(204, 218, 380, 30, ClientEvents.vt("ELEGIR EL LUGAR DE TU CASA"), b -> minecraft.setScreen(new CityMapScreen()), false).primary(RED).big(1.5f), 120);
                    else if (!owned()) add(new NButton(204, 218, 380, 30, ClientEvents.vt("COMPRAR TU PARCELA · " + Plots.HOME_PRICE), b -> NetClient.send("shopBuy", Map.of("item", "parcela")), false).primary(RED).icon(Items.DIAMOND).big(1.5f), 120);
                }
                if (entry) add(new Tab(16, VH - 20, "SALIR DEL SERVIDOR", 1f, false, b -> {
                    if (minecraft.level != null) minecraft.level.disconnect();
                    minecraft.disconnect();
                    minecraft.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
                }).hover(), 500);
            }
            case TIENDA -> shopBuild();
            case INVENTARIO -> {
                int look = StickerFx.LOOKS.getOrDefault(minecraft.player.getUUID(), 1);
                Object[][] sh = StickerFx.SHIRTS.get(minecraft.player.getUUID());
                Images.Img si = sh == null || sh.length == 0 ? null : Images.get((String) sh[0][0]);
                int[] gi = si == null ? null : Uniform.info(si);
                if (gi != null && gi[2] == 1) add(new NButton(116, 266, 110, 16, ClientEvents.vt((look & 8) != 0 ? "CAPUCHA: PUESTA" : "CAPUCHA: BAJA"), b -> NetClient.send("stLook", Map.of("v", look ^ 8)), (look & 8) != 0), 500);   // (COLOR DE PIEL is gone: the tone stays as it was)
                add(new Toggle(16, 286, 360, "OCULTAR MI ARMADURA EN LA CIUDAD", (look & 16) != 0, v -> NetClient.send("stLook", Map.of("v", v ? look | 16 : look & ~16))), 470);
                if (ClientEvents.fpCore() != null) add(new Toggle(16, 306, 360, "VER TUS PIES Y TU CUERPO EN PRIMERA PERSONA", Settings.body, v -> { Settings.body = v; Settings.save(); ClientEvents.fpSet(v); }), 520);
            }
            case MAPA -> {
                for (int i = 0; i < Math.min(8, NetClient.pcs.size()); i++) {
                    var pc = NetClient.pcs.get(i).getAsJsonObject();
                    long key = pc.get("key").getAsLong();
                    add(new NButton(146, 74 + i * 20, 46, 16, ClientEvents.vt(NetClient.b(pc, "fav") ? "FAVORITA" : "ELEGIR"), b -> NetClient.send("pcFav", Map.of("key", key)), NetClient.b(pc, "fav")).accent(RED), 160 + i * 40);
                }
                add(new NButton(16, 262, 176, 20, ClientEvents.vt("MAPA DE LA CIUDAD"), b -> minecraft.setScreen(new CityMapScreen()), false).primary(RED), 240);
                add(new NButton(16, 286, 176, 20, ClientEvents.vt("MAPA DEL MUNDO"), b -> minecraft.setScreen(new MapScreen()), false).accent(BONE), 300);
            }
            default -> { }
        }
        NHud.pcOpened = true;
    }

    /** Choose the image for picture i: from the system dialog, or drop a file on this screen. */
    static void pick(int i) {
        target = i;
        java.nio.file.Path p = Pick.file();
        if (p == null) { NetworkMod.toasts.add(new NetworkMod.Toast(0x00E5FF, "TU CUADRO", "ARRASTRÁ UNA IMAGEN|Soltá un PNG, JPG, WEBP o GIF sobre la pantalla de la PC.")); return; }
        use(p, i);
    }

    static void use(java.nio.file.Path p, int i) {
        try {
            String key = Images.importFile(p);
            PENDING.put(key, i);
            Images.upload(key);
        } catch (Exception e) {
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "TU CUADRO", e.getMessage() == null ? "No se pudo abrir la imagen." : e.getMessage()));
        }
    }

    /** The server has the image: hang it. */
    static void uploaded(String key) {
        Integer i = PENDING.remove(key);
        if (i != null) NetClient.send("frameSet", Map.of("i", i, "key", key));
    }

    @Override
    public void onFilesDrop(List<java.nio.file.Path> files) {
        if (files.isEmpty()) return;
        int i = target >= 0 ? target : frames().size() - 1;
        if (i < 0) { NetworkMod.toasts.add(new NetworkMod.Toast(0x00E5FF, "TIENDA", "PRIMERO UN CUADRO|Comprá un cuadro y después soltá la imagen.")); return; }
        use(files.get(0), i);
    }

    // ------------------------------------------------------------------ drawing

    /** Things come in one after another from when the screen came on, or from the last change of tab. */
    long base() { return Math.max(openedAt + boot, tabAt); }
    float t(long now, int delay, int dur) { return easeOut((now - base() - delay) / (float) dur); }

    int count(long now, int delay, int value) { return Math.round(value * easeOut((now - base() - delay) / 1100f)); }

    @Override
    void backdrop(GuiGraphics g, int W, int H) {   // the entry menu: the city from the air stays visible, darker towards the left where the words are
        float in = easeOut((Util.getMillis() - openedAt) / 900f);
        for (int i = 0; i < 32; i++) {   // dark where the words are, the city showing through the middle, a little darker again at the far edge
            float f = i / 31f, k = f < 0.6f ? 0.88f - 0.66f * f / 0.6f : 0.22f + 0.2f * (f - 0.6f) / 0.4f;
            g.fill(W * i / 32, 0, W * (i + 1) / 32, H, alpha(0xFF050505, in * k));
        }
        g.fillGradient(0, 0, W, H / 5, alpha(0xFF050505, 0.7f * in), 0);   // under the header, so it reads over anything
    }

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        mouseX = mx; mouseY = my;
        long now = Util.getMillis();
        for (int i = 0; i < anim.size(); i++) anim.get(i).setAlpha(easeOut((now - openedAt - animAt.get(i)) / 260f));
        if (!entry) {   // the notebook's own screen: black, a faint grid
            g.fill(0, 0, VW, VH, 0xFF070707);
            for (int x = 20; x < VW; x += 20) g.fill(x, 0, x + 1, VH, 0x08FFFFFF);
            for (int y = 18; y < VH; y += 20) g.fill(0, y, VW, y + 1, 0x08FFFFFF);
        }
        long since = now - openedAt;
        if (since < boot + 250) {   // it comes on: a line typed before anything else
            String line = "> hola, " + (minecraft.player == null ? "" : minecraft.player.getGameProfile().getName());
            int chars = (int) Math.max(0, Math.min(line.length(), since / 22));
            label(g, line.substring(0, chars) + (since / 250 % 2 == 0 ? "_" : ""), 16, 48, 1.4f, alpha(SOFT, 1 - Math.max(0, (since - boot) / 250f)));
            if (since < boot) return;
        }
        float a = t(now, 0, 300);
        header(g, a);
        switch (tab) {
            case INICIO -> home(g, now);
            case INVENTARIO -> inventory(g, now);
            case TIENDA -> shop(g, now);
            case RADIO -> radio(g, now);
            default -> maps(g, now);
        }
        if (!entry) for (int y = 0; y < VH; y += 3) g.fill(0, y, VW, y + 1, 0x24000000);   // the screen's lines
    }

    // ------------------------------------------------------------------ RADIO

    /** The same radio for everyone: the stations are folders of MP3s on the server; where it is in the song comes from the clock. */
    void radioBuild() {
        add(new NButton(232, 202, 40, 22, ClientEvents.vt("◀"), b -> { RadioClient.step(-1); rebuildWidgets(); }, false).accent(BONE), 200);
        add(new NButton(276, 202, 224, 22, ClientEvents.vt(RadioClient.on ? "PAUSA" : "ESCUCHAR"), b -> { RadioClient.toggle(); rebuildWidgets(); }, false).primary(RED), 220);
        add(new NButton(504, 202, 40, 22, ClientEvents.vt("▶"), b -> { RadioClient.step(1); rebuildWidgets(); }, false).accent(BONE), 240);
        add(new Slider(232, 234, 352, "VOLUMEN", 0, 100, RadioClient.vol, v -> Math.round(v) + "%", RadioClient::setVol).accent(RadioClient.vol > 80 ? RED : RadioClient.vol > 50 ? YELLOW : GREEN), 260);
        if (minecraft.player != null && minecraft.player.hasPermissions(2) && !NetClient.asUser) add(new NButton(16, 296, 200, 16, ClientEvents.vt("+ ARMAR Y EDITAR RADIOS"), b -> minecraft.setScreen(new RadioMaker()), false).accent(YELLOW), 300);   // (0.73) the owner's radio maker
    }

    void radio(GuiGraphics g, long now) {
        float a = t(now, 40, 300);
        header(g, a);
        int px = 16, py = 46, pw = 200, ph = 246;
        g.fill(px, py, px + pw, py + ph, alpha(0xD00C0C0C, a));
        g.renderOutline(px, py, pw, ph, alpha(LINE, a));
        corners(g, px, py, pw, ph, alpha(RED, a));
        var st = RadioClient.st();
        var lg = RadioClient.LOGOS.get(RadioClient.current);
        int ls = 130, lx = px + (pw - ls) / 2, ly = py + 12;
        g.fill(lx, ly, lx + ls, ly + ls, alpha(0xFF050505, a));
        if (lg != null) { g.setColor(1, 1, 1, a); g.blit(lg[0], lx, ly, 0, 0, ls, ls, ls, ls); g.setColor(1, 1, 1, 1); }
        else label(g, "RADIO", lx + 30, ly + 56, 1.6f, alpha(MUTED, a));
        g.renderOutline(lx, ly, ls, ls, alpha(LINE, a));
        if (st == null) {
            body(g, "No hay radios todavía.", px + 12, ly + ls + 14, alpha(SOFT, a));
            body(g, "El dueño las arma desde acá:", px + 12, ly + ls + 30, alpha(MUTED, a));
            body(g, "ARMAR Y EDITAR RADIOS.", px + 12, ly + ls + 42, alpha(MUTED, a));
            return;
        }
        label(g, st.name.toUpperCase(), px + 12, ly + ls + 10, 1.3f, alpha(TEXT, a));
        String title = RadioClient.on ? RadioClient.title : "";
        body(g, title.isEmpty() ? (RadioClient.on ? RadioClient.status : "apagada") : title.toUpperCase(), px + 12, ly + ls + 30, alpha(SOFT, a));
        body(g, RadioClient.on && !RadioClient.artist.isEmpty() ? RadioClient.artist.toUpperCase() : "", px + 12, ly + ls + 42, alpha(MUTED, a));
        if (RadioClient.on && RadioClient.trackIdx >= 0 && RadioClient.trackIdx < st.tr.size()) {   // how far into the song, by the shared clock
            long len = st.tr.get(RadioClient.trackIdx).ms, at = Math.max(0, Math.min(len, RadioClient.clock() - RadioClient.trackStart));
            g.fill(px + 12, ly + ls + 60, px + pw - 12, ly + ls + 61, alpha(LINE, a));
            g.fill(px + 12, ly + ls + 60, px + 12 + (int) ((pw - 24) * at / (double) Math.max(1, len)), ly + ls + 62, alpha(RED, a));
        }
        body(g, "EN VIVO · todos oyen lo mismo", px + 12, ly + ls + 72, alpha(MUTED, a));
        // the meter: green to 50, yellow to 80, red above; it lights as far as the music is playing right now
        radioCards(g, a);
        int segs = 40, mx = 232, my = 262, mw = 352;
        for (int i = 0; i < segs; i++) {
            float at = (i + 0.5f) / segs;
            int col = at > 0.8f ? RED : at > 0.5f ? YELLOW : GREEN;
            boolean lit = at <= RadioClient.level * (RadioClient.vol / 100f > 0 ? 1.4f : 0) && RadioClient.on;
            int x0 = mx + i * (mw / segs);
            g.fill(x0, my, x0 + mw / segs - 2, my + 8, alpha(col, (lit ? 0.95f : 0.18f) * a));
        }
    }

    /** (0.74.2) The stations as squares: its picture, its name, how many songs and what it weighs; the owner's X takes one off the server. */
    /** A chance as it reads: whole when it is 1 or more, one decimal under that (never "0" for something that can come out). */
    static String pct(float p) { return p <= 0 ? "0" : p >= 1 ? String.valueOf(Math.round(p)) : String.format("%.1f", Math.max(0.1f, p)); }
    static final Map<String, ItemStack> HOME_PARSED = new java.util.HashMap<>();
    static String radioDel = ""; static long radioDelAt;
    static int[] radioCard(int i) { return new int[]{232 + i % 3 * 119, 52 + i / 3 * 72, 114, 68}; }
    boolean radioBoss() { return minecraft.player != null && minecraft.player.hasPermissions(2) && !NetClient.asUser; }
    static String weight(long b) { return b >= 1 << 20 ? String.format("%.1f MB", b / 1048576f) : Math.max(1, b / 1024) + " KB"; }
    void radioCards(GuiGraphics g, float a) {
        var list = RadioClient.stations;
        long all = 0;
        for (var st : list) all += st.bytes;
        for (int i = 0; i < Math.min(6, list.size()); i++) {
            var st = list.get(i);
            int[] r = radioCard(i);
            boolean cur = st.id.equals(RadioClient.current);
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], alpha(cur ? 0xFF1C1C1C : 0xFF101010, a));
            g.renderOutline(r[0], r[1], r[2], r[3], alpha(cur ? RED : LINE, a));
            var lg = RadioClient.LOGOS.get(st.id);
            g.fill(r[0] + 6, r[1] + 6, r[0] + 46, r[1] + 46, alpha(0xFF050505, a));
            if (lg != null) { g.setColor(1, 1, 1, a); g.blit(lg[0], r[0] + 6, r[1] + 6, 0, 0, 40, 40, 40, 40); g.setColor(1, 1, 1, 1); }
            if (cur && RadioClient.on) label(g, "▶", r[0] + 52, r[1] + 8, 0.9f, alpha(RED, a));
            body(g, st.tr.size() + (st.tr.size() == 1 ? " tema" : " temas"), r[0] + 52, r[1] + 22, alpha(MUTED, a));
            body(g, weight(st.bytes), r[0] + 52, r[1] + 34, alpha(SOFT, a));
            String nm = st.name.toUpperCase();
            while (nm.length() > 3 && width(nm, 0.9f) > r[2] - 12) nm = nm.substring(0, nm.length() - 1);
            label(g, nm, r[0] + 6, r[1] + 54, 0.9f, alpha(TEXT, a));
            if (radioBoss()) {
                boolean arm = st.id.equals(radioDel) && Util.getMillis() - radioDelAt < 4000;
                if (arm) { g.fill(r[0] + r[2] - 52, r[1] + 3, r[0] + r[2] - 3, r[1] + 15, alpha(RED, a)); label(g, "¿BORRAR?", r[0] + r[2] - 49, r[1] + 6, 0.7f, alpha(INK, a)); }
                else label(g, "X", r[0] + r[2] - 11, r[1] + 5, 0.8f, alpha(MUTED, a));
            }
        }
        if (radioBoss() && !list.isEmpty()) body(g, "Todas las radios: " + weight(all) + " en el server. La X borra una y libera ese espacio.", 232, 280, alpha(MUTED, a));
    }

    static float spin, spinVel = 0.35f;
    static long spinAt;

    /** Drag over yourself (INICIO, INVENTARIO) to turn the figure by hand. */
    @Override
    boolean dragged(double mx, double my, int b, double dx, double dy) {
        boolean over = tab == INICIO ? mx >= 16 && mx < 186 && my >= 46 && my < 184 : tab == INVENTARIO && menuSlot == -1 && (zoomNow > 1.05f || b == 1 ? mx >= ZX0 && mx < ZX1 && my >= ZY0 && my < ZY1 : mx >= 130 && mx < 330 && my >= 46 && my < 250);
        if (over && tab == INVENTARIO && b == 1) {   // right button: moved by hand (up, down, aside), as when inspecting
            float lim = 92 * Math.max(0, zoomNow - 1);
            panX = Math.max(-lim, Math.min(lim, panX + (float) dx)); panY = Math.max(-lim * 1.4f, Math.min(lim * 1.4f, panY + (float) dy));
            return true;
        }
        if (over) { spin += (float) dx * 0.03f; spinVel = Math.max(-14, Math.min(14, (float) dx * 1.8f)); return true; }
        return super.dragged(mx, my, b, dx, dy);
    }

    void avatar(GuiGraphics g, int cx, int feet, float size, long now) { avatar(g, cx, feet, size, now, 0); }
    /** tilt: seen a little from above, and it lingers facing front and back (INVENTARIO: your backpack shows). */
    void avatar(GuiGraphics g, int cx, int feet, float size, long now, float tilt) {
        if (minecraft.player == null) return;
        float dt = spinAt == 0 ? 0 : Math.min(0.1f, (now - spinAt) / 1000f);
        spinAt = now;
        spinVel += (0.35f - spinVel) * (1 - (float) Math.exp(-1.6f * dt));   // after a push it eases back to its own pace
        spin += spinVel * dt;
        float ang = tilt == 0 ? spin : spin - 0.45f * (float) Math.sin(2 * spin);
        boolean dark = dark();
        halo(g, cx, feet - size, size * 0.55f, dark ? 0x40FFFFFF : 0x30FFFFFF, 1.8f);   // always (near a light it went away); a little softer where it is bright   // (narrow and tall, just you: wide, it went over the text beside)   // at night or in a cave: a soft light behind you, so you are not lost in black
        Laptop.gui = true;   // here your figure holds the notebook too
        try {   // as the game draws a figure in a screen, but lit our way: one light in front, one from behind that draws the outline. Only this drawing: nobody else sees it
            g.pose().pushPose();
            g.pose().translate(cx, feet, 50);
            g.pose().scale(size, size, -size);
            g.pose().mulPose(new org.joml.Quaternionf().rotateZ(3.14159f).rotateX(-tilt).rotateY(ang));
            g.flush();
            if (dark) com.mojang.blaze3d.systems.RenderSystem.setShaderLights(new org.joml.Vector3f(0.45f, -0.5f, 0.75f).normalize(), new org.joml.Vector3f(-0.45f, -0.4f, 0.8f).normalize());   // both lights in front: all of you lit
            else com.mojang.blaze3d.systems.RenderSystem.setShaderLights(new org.joml.Vector3f(0.3f, -0.6f, 0.75f).normalize(), new org.joml.Vector3f(-0.9f, -0.15f, -0.4f).normalize());
            var disp = minecraft.getEntityRenderDispatcher();
            disp.setRenderShadow(false);
            com.mojang.blaze3d.systems.RenderSystem.runAsFancy(() -> disp.render(minecraft.player, 0, 0, 0, 0f, 1f, g.pose(), g.bufferSource(), 15728880));
            g.flush();
            disp.setRenderShadow(true);
            g.pose().popPose();
            com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        }
        finally { Laptop.gui = false; }
    }

    /** INICIO: you, big and turning; your name; three cards (diamonds, house, city); the way in or the next thing for your house. */
    void home(GuiGraphics g, long now) {
        float a = t(now, 40, 300);
        int px = 16, py = 46, pw = 170, ph = 138;
        g.fill(px, py, px + pw, py + ph, alpha(0xD00C0C0C, a));
        g.renderOutline(px, py, pw, ph, alpha(LINE, a));
        corners(g, px, py, pw, ph, alpha(RED, a));
        ring(g, px + pw / 2, py + ph - 22, 58, 9, alpha(RED, 0.75f * a));
        ring(g, px + pw / 2, py + ph - 22, 40, 6, alpha(RED, 0.35f * a));
        if (a > 0.5f) avatar(g, px + pw / 2 + 12, py + ph - 22, 56, now);
        lupa(g, px + pw - 20, py + 6, a, now);   // a magnifier: your figure, up close

        label(g, "RODSQUARE", 204, 48, 0.9f, alpha(MUTED, a));
        int w0 = width("RODSQUARE", 0.9f), w1 = width(".ONLINE", 0.9f);
        g.fill(204 + w0 + 3, 46, 204 + w0 + 3 + w1 + 5, 57, alpha(TEXT, a));
        label(g, ".ONLINE", 204 + w0 + 6, 48, 0.9f, alpha(INK, a));
        String name = minecraft.player == null ? "" : minecraft.player.getGameProfile().getName().toUpperCase();
        float ns = Math.min(3.8f, 380f / Math.max(1, width(name, 1f)));
        {   // (0.74) your name wears its look here too; the arrows go through the ones you have
            int stl = StickerFx.NAMESTYLE.getOrDefault(minecraft.player.getUUID(), 0), nx = 204;
            for (int i = 0; i < name.length(); i++) {
                String ch = name.substring(i, i + 1);
                int col = stl == 0 ? TEXT : NameStyle.color(stl, i, name.length(), now, 1f, RadioClient.on ? RadioClient.level : 0.5f);
                int dp = NameStyle.depth(stl);
                for (int d2 = dp; d2 >= 1; d2--) label(g, ch, nx + d2, 59 + d2 - Math.round(NameStyle.lift(stl, i, now, 0.5f)), ns, alpha(NameStyle.behind(stl, col), a));
                label(g, ch, nx, 59 - Math.round(NameStyle.lift(stl, i, now, 0.5f)), ns, alpha(col, a));
                nx += width(ch, ns);
            }
            if (NetClient.arr(StickerScreen.state, "names").size() > 1) label(g, "NOMBRE: " + NameStyle.NAMES[Math.max(0, Math.min(NameStyle.NAMES.length - 1, stl))], 552 - width("NOMBRE: " + NameStyle.NAMES[Math.max(0, Math.min(NameStyle.NAMES.length - 1, stl))], 0.8f), 48, 0.8f, alpha(StickerScreen.RAR[NameStyle.RAR[Math.max(0, Math.min(NameStyle.NAMES.length - 1, stl))]], a));
        }

        int cy = 98, cw = 121, ch = 76;
        float a1 = t(now, 120, 280), a2 = t(now, 200, 280), a3 = t(now, 280, 280);
        card(g, 204, cy, cw, ch, a1);
        label(g, "GUARDADOS", 212, cy + 8, 0.9f, alpha(MUTED, a1));
        if (a1 > 0.5f) ClientEvents.icon(g, Items.DIAMOND, 211, cy + 24, 1.25f);
        label(g, String.valueOf(count(now, 120, safe())), 236, cy + 24, 2.6f, alpha(CYAN, a1));
        int hand = minecraft.player == null ? 0 : minecraft.player.getInventory().countItem(Items.DIAMOND);
        body(g, hand + " en mano", 212, cy + 58, alpha(hand > 0 ? CYAN : SOFT, a1));

        int lots = NetClient.i(me(), "lots", owned() ? 1 : 0), area = NetClient.i(me(), "area", 8);
        card(g, 204 + cw + 8, cy, cw, ch, a2);
        label(g, "TU CASA", 212 + cw + 8, cy + 8, 0.9f, alpha(MUTED, a2));
        if (owned()) {
            int lvl = Math.max(1, Math.min(3, (area - 8) / 4 + 1));
            label(g, "NIVEL " + lvl, 212 + cw + 8, cy + 24, 2.2f, alpha(TEXT, a2));
            body(g, area + "×" + area + " · " + lots + (lots == 1 ? " lote" : " lotes"), 212 + cw + 8, cy + 49, alpha(SOFT, a2));
            body(g, NetClient.i(me(), "size", 0) + " bloques", 212 + cw + 8, cy + 58, alpha(MUTED, a2));
            // your house, turning, seen from above at an angle; with more lots, one after the other
            if (a2 > 0.5f) {
                int n = lotsShown(), which = (int) (now / 6000 % n);
                iso(g, 204 + cw + 8 + cw - 30, cy + 34 + Math.round((float) Math.sin(now / 700.0) * 2), 44, now, which);
                if (n > 1) label(g, (which + 1) + "/" + n, 204 + cw + 8 + cw - 22, cy + 8, 0.7f, alpha(MUTED, a2));
            }
        } else {
            label(g, paid() ? "LISTA" : "SIN CASA", 212 + cw + 8, cy + 24, 2.2f, alpha(paid() ? YELLOW : RED, a2));
            body(g, paid() ? "falta elegir dónde va" : "la parcela: " + Plots.HOME_PRICE + " diamantes", 212 + cw + 8, cy + 54, alpha(SOFT, a2));
        }

        int online = NetClient.i(NetClient.roomPc, "city", 0), rank = 1, houses = 0;
        for (var e : NetClient.arr(me(), "sizes")) { houses++; if (e.getAsInt() > NetClient.i(me(), "size", 0)) rank++; }
        card(g, 204 + 2 * (cw + 8), cy, cw, ch, a3);
        label(g, "LA CIUDAD", 212 + 2 * (cw + 8), cy + 8, 0.9f, alpha(MUTED, a3));
        g.fill(212 + 2 * (cw + 8), cy + 31, 212 + 2 * (cw + 8) + 9, cy + 40, alpha(online > 0 ? GREEN : MUTED, a3));
        label(g, String.valueOf(online), 226 + 2 * (cw + 8), cy + 24, 2.6f, alpha(TEXT, a3));
        body(g, online == 1 ? "persona ahora" : "personas ahora", 212 + 2 * (cw + 8), cy + 49, alpha(SOFT, a3));
        body(g, houses + (houses == 1 ? " casa" : " casas") + " en total", 212 + 2 * (cw + 8), cy + 59, alpha(MUTED, a3));

        float a4 = t(now, 420, 300);
        if (entry) { String esc = "ESC: OPCIONES"; label(g, esc, VW - 16 - width(esc, 1f), VH - 16, 1f, alpha(MUTED, a4)); }
        // the map as a square under you, and the bar of items, hearts and hunger under the three cards
        float a5 = t(now, 300, 300);
        int ms = 134, mx = px + (pw - ms) / 2, my = py + ph + 6;   // (0.73: bigger: down to the foot of the screen)
        g.fill(mx - 2, my - 2, mx + ms + 2, my + ms + 2, alpha(0xD00C0C0C, a5));
        if (WorldMap.usable(minecraft) && minecraft.player != null) WorldMap.draw(g, mx, my, ms, ms, minecraft.player.getX(), minecraft.player.getZ(), 1f, false);
        else label(g, "SIN MAPA AQUÍ", mx + 8, my + ms / 2 - 4, 0.8f, alpha(MUTED, a5));
        boolean mapHot = mouseX >= mx && mouseX < mx + ms && mouseY >= my && mouseY < my + ms;
        g.renderOutline(mx - 2, my - 2, ms + 4, ms + 4, alpha(mapHot ? TEXT : LINE, a5));
        float pulse = (now % 1600) / 1600f;   // you, with a ring going out, and a line sweeping over it like a radar
        g.fill(mx + ms / 2 - 1, my + ms / 2 - 1, mx + ms / 2 + 2, my + ms / 2 + 2, alpha(RED, a5));
        ring(g, mx + ms / 2, my + ms / 2, Math.round(3 + pulse * 14), Math.round(3 + pulse * 14), alpha(RED, (1 - pulse) * 0.8f * a5));
        int sweep = my + (int) (now / 18 % ms);
        g.fill(mx, sweep, mx + ms, sweep + 1, alpha(0xFF53FC18, 0.18f * a5));
        label(g, mapHot ? "ABRIR EL MAPA" : "MAPA", mx, my + ms + 4, 0.7f, alpha(mapHot ? TEXT : MUTED, a5));
        miniMap = new int[]{mx, my, ms};
        boolean big = !entry && !NetClient.b(NetClient.roomPc, "inRoom") && NetClient.i(me(), "house", -1) >= 0 && minecraft.level != null && minecraft.level.dimension() == Plots.WORLD;
        if (big) {   // nothing to press here: your life, your hunger and what you carry in hand, large
            g.pose().pushPose();
            float bx = 204 + (VW - 16 - 204 - BAR_W * 1.9f) / 2;   // centred under the cards
            g.pose().translate(bx, 202, 0); g.pose().scale(1.9f, 1.9f, 1);
            bar(g, 0, 0, a5);
            g.pose().popPose();
            barX = bx; barY = 202; barS = 1.9f;
        } else { bar(g, 204, 180, a5); barX = 204; barY = 180; barS = 1; }
        JsonArray stock = NetClient.arr(NetClient.roomPc, "chest");   // what is in your house, sliding past in a row of its own under the rest
        if (!stock.isEmpty() && a5 > 0.5f) {
            int sx0 = 204, sx1 = 584, step = 20, span = Math.max(stock.size() * step, sx1 - sx0 + step), ry = 296;
            float off = now % (span * 60L) / 60f;
            label(g, "EN TU CASA", sx0, ry - 10, 0.8f, alpha(MUTED, a5));
            DeckScreen.clip(g, sx0, ry, sx1, ry + 18);
            for (int i = 0; i < stock.size(); i++) {
                float ix = sx0 + ((i * step - off) % span + span) % span - step;
                if (ix > sx1 - 16 || ix < sx0) continue;
                JsonArray e = stock.get(i).getAsJsonArray();
                g.pose().pushPose();
                g.pose().translate(ix, ry, 0);
                g.renderItem(stock(e), 0, 0);
                qty(g, e.get(1).getAsInt(), 16, 16, 0.6f);   // (0.73.3) how many of each
                g.pose().popPose();
            }
            DeckScreen.unclip(g);
        }
        String stats = NetClient.i(me(), "deaths", 0) + " muertes  ·  " + NetClient.i(me(), "exp", 0) + " viajes completos";
        body(g, stats, 204 + (VW - 16 - 204 - minecraft.font.width(ClientEvents.mono(stats))) / 2, VH - 20, alpha(MUTED, a4));   // (under the buttons, not on them)
    }

    static final int BAR_W = 9 * 20;   // the bar of items' width (nine slots)
    /** Is it dark where you stand: night outside, or little light around you. */
    static boolean dark() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return false;
        var bp = mc.player.blockPosition().above();
        int sky = mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, bp) - mc.level.getSkyDarken(), blk = mc.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, bp);
        return Math.max(sky, blk) < 9;
    }

    /** A soft round light, brightest in the middle. */
    static void halo(GuiGraphics g, float cx, float cy, float r) { halo(g, cx, cy, r, 0x50FFFFFF, 1); }
    /** c: the middle's colour; squash: its height against its width (a shadow on the floor is flat). */
    static void halo(GuiGraphics g, float cx, float cy, float r, int c, float squash) {
        var m = g.pose().last().pose();
        var vc = g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.gui());
        for (int k = 0; k < 24; k++) {
            double a0 = k * Math.PI / 12, a1 = (k + 1) * Math.PI / 12;
            vc.addVertex(m, cx, cy, 10).setColor(c); vc.addVertex(m, cx, cy, 10).setColor(c);
            vc.addVertex(m, cx + r * (float) Math.cos(a1), cy + r * squash * (float) Math.sin(a1), 10).setColor(c & 0xFFFFFF);
            vc.addVertex(m, cx + r * (float) Math.cos(a0), cy + r * squash * (float) Math.sin(a0), 10).setColor(c & 0xFFFFFF);
        }
        g.flush();
    }

    /** A small magnifier, its glass catching the light now and then. */
    static void lupa(GuiGraphics g, int x, int y, float a, long now) {
        int c = alpha(TEXT, a);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.25f, 0.25f, 1);   // (the notebook's page is drawn four times finer than its units)
        for (int i = 0; i < 360; i += 3) { double r = Math.toRadians(i); int px = 24 + (int) Math.round(Math.cos(r) * 19), py = 24 + (int) Math.round(Math.sin(r) * 19); g.fill(px - 2, py - 2, px + 2, py + 2, c); }
        for (int i = 0; i < 22; i++) g.fill(38 + i, 38 + i, 44 + i, 44 + i, c);
        g.fill(14, 14, 20, 20, alpha(now % 2400 < 300 ? TEXT : MUTED, a));
        g.pose().popPose();
    }

    /** What the HUD shows at the bottom of the game, repeated on the notebook: hearts, hunger and the nine slots. */
    void bar(GuiGraphics g, int x, int y, float a) {
        var p = minecraft.player;
        if (p == null) return;
        var full = net.minecraft.resources.ResourceLocation.withDefaultNamespace("hud/heart/full");
        var half = net.minecraft.resources.ResourceLocation.withDefaultNamespace("hud/heart/half");
        var back = net.minecraft.resources.ResourceLocation.withDefaultNamespace("hud/heart/container");
        var ff = net.minecraft.resources.ResourceLocation.withDefaultNamespace("hud/food_full");
        var fh = net.minecraft.resources.ResourceLocation.withDefaultNamespace("hud/food_half");
        var fe = net.minecraft.resources.ResourceLocation.withDefaultNamespace("hud/food_empty");
        int hp = Math.round(p.getHealth()), food = p.getFoodData().getFoodLevel();
        for (int i = 0; i < 10; i++) {
            g.blitSprite(back, x + i * 8, y, 9, 9);
            if (hp >= i * 2 + 2) g.blitSprite(full, x + i * 8, y, 9, 9); else if (hp == i * 2 + 1) g.blitSprite(half, x + i * 8, y, 9, 9);
            int fx = x + 180 - 9 - i * 8;
            g.blitSprite(fe, fx, y, 9, 9);
            if (food >= i * 2 + 2) g.blitSprite(ff, fx, y, 9, 9); else if (food == i * 2 + 1) g.blitSprite(fh, fx, y, 9, 9);
        }
        for (int i = 0; i < 9; i++) {
            int sx = x + i * 20, sy = y + 12;
            g.fill(sx, sy, sx + 19, sy + 19, alpha(0xD00C0C0C, a));
            g.renderOutline(sx, sy, 19, 19, alpha(i == p.getInventory().selected ? TEXT : LINE, a));
            var st = p.getInventory().getItem(i);
            if (!st.isEmpty() && StickerScreen.data(st).getInt(Stickers.BAGSKIN) > 0) { g.flush(); DeckScreen.scissor(g, sx, sy, sx + 20, sy + 20); Geo.icon(g, st, sx + 10, sy + 10, 19); g.flush(); DeckScreen.unscissor(g); }   // a backpack thing: the backpack itself, with what it has on
            else if (!st.isEmpty()) { g.renderItem(st, sx + 1, sy + 1); g.renderItemDecorations(minecraft.font, st, sx + 1, sy + 1); }
        }
    }

    // ------------------------------------------------------------------ INVENTARIO

    /** What you have on, each piece in its box with a line to where it goes on you; your clothes (from the shop, soon); what you carry; your chests. */
    /** INVENTARIO: the wheel over your figure brings you closer, smoothly; far in, everything around you steps aside. */
    static float zoomTo = 1, zoomNow = 1;
    /** Moved by hand with the right button (back to the middle as you zoom out). */
    static float panX, panY;
    static long zoomAt;
    static final int ZX0 = 16, ZY0 = 46, ZX1 = 386, ZY1 = 308;   // where your figure can grow (left of the inventory's card)
    /** How much the boxes around you have stepped aside: 0 shown .. 1 gone. */
    static float zoomHide() { return Math.max(0, Math.min(1, (zoomNow - 1.35f) / 0.5f)); }

    @Override
    boolean wheeled(double mx, double my, double sx, double sy) {
        if (tab == INVENTARIO && menuSlot == -1 && mx >= ZX0 && mx < ZX1 && my >= ZY0 && my < ZY1) { zoomTo = Math.max(1, Math.min(3.4f, zoomTo * (float) Math.pow(1.15, sy))); return true; }
        return super.wheeled(mx, my, sx, sy);
    }

    void inventory(GuiGraphics g, long now) {
        float a = t(now, 40, 300);
        float zdt = zoomAt == 0 ? 0 : Math.min(0.1f, (now - zoomAt) / 1000f);
        zoomAt = now;
        zoomNow += (zoomTo - zoomNow) * (1 - (float) Math.exp(-9 * zdt));   // eased: it glides to where the wheel left it
        if (Math.abs(zoomTo - zoomNow) < 0.002f) zoomNow = zoomTo;
        float hide = zoomHide(), show = 1 - hide;
        if (hide < 0.5f && minecraft.player != null) {   // PIEL: a piece like the others, between OTRA MANO and the clothes
            float pa2 = t(now, 520, 260) * a;
            int[] cur = StickerFx.SKINS.getOrDefault(minecraft.player.getUUID(), new int[]{-1, 0});
            int look = StickerFx.LOOKS.getOrDefault(minecraft.player.getUUID(), 1);
            int col = 0xFF000000 | (cur[0] >= 0 ? cur[0] : Uniform.TONES[Math.min(4, look & 7)]);
            boolean ov = mouseX >= SKX && mouseX < SKX + 22 && mouseY >= SKY && mouseY < SKY + 22;
            g.fill(SKX, SKY, SKX + 22, SKY + 22, alpha(0xFF0C0C0C, pa2));
            g.fill(SKX + 4, SKY + 4, SKX + 18, SKY + 18, alpha(col, pa2));
            g.renderOutline(SKX, SKY, 22, 22, alpha(ov || skinOpen ? RED : TEXT, pa2));
            if (skinOpen) {
                for (int i = 0; i < 64; i += 2) for (int j = 0; j < 22; j += 2)
                    g.fill(SKX + 27 + i, SKY + j, SKX + 29 + i, SKY + j + 2, alpha(0xFF000000 | java.awt.Color.HSBtoRGB(i / 64f, skinSat(j / 22f), skinLum(j / 22f)), pa2));
                int px = SKX + 27 + Math.round(skinHue * 64), py = SKY + Math.round(skinBri * 22);
                g.renderOutline(px - 2, py - 2, 4, 4, alpha(TEXT, pa2));
                g.renderOutline(SKX + 27, SKY, 64, 22, alpha(LINE, pa2));
            } else {
                label(g, "PIEL", SKX + 27, SKY + 2, 0.8f, alpha(MUTED, pa2));
                label(g, (cur[0] >= 0 ? "PROPIA" : "TONO " + (Math.min(4, look & 7) + 1)) , SKX + 27, SKY + 12, 1f, alpha(TEXT, pa2));
            }
            for (int k = 0; k < 6; k++) {   // the five tones and your own (+)
                int x = SKX + k * 11, y = SKY + 26;
                boolean on = k < 5 ? cur[0] < 0 && (look & 7) == k : k == 5 ? skinOpen || cur[0] >= 0 : cur[1] == 1;
                g.fill(x, y, x + 9, y + 9, alpha(k < 5 ? 0xFF000000 | Uniform.TONES[k] : 0xFF0C0C0C, pa2));
                if (k == 5) { g.fill(x + 4, y + 2, x + 5, y + 7, alpha(TEXT, pa2)); g.fill(x + 2, y + 4, x + 7, y + 5, alpha(TEXT, pa2)); }
                if (k == 6) for (int[] d : new int[][]{{2, 3}, {5, 2}, {4, 5}, {6, 6}, {2, 6}}) g.fill(x + d[0], y + d[1], x + d[0] + 1, y + d[1] + 1, alpha(cur[1] == 1 ? 0xFFC08A5A : 0xFF4A4A48, pa2));
                g.renderOutline(x - (on ? 1 : 0), y - (on ? 1 : 0), 9 + (on ? 2 : 0), 9 + (on ? 2 : 0), alpha(on ? TEXT : LINE, pa2));
            }
        }
        for (var w : children()) if (w instanceof net.minecraft.client.gui.components.AbstractWidget aw && aw.getY() > 250 && aw.getX() < ZX1) aw.visible = hide < 0.5f;   // (the toggles under you too)
        if (minecraft.player == null) return;
        var inv = minecraft.player.getInventory();
        boolean walk = tabFrom == INICIO && tabAt > openedAt;   // from INICIO you walk over to the middle of this page, and then the lines find you
        float mv = walk ? easeOut((now - tabAt) / 420f) : 1;
        int cx = Math.round(101 + 113 * mv), feet = Math.round(270 - 32 * mv), late = walk ? 260 : 0;
        float zs = 92 - 4 * mv, mid = feet - zs * 1.3f;   // your chest stays put as you come closer (the face stays in view)
        if (zoomTo <= 1.001f) { panX *= 0.85f; panY *= 0.85f; }   // (all the way out: it comes back to its place)
        { float lim = 92 * Math.max(0, zoomNow - 1); panX = Math.max(-lim, Math.min(lim, panX)); panY = Math.max(-lim * 1.4f, Math.min(lim * 1.4f, panY)); }   // (0.73: as it zooms out it comes back with it, never left below)
        float head0 = feet - 0.3f * zs - 1.6f * zs, headAt = head0 + ((ZY0 + ZY1) / 2f - head0) * hide;   // (0.73) the zoom goes to your head: it stays where it is, then glides to the middle
        int zcx = Math.round(cx + ((ZX0 + ZX1) / 2f - cx) * hide + panX), zfeet = Math.round(headAt + 1.6f * zs * zoomNow + panY);
        if (zoomNow > 1.001f) { g.flush(); scissor(g, ZX0, ZY0, ZX1, ZY1); }
        ring(g, zcx, zfeet, Math.round(54 * zoomNow), Math.round(8 * zoomNow), alpha(RED, 0.75f * Math.max(a, walk ? 1 : 0)));
        if (a > 0.5f || walk) avatar(g, zcx, zfeet, zs * zoomNow, now, 0.28f);
        if (zoomNow > 1.001f) { g.flush(); unscissor(g); }
        a *= show;
        ItemStack hot = ItemStack.EMPTY;
        int hx = 0, hy = 0;
        Object[][] worn = {{"CASCO", inv.getArmor(3), HELM, 58, 92}, {"PECHERA", inv.getArmor(2), CHEST, 104, 136}, {"PANTALONES", inv.getArmor(1), LEGS, 156, 182}, {"BOTAS", inv.getArmor(0), BOOTS, 202, 226}};
        for (int i = 0; i < worn.length; i++) {
            float ra = t(now, 100 + late + i * 70, 260) * show;
            ItemStack st = (ItemStack) worn[i][1];
            int y = (Integer) worn[i][3], by = (Integer) worn[i][4];
            boolean over = piece(g, (String) worn[i][0], st, (String[]) worn[i][2], 16, y, ra);
            int lc = alpha(over ? RED : st.isEmpty() ? LINE : TEXT, ra);
            line(g, 124, y + 11, 150, y + 11, lc); line(g, 150, y + 11, cx - 22, by, lc);
            if (over && !st.isEmpty()) { hot = st; hx = 44; hy = y + 26; }
        }
        Object[][] hands = {{"EN LA MANO", minecraft.player.getMainHandItem(), 118, 150}, {"OTRA MANO", minecraft.player.getOffhandItem(), 164, 158}};
        for (int i = 0; i < hands.length; i++) {
            float ra = t(now, 380 + late + i * 70, 260) * show;
            ItemStack st = (ItemStack) hands[i][1];
            int y = (Integer) hands[i][2];
            boolean over = piece(g, (String) hands[i][0], st, HAND, 284, y, ra);
            int lc = alpha(over ? RED : st.isEmpty() ? LINE : TEXT, ra);
            line(g, 280, y + 11, 264, y + 11, lc); line(g, 264, y + 11, cx + 24, (Integer) hands[i][3], lc);
            if (over && !st.isEmpty()) { hot = st; hx = 284; hy = y + 26; }
        }
        // clothes: their own places, empty until the shop sells them
        float ca = t(now, 520, 300) * show;
        label(g, "ROPA", 16, 266, 1f, alpha(MUTED, ca));
        String[] names = {"GORRA", "REMERA", "PANTALÓN", "ZAPATILLAS"};
        String[][] marks = {CAP, SHIRT, LEGS, BOOTS};
        for (int i = 0; i < 4; i++) {
            int x = 58 + i * 82;
            Object[][] sh = i == 1 ? StickerFx.SHIRTS.get(minecraft.player.getUUID()) : null;
            g.renderOutline(x, 258, 22, 22, alpha(sh != null && sh.length > 0 ? TEXT : LINE, ca));
            if (sh != null && sh.length > 0) { StickerScreen.thumb(g, (String) sh[0][0], x + 2, 260, 18); label(g, "SACAR: CLICK", x + 27, 270, 0.8f, alpha(MUTED, ca)); if (sh.length > 1) label(g, (sh.length - 1) + (sh.length == 2 ? " PARCHE" : " PARCHES"), x + 27, 279, 0.7f, alpha(SOFT, ca)); continue; }
            bitmap(g, marks[i], x + 5, 258 + (22 - marks[i].length) / 2, 1, alpha(0xFF4A4A48, ca));
            label(g, names[i], x + 27, 260, 0.8f, alpha(MUTED, ca));
            label(g, "—", x + 27, 270, 1f, alpha(0xFF4A4A48, ca));
        }

        // what you carry, and your chests at home
        float pa = t(now, 160, 300);
        card(g, 388, 46, 196, 262, pa);
        label(g, "INVENTARIO", 396, 53, 1f, alpha(TEXT, pa));
        // your backpack and your notebook: two things like the rest, that are only yours and only for customising
        String me = minecraft.player.getGameProfile().getName();
        int overFake = -1;
        for (int k = 0; k < 2; k++) {
            int x = FX + k * (FS + 6);
            boolean over = mouseX >= x && mouseX < x + FS && mouseY >= FY && mouseY < FY + FS;
            if (over) overFake = k;
            float fa = pa * (1 - zoomHide());   // (they step aside too when you come close)
            if (fa < 0.02f) continue;
            g.fill(x, FY, x + FS, FY + FS, alpha(0xFF0C0C0C, fa));
            g.renderOutline(x, FY, FS, FS, alpha(menuSlot == (k == 0 ? BAG : NB) ? RED : over ? TEXT : LINE, fa));
            int wornBag = StickerFx.BAGM.getOrDefault(minecraft.player.getUUID(), 0);
            if (k == 0 && wornBag > 0) { g.flush(); DeckScreen.scissor(g, x + 1, FY + 1, x + FS - 1, FY + FS - 1); Geo.icon(g, wornBag, x + FS / 2f, FY + FS / 2f, FS * 0.8f); g.flush(); DeckScreen.unscissor(g); } else fake(g, k, x + (FS - 36) / 2, FY + (FS - 36) / 2, fa);   // the backpack you have on
            label(g, k == 0 ? "MOCHILA" : "NOTEBOOK", x + (FS - width(k == 0 ? "MOCHILA" : "NOTEBOOK", 0.8f)) / 2, FY + FS + 3, 0.8f, alpha(MUTED, fa));
        }
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i < 27 ? i + 9 : i - 27);
            int x = 394 + (i % 9) * 21, y = 66 + (i / 9) * 21 + (i >= 27 ? 4 : 0);
            if (slot(g, st, null, x, y, pa) && !st.isEmpty()) { hot = st; hx = Math.min(x, 440); hy = y + 24; }
        }
        int[] bags = bagRow();   // the backpacks you own, each as big as four squares: one click and it is the one you wear
        if (bags.length > 1) {
            label(g, "MOCHILAS", 396, 158, 0.8f, alpha(MUTED, pa));
            int onBag = StickerFx.BAGM.getOrDefault(minecraft.player.getUUID(), 0);
            for (int i = 0; i < bags.length; i++) {
                int[] r = bagRect(i);
                boolean over = mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] && mouseY < r[1] + r[3];
                g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], alpha(bags[i] == onBag ? 0xFF1A1418 : 0xFF0C0C0C, pa));
                g.renderOutline(r[0], r[1], r[2], r[3], alpha(bags[i] == onBag ? RED : over ? TEXT : LINE, pa));
                g.flush(); DeckScreen.scissor(g, r[0] + 1, r[1] + 1, r[0] + r[2] - 1, r[1] + r[3] - 1);   // (inside its square, whatever its size)
                Object[][] on = bags[i] == onBag ? StickerFx.BAGS.get(minecraft.player.getUUID()) : StickerScreen.BAGLOOK.get(bags[i]);   // what it has on, in 3D
                if (bags[i] == 0) ownBag(g, r[0] + r[2] / 2f, r[1] + r[3] / 2f + 2, r[2] * 1.1f, on); else Geo.icon(g, bags[i], r[0] + r[2] / 2f, r[1] + r[3] / 2f, r[2] * 0.9f, on);
                g.flush(); DeckScreen.unscissor(g);
                if (over) { String nm = bags[i] == 0 ? "LA TUYA" : Geo.NAMES[bags[i] - 1]; g.pose().pushPose(); g.pose().translate(0, 0, 400); label(g, nm + (bags[i] == onBag ? "  ·  PUESTA" : "  ·  CLICK: PONÉRMELA"), r[0], r[1] - 9, 0.7f, alpha(TEXT, pa)); g.pose().popPose(); }
            }
        }
        int cy0 = bags.length > 1 ? 54 : 0;   // (the house's list a row lower)
        JsonArray ch = NetClient.arr(NetClient.roomPc, "chest");
        label(g, "EN TU CASA  ·  " + NetClient.i(NetClient.roomPc, "stored", 0), 396, 164 + cy0, 1f, alpha(TEXT, pa));
        if (!owned()) body(g, "Todavía no tenés casa.", 396, 180 + cy0, alpha(MUTED, pa));
        else if (ch.isEmpty()) body(g, "Los cofres de tu casa están vacíos.", 396, 180 + cy0, alpha(MUTED, pa));
        boolean many = ch.size() > 45;   // many kinds of things: smaller squares, so they all fit
        for (int i = 0; many && i < Math.min(117 - cy0 / 14 * 13, ch.size()); i++) {
            JsonArray e = ch.get(i).getAsJsonArray();
            ItemStack st = stock(e);
            int x = 394 + (i % 13) * 14, y = 178 + cy0 + (i / 13) * 14;
            boolean over = mouseX >= x && mouseX < x + 13 && mouseY >= y && mouseY < y + 13;
            g.fill(x, y, x + 13, y + 13, alpha(0xFF0C0C0C, pa));
            g.renderOutline(x, y, 13, 13, alpha(over ? TEXT : LINE, pa));
            if (pa > 0.5f) { g.pose().pushPose(); g.pose().translate(x + 1.5f, y + 1.5f, 0); g.pose().scale(0.625f, 0.625f, 1); g.renderItem(st, 0, 0); g.pose().popPose(); g.pose().pushPose(); g.pose().translate(x, y, 0); qty(g, e.get(1).getAsInt(), 13, 13, 0.5f); g.pose().popPose(); }
            if (over) { hot = st; hx = Math.min(x, 440); hy = y + 16; }
        }
        for (int i = 0; !many && i < Math.min(45 - (cy0 > 0 ? 27 : 0), ch.size()); i++) {
            JsonArray e = ch.get(i).getAsJsonArray();
            int n = e.get(1).getAsInt();
            ItemStack st = stock(e);
            int x = 394 + (i % 9) * 21, y = 178 + cy0 + (i / 9) * 21;
            if (slot(g, st, n >= 1000 ? n / 1000 + "k" : n == 1 ? null : String.valueOf(n), x, y, pa)) { hot = st; hx = Math.min(x, 440); hy = y + 24; }
        }
        if (menuSlot != -1) {   // the menu of the thing you touched, over everything; nothing else pops up meanwhile
            List<Object[]> o = menu();
            int[] at = menuAt();
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            g.fill(at[0] - 1, at[1] - 1, at[0] + MW + 1, at[1] + o.size() * 17, INK);   // nothing shows between its rows
            for (int i = 0; i < o.size(); i++) {
                int y = at[1] + i * 17;
                boolean over = mouseX >= at[0] && mouseX < at[0] + MW && mouseY >= y && mouseY < y + 16;
                g.fill(at[0], y, at[0] + MW, y + 16, over ? RED : TEXT);
                g.renderOutline(at[0], y, MW, 16, INK);
                label(g, (String) o.get(i)[0], at[0] + (MW - width((String) o.get(i)[0], 1f)) / 2, y + 4, 1f, INK);
            }
            g.pose().popPose();
        } else if (overFake >= 0) {
            String n = overFake == 0 ? "MOCHILA" : "NOTEBOOK", l2 = "propiedad de " + me;
            int w = Math.max(width(n, 1.3f), minecraft.font.width(ClientEvents.mono(l2))) + 12, x = FX + overFake * (FS + 6), y = FY + FS + 14;
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            g.fill(x, y, x + w, y + 32, TEXT);
            label(g, n, x + 6, y + 5, 1.3f, INK);
            body(g, l2, x + 6, y + 19, 0xFF2A2A2A);
            g.pose().popPose();
        } else if (!hot.isEmpty()) tip(g, hot, hx, Math.min(hy, VH - 60));
    }

    /** The backpack (0) or the notebook (1), drawn 36 across. */
    /** Your own backpack small and turning, with what it has on. */
    static void ownBag(GuiGraphics g, float cx, float cy, float size, Object[][] on) {
        g.flush();
        var ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 300);
        ps.scale(size, size, -size);
        ps.mulPose(com.mojang.math.Axis.XP.rotation(-0.25f));
        ps.mulPose(com.mojang.math.Axis.YP.rotation(Util.getMillis() / 1500f + (float) Math.PI));
        ps.translate(0, -6f / 16, -3.5f / 16);
        com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
        Backpack.own(ps, g.bufferSource(), 0xF000F0, on);
        g.flush();
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        ps.popPose();
    }

    /** A thing in your chests at home: {id, count} for the plain ones, {id, count, the thing itself} for one of a kind (worn, personalised). */
    static ItemStack stock(JsonArray e) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (e.size() > 2 && mc.level != null) try {
            ItemStack st = ItemStack.parseOptional(mc.level.registryAccess(), net.minecraft.nbt.TagParser.parseTag(e.get(2).getAsString()));
            if (!st.isEmpty()) return st;
        } catch (Exception ignored) { }
        return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(e.get(0).getAsString())));
    }

    static void fake(GuiGraphics g, int k, int x, int y, float a) {
        if (k == 0) {
            g.fill(x + 14, y + 6, x + 22, y + 8, alpha(0xFF6A6A68, a)); g.fill(x + 14, y + 6, x + 16, y + 11, alpha(0xFF6A6A68, a)); g.fill(x + 20, y + 6, x + 22, y + 11, alpha(0xFF6A6A68, a));
            g.fill(x + 9, y + 11, x + 27, y + 30, alpha(0xFF8A8A88, a)); g.fill(x + 9, y + 11, x + 27, y + 17, alpha(0xFFA6A6A2, a));
            g.fill(x + 9, y + 20, x + 27, y + 22, alpha(0xFF3A3A3A, a)); g.fill(x + 16, y + 19, x + 20, y + 23, alpha(RED, a));
        } else {
            g.fill(x + 7, y + 8, x + 29, y + 23, alpha(0xFF1A1A1A, a)); g.renderOutline(x + 7, y + 8, 22, 15, alpha(0xFF4A4A48, a));
            g.fill(x + 14, y + 11, x + 22, y + 19, alpha(TEXT, a)); g.fill(x + 16, y + 13, x + 20, y + 17, alpha(RED, a));
            g.fill(x + 4, y + 24, x + 32, y + 27, alpha(0xFF3A2030, a)); g.fill(x + 4, y + 27, x + 32, y + 28, alpha(RED, a * 0.7f));
        }
    }

    /** One worn piece: its box (the item, or a faint drawing of what goes there), what it is called, and whether the mouse is on it. */
    boolean piece(GuiGraphics g, String what, ItemStack st, String[] mark, int x, int y, float a) {
        boolean over = mouseX >= x && mouseX < x + 100 && mouseY >= y && mouseY < y + 22;
        g.fill(x, y, x + 22, y + 22, alpha(over && !st.isEmpty() ? RED : 0xFF0C0C0C, a));
        g.renderOutline(x, y, 22, 22, alpha(st.isEmpty() ? LINE : over ? RED : TEXT, a));
        if (st.isEmpty()) bitmap(g, mark, x + 5, y + (22 - mark.length) / 2, 1, alpha(0xFF4A4A48, a));
        else if (a > 0.5f) { g.renderItem(st, x + 3, y + 3); g.renderItemDecorations(minecraft.font, st, x + 3, y + 3); }
        label(g, what, x + 27, y + 2, 0.8f, alpha(MUTED, a));
        String name = st.isEmpty() ? "—" : st.getHoverName().getString().toUpperCase();
        if (width(name, 1f) > 72) { while (name.length() > 3 && width(name + "…", 1f) > 72) name = name.substring(0, name.length() - 1); name += "…"; }
        label(g, name, x + 27, y + 12, 1f, alpha(st.isEmpty() ? 0xFF4A4A48 : TEXT, a));
        if (!st.isEmpty() && a > 0.5f) {   // who made it, and the stickers on it over its box
            var d = StickerScreen.data(st);
            String ow = d.getString("network_owner");
            if (!ow.isEmpty()) label(g, "CRAFTEADO POR " + ow.toUpperCase(), x + 27, y + 23, 0.7f, alpha(BONE, a));
            var l = d.getList(Stickers.TAG, 10);
            for (int i = 0; i < l.size() && i < 5; i++) StickerScreen.thumb(g, l.getCompound(i).getString("k"), x + i * 10, y - 10, 9);
        }
        return over;
    }

    /** A slot of the grids; true when the mouse is on it. */
    boolean slot(GuiGraphics g, ItemStack st, String count, int x, int y, float a) {
        boolean over = mouseX >= x && mouseX < x + 20 && mouseY >= y && mouseY < y + 20;
        g.fill(x, y, x + 20, y + 20, alpha(0xFF0C0C0C, a));
        int tn = StickerScreen.tint(st);
        if (tn != 0) g.fill(x + 1, y + 1, x + 19, y + 19, alpha(tn, a));
        g.renderOutline(x, y, 20, 20, alpha(over && !st.isEmpty() ? TEXT : LINE, a));
        if (st.isEmpty() || a < 0.5f) return over;
        if (StickerScreen.data(st).getInt(Stickers.BAGSKIN) > 0) { g.flush(); DeckScreen.scissor(g, x + 1, y + 1, x + 19, y + 19); Geo.icon(g, st, x + 10, y + 10, 18); g.flush(); DeckScreen.unscissor(g); return over; }   // a backpack thing: the backpack, with what it has on
        g.renderItem(st, x + 2, y + 2);
        if (count == null) g.renderItemDecorations(minecraft.font, st, x + 2, y + 2); else g.renderItemDecorations(minecraft.font, st, x + 2, y + 2, count);
        return over;
    }

    /** How many, small, in the corner of a square w × h (from 2 up; thousands as 3k). */
    void qty(GuiGraphics g, int n, int w, int h, float sc) {
        if (n < 2) return;
        String t = n >= 1000 ? n / 1000 + "k" : String.valueOf(n);
        g.pose().pushPose();
        g.pose().translate(w - minecraft.font.width(t) * sc, h - 8 * sc, 220);
        g.pose().scale(sc, sc, 1);
        g.drawString(minecraft.font, t, 0, 0, 0xFFFFFFFF, true);
        g.pose().popPose();
    }

    /** What a thing is, in a white card: its name, what it protects, how much use it has left, whether it is saved. */
    void tip(GuiGraphics g, ItemStack st, int x, int y) {
        var tcd = st.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if (tcd != null && tcd.getUnsafe().getCompound(Stickers.STICKER).getInt("t") == 3) {   // a shirt: big, on its own, turning
            int bx = Math.max(4, x - 112), by = Math.max(40, y - 40);
            g.pose().pushPose(); g.pose().translate(0, 0, 150);
            g.fill(bx, by, bx + 104, by + 112, 0xF0070707);
            g.renderOutline(bx, by, 104, 112, LINE);
            g.pose().popPose();
            Uniform.floating(g, tcd.getUnsafe().getCompound(Stickers.STICKER).getString("k"), bx + 52, by + 56, 120, net.minecraft.Util.getMillis(), Uniform.patches(st));
        }
        List<String> lines = new ArrayList<>();
        if (st.getItem() instanceof ArmorItem ar) lines.add("armadura +" + ar.getDefense());
        if (st.isEnchanted()) lines.add("encantado");
        if (st.is(Items.DIAMOND) && minecraft.player != null) {   // all your diamonds, wherever they are
            int carried = minecraft.player.getInventory().countItem(Items.DIAMOND), home = 0;
            for (var e : NetClient.arr(NetClient.roomPc, "chest")) if (e.getAsJsonArray().get(0).getAsString().equals("minecraft:diamond")) home += e.getAsJsonArray().get(1).getAsInt();
            lines.add("llevás " + carried); lines.add("en tu casa: " + home); lines.add("total: " + (carried + home));
        } else if (minecraft.player != null && !st.isEmpty()) {   // 0.72.1: how many of it you have at home
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
            int home = 0;
            for (var e : NetClient.arr(NetClient.roomPc, "chest")) {
                var ea = e.getAsJsonArray();
                if (!ea.get(0).getAsString().equals(id)) continue;
                if (tcd != null) {   // (0.74.2) a sticker, a capsule, a thing with stickers: only the ones that are this same one, not every paper
                    ItemStack other = ea.size() > 2 ? HOME_PARSED.computeIfAbsent(ea.get(2).getAsString(), k -> { try { return ItemStack.parse(minecraft.level.registryAccess(), net.minecraft.nbt.TagParser.parseTag(k)).orElse(ItemStack.EMPTY); } catch (Exception ex) { return ItemStack.EMPTY; } }) : ItemStack.EMPTY;
                    var ocd = other.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                    boolean stk = tcd.getUnsafe().contains(Stickers.STICKER);
                    if (ocd == null || (stk ? ocd.getUnsafe().getCompound(Stickers.STICKER).getInt("i") != tcd.getUnsafe().getCompound(Stickers.STICKER).getInt("i") || !ocd.getUnsafe().contains(Stickers.STICKER) : !ItemStack.isSameItemSameComponents(other, st))) continue;
                }
                home += ea.get(1).getAsInt();
            }
            lines.add("en tu casa: " + home);
        }
        var cd = st.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
// (no "SIN GUARDAR" line: asked)
        int nst = StickerScreen.count(st);
        if (nst > 0) lines.add(0, nst + (nst == 1 ? " sticker" : " stickers"));
        int npa = StickerScreen.data(st).getList(Stickers.TEEDATA, 10).size();
        if (npa > 0) lines.add(0, npa + (npa == 1 ? " parche" : " parches"));
        String name = st.getHoverName().getString().toUpperCase();
        int nameCol = nst > 0 ? 0xFF000000 | StickerScreen.tint(st) : INK;
        int w = width(name, 1.3f) + 12;
        for (String l : lines) w = Math.max(w, minecraft.font.width(ClientEvents.mono(l)) + 12);
        x = Math.max(4, Math.min(x, VW - w - 4));
        int h = 18 + lines.size() * 10 + 4;
        g.pose().pushPose();
        g.pose().translate(0, 0, 700);   // (over the backpacks turning in their boxes)
        g.fill(x, y, x + w, y + h, TEXT);
        label(g, name, x + 6, y + 5, 1.3f, nameCol);
        for (int i = 0; i < lines.size(); i++) body(g, lines.get(i), x + 6, y + 19 + i * 10, lines.get(i).startsWith("SIN GUARDAR") ? 0xFFB3122B : 0xFF2A2A2A);
        g.pose().popPose();
    }

    // ------------------------------------------------------------------ TIENDA

    // the shop's windows: where each stands, and which kind each sells (-1: nothing yet)
    static final int[] TX = {16, 102, 188, 274, 360, 16, 102, 188, 274, 360}, TY = {58, 58, 58, 58, 58, 164, 164, 164, 164, 164}, SELL = {1, 0, 2, -1, -2, -1, 3, -1, -1, -3};   // (-3: the backpacks, on a page of their own)   // (-2: the picture, the one thing with a fixed price)

    static int capPage;
    static final int CW = 132, CH = 60;
    /** One capsule as the shop shows it: its picture behind (placed by hand, a vignette if wanted), the pill, its name in its lettering, and some of what can come out going by. */
    static void capCard(GuiGraphics g, JsonObject c, int x, int y, float ra, long now, boolean over) {
        var font = net.minecraft.client.Minecraft.getInstance().font;
        card(g, x, y, CW, CH, ra);
        String img = NetClient.s(c, "img", "");
        if (!img.isEmpty() && ra > 0.05f) {
            g.flush(); DeckScreen.scissor(g, x + 1, y + 1, x + CW - 1, y + CH - 1);
            float z = NetClient.i(c, "iz", 1000) / 1000f, asp = Images.aspect(img), bw = CW - 2, bh = CH - 2, w, h;
            if (asp > bw / bh) { h = bh * z; w = h * asp; } else { w = bw * z; h = w / asp; }
            float px = x + 1 + (bw - w) / 2 + NetClient.i(c, "ix", 0) / 1000f * bw, py = y + 1 + (bh - h) / 2 + NetClient.i(c, "iy", 0) / 1000f * bh;
            g.pose().pushPose(); g.pose().translate(px, py, 0);
            Images.draw(g, img, w, h, 0, 1, 1, ra);
            g.pose().popPose();
            g.fill(x + 1, y + 1, x + CW - 1, y + CH - 1, alpha(0x40000000, ra));   // (a little darker: the words stay readable)
            if (NetClient.i(c, "vig", 0) == 1) for (int k = 0; k < 14; k++) g.renderOutline(x + 1 + k, y + 1 + k, CW - 2 - k * 2, CH - 2 - k * 2, alpha(((int) (200 * (1 - k / 14f) * (1 - k / 14f)) << 24), ra));   // the vignette
            g.flush(); DeckScreen.unscissor(g);
        }
        int sign = 0xFF000000 | NetClient.i(c, "sign", 0xFFFFFF);
        g.fill(x, y, x + CW, y + 2, alpha(sign, ra));
        Ui.pill(g, x + 22, y + 28 + (float) Math.sin(now / 420.0 + x) * (over ? 2.5f : 1.2f), 30, 7, NetClient.i(c, "pill", 0xFFFFFF), ra);
        var comp = capText(NetClient.s(c, "name", ""), NetClient.i(c, "font", 0));
        float ns = Math.min(1.1f, 84f / Math.max(1, font.width(comp)));
        g.pose().pushPose(); g.pose().translate(x + 44, y + 7, 0); g.pose().scale(ns, ns, 1);
        g.drawString(font, comp, 0, 0, alpha(sign, ra), true);
        g.pose().popPose();
        // some of what can come out, at random, going by
        List<JsonObject> pool = StickerScreen.poolOf(NetClient.i(c, "groups", 0));
        if (pool.isEmpty() || ra < 0.5f) return;
        java.util.Random rnd = new java.util.Random(NetClient.i(c, "id", 0) * 7919L + now / 30000);
        java.util.Collections.shuffle(pool, rnd);
        int n = Math.min(6, pool.size()), span = Math.max(n * 20, 90);
        float off = (now / 45f) % span;
        g.flush(); DeckScreen.scissor(g, x + 44, y + 18, x + CW - 4, y + 38);
        for (int rep = 0; rep < 2; rep++) for (int j = 0; j < n; j++) {
            float ix = x + 44 + j * (span / (float) n) + rep * span - off;
            if (ix < x + 26 || ix > x + CW) continue;
            JsonObject f = pool.get(j);
            int rc = StickerScreen.RAR[Math.max(0, Math.min(3, NetClient.i(f, "rar", 0)))];
            g.fill(Math.round(ix), y + 36, Math.round(ix) + 18, y + 37, alpha(rc, ra));
            g.pose().pushPose(); g.pose().translate(ix, y + 19, 0);
            if (f.has("t")) StickerScreen.drawPrize(g, NetClient.i(f, "t", 0), NetClient.i(f, "n", 0), 9, 8, 16);
            else StickerScreen.thumb(g, NetClient.s(f, "key", ""), 1, 0, 16);
            g.pose().popPose();
        }
        g.flush(); DeckScreen.unscissor(g);
    }
    /** The owner's capsules on sale. */
    static List<JsonObject> caps() { List<JsonObject> l = new ArrayList<>(); for (var e : NetClient.arr(StickerScreen.state, "caps")) if (NetClient.b(e.getAsJsonObject(), "on")) l.add(e.getAsJsonObject()); return l; }
    /** A capsule's name in the lettering the owner chose for it. */
    static net.minecraft.network.chat.MutableComponent capText(String s, int font) { return font == 1 ? ClientEvents.mono(s) : font == 2 ? Component.literal(s) : ClientEvents.vt(s); }
    static int priceOf(int kind) { var a = NetClient.arr(StickerScreen.state, "prices"); return kind < a.size() ? a.get(kind).getAsInt() : NetClient.i(StickerScreen.state, "price", 1); }
    static Item coinOf(int kind) { var a = NetClient.arr(StickerScreen.state, "coins"); return kind < a.size() ? net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(a.get(kind).getAsString())) : Items.DIAMOND; }

    static List<JsonObject> onSale(int kind) {
        List<JsonObject> l = new ArrayList<>();
        for (var e : NetClient.arr(StickerScreen.state, "defs")) if (NetClient.b(e.getAsJsonObject(), "on") && NetClient.i(e.getAsJsonObject(), "kind", 0) == kind) l.add(e.getAsJsonObject());
        return l;
    }
    static boolean sells(int kind) { return kind >= 0 && !onSale(kind).isEmpty(); }

    /** TIENDA: square windows, everything centred. What a window sells goes by in it, right to left; under the mouse each shows its rarity's colour. */
    // ---- TIENDA (0.73): the capsules first and big; under them whatever else the owner has switched on, laid out by how many there are
    static final String[] SHOP_ID = {"parches", "stickers", "colgantes", "notebooks", "cuadros", "cabeza", "torso", "piernas", "pies", "mochilas", "tele", "cofres", "radio"};
    static final String[] SHOP_NAME = {"PARCHES", "STICKERS", "COLGANTES", "NOTEBOOKS", "CUADROS", "CABEZA", "TORSO", "PIERNAS", "PIES", "MOCHILAS", "TELEVISIÓN", "SKINS DE COFRE", "RADIO"};
    static final String[] SHOP_SUB = {"para la mochila", "armas y bloques", "para la mochila", "colores y teclados", "con tu imagen", "gorras", "remeras", "pantalones", "zapatillas", "cinco modelos", "tu pantalla en vivo", "para tus cofres", "suena para todos"};
    static boolean shopEdit;
    static boolean capsOn() { return !"off".equals(NetClient.cfg.get("shop_capsulas")); }
    static boolean shopOn(int i) { return "on".equals(NetClient.cfg.get("shop_" + SHOP_ID[i])); }   // (all off until the owner turns them on: the capsules are the shop now)
    /** There is something of it to sell. */
    static boolean shopHas(int i) { return i < 10 ? (SELL[i] >= 0 ? sells(SELL[i]) : SELL[i] == -2 || SELL[i] == -3) : i != 12 || !Radios.offClient(); }
    static List<Integer> shopShown() { List<Integer> l = new ArrayList<>(); for (int i = 0; i < SHOP_ID.length; i++) if (shopOn(i) && shopHas(i)) l.add(i); return l; }
    boolean owner() { return minecraft.player != null && minecraft.player.hasPermissions(2) && !NetClient.asUser; }
    /** The capsules' cards now: {x, y, how many times their size}, three a page. */
    static float[][] capRects(int n, boolean alone) {
        float k = alone ? (n <= 2 ? 1.9f : 1.4f) : 1.25f, w = 132 * k, gap = 14, total = n * w + (n - 1) * gap, x0 = (VW - total) / 2f, y = alone ? 96 : 60;
        float[][] r = new float[n][];
        for (int i = 0; i < n; i++) r[i] = new float[]{x0 + i * (w + gap), y, k};
        return r;
    }
    /** The other things' squares: up to seven a row, as wide as fit. */
    static int[][] tileRects(int m, boolean caps) {
        int[][] r = new int[m][];
        int rows = (m + 6) / 7, top = caps ? 160 : 70, h = rows > 1 || caps ? 70 : 110;
        for (int row = 0, at = 0; row < rows; row++) {
            int n = Math.min(7, m - at), w = Math.min(caps ? 96 : 120, (568 - (n - 1) * 8) / n), total = n * w + (n - 1) * 8, x0 = (VW - total) / 2;
            for (int k = 0; k < n; k++, at++) r[at] = new int[]{x0 + k * (w + 8), top + row * (h + 8), w, h};
        }
        return r;
    }
    void shopBuild() {
        if (owner()) add(new NButton(16, 318, 130, 14, ClientEvents.vt(shopEdit ? "◀ LISTO" : "QUÉ SE VENDE"), b -> { shopEdit = !shopEdit; rebuildWidgets(); }, shopEdit).accent(YELLOW), 200);
        if (shopEdit && owner()) {   // the owner's switches: one for each thing
            for (int i = -1; i < SHOP_ID.length; i++) {
                int k = i + 1, x = 16 + (k % 2) * 288, y = 66 + (k / 2) * 34, idx = i;
                boolean on = i < 0 ? capsOn() : shopOn(i);
                String key = "shop_" + (i < 0 ? "capsulas" : SHOP_ID[i]);
                add(new Toggle(x, y, 270, (i < 0 ? "CÁPSULAS" : SHOP_NAME[i]) + (i >= 0 && !shopHas(idx) ? "  (nada para vender)" : ""), on, v -> { NetClient.cfg.put(key, v ? "on" : "off"); NetClient.send("adminCfg", Map.of("k", key, "v", v ? "on" : "off")); }), 200 + k * 20);
            }
            return;
        }
        if (capView != 0) {   // PUEDE SALIRTE: one capsule, all it can give
            JsonObject vc = capOf(capView);
            if (vc == null) capView = 0;
            else {
                int id = capView, n = StickerScreen.poolOf(NetClient.i(vc, "groups", 0)).size();
                viewPage = Math.max(0, Math.min(viewPage, (Math.max(1, n) - 1) / 18));
                add(new NButton(16, 300, 90, 16, ClientEvents.vt("◀ TIENDA"), w -> { capView = 0; rebuildWidgets(); }, false), 200);
                add(new NButton(200, 294, 200, 24, ClientEvents.vt("COMPRAR · " + NetClient.i(vc, "price", 10)), w -> NetClient.send("capBuy", Map.of("id", id)), false).primary(0xFF000000 | NetClient.i(vc, "sign", 0xFFFFFF)).icon(Items.DIAMOND).big(1.3f), 240);
                if (n > 18) {
                    add(new NButton(410, 264, 22, 16, ClientEvents.vt("◀"), w -> { viewPage = Math.max(0, viewPage - 1); rebuildWidgets(); }, false), 260);
                    add(new NButton(436, 264, 22, 16, ClientEvents.vt("▶"), w -> { viewPage = Math.min((n - 1) / 18, viewPage + 1); rebuildWidgets(); }, false), 260);
                }
                return;
            }
        }
        List<Integer> shown = shopShown();
        List<JsonObject> cs = capsOn() ? caps() : List.of();
        capPage = Math.max(0, Math.min(capPage, (Math.max(1, cs.size()) - 1) / 3));
        int n = Math.min(3, cs.size() - capPage * 3);
        float[][] cr = n > 0 ? capRects(n, shown.isEmpty()) : new float[0][];
        for (int i = 0; i < n; i++) {
            JsonObject c = cs.get(capPage * 3 + i);
            int id = NetClient.i(c, "id", 0);
            float k = cr[i][2];
            if (shown.isEmpty()) add(new NButton(Math.round(cr[i][0] + 132 * k / 2 - 60), Math.round(cr[i][1] + 60 * k + 20), 120, 14, ClientEvents.vt("VER QUÉ PUEDE SALIR"), w -> { capView = id; viewPage = 0; rebuildWidgets(); }, false), 260 + i * 60);
            add(new NButton(Math.round(cr[i][0] + 44 * k), Math.round(cr[i][1] + 40 * k), Math.round(82 * k), Math.round(14 * k), ClientEvents.vt(String.valueOf(NetClient.i(c, "price", 10))), w -> NetClient.send("capBuy", Map.of("id", id)), false).primary(0xFF000000 | NetClient.i(c, "sign", 0xFFFFFF)).icon(Items.DIAMOND).big(k > 1.5f ? 1.5f : 1.1f), 220 + i * 60);
        }
        if (cs.size() > 3) {
            add(new NButton(16, cr.length > 0 ? Math.round(cr[0][1] + 20) : 100, 22, 22, ClientEvents.vt("◀"), w -> { capPage = Math.max(0, capPage - 1); rebuildWidgets(); }, false), 300);
            add(new NButton(VW - 38, cr.length > 0 ? Math.round(cr[0][1] + 20) : 100, 22, 22, ClientEvents.vt("▶"), w -> { capPage = Math.min((cs.size() - 1) / 3, capPage + 1); rebuildWidgets(); }, false), 300);
        }
        int[][] tr = tileRects(shown.size(), n > 0);
        for (int t = 0; t < shown.size(); t++) {
            int i = shown.get(t), bx = tr[t][0] + 6, by = tr[t][1] + tr[t][3] - 20, bw = tr[t][2] - 12, kind = i < 10 ? SELL[i] : -9;
            NButton b = i == 10 ? new NButton(bx, by, bw, 16, ClientEvents.vt(String.valueOf(Tv.PRICE)), w -> NetClient.send("tvBuy", Map.of()), false).icon(Items.DIAMOND)
                : i == 11 ? new NButton(bx, by, bw, 16, ClientEvents.vt("VER"), w -> minecraft.setScreen(new ChestShop()), false)
                : i == 12 ? new NButton(bx, by, bw, 16, ClientEvents.vt(String.valueOf(Radios.PRICE)), w -> NetClient.send("rdBuy", Map.of()), false).icon(Items.DIAMOND)
                : kind == -3 ? new NButton(bx, by, bw, 16, ClientEvents.vt("VER"), w -> minecraft.setScreen(new BagShop()), false)
                : kind == -2 ? new NButton(bx, by, bw, 16, ClientEvents.vt(String.valueOf(NetClient.i(NetClient.roomState, "price", Rooms.FRAME_PRICE))), w -> NetClient.send("shopBuy", Map.of("item", "foto")), false).icon(Items.DIAMOND)
                : new NButton(bx, by, bw, 16, ClientEvents.vt(String.valueOf(priceOf(kind))), w -> NetClient.send("stBuy", Map.of("kind", kind)), false).icon(coinOf(kind));
            add(b.primary(RED), 320 + t * 30);
        }
    }

    /** 0.73.3: the capsule being looked at in the shop (PUEDE SALIRTE), 0 none; and its page. */
    static int capView, viewPage;
    static JsonObject capOf(int id) { for (JsonObject c : caps()) if (NetClient.i(c, "id", 0) == id) return c; return null; }
    void capShow(GuiGraphics g, JsonObject c, float a, long now) {
        int sign = 0xFF000000 | NetClient.i(c, "sign", 0xFFFFFF), gr = NetClient.i(c, "groups", 0);
        label(g, "PUEDE SALIRTE", 16, 46, 0.9f, alpha(MUTED, a));
        label(g, NetClient.s(c, "name", "").toUpperCase(java.util.Locale.ROOT), 16, 58, 1.8f, alpha(sign, a));
        String ds = NetClient.s(c, "desc", "");
        if (!ds.isEmpty()) label(g, ds, 16, 80, 0.9f, alpha(SOFT, a));
        List<JsonObject> pool = StickerScreen.poolOf(gr);
        pool.sort((p1, p2) -> NetClient.i(p2, "rar", 0) - NetClient.i(p1, "rar", 0));   // the rarest first
        for (int k = 0; k < 18 && viewPage * 18 + k < pool.size(); k++) {
            JsonObject f = pool.get(viewPage * 18 + k);
            int x = 16 + (k % 9) * 49, y = 96 + (k / 9) * 84, rc = StickerScreen.RAR[Math.max(0, Math.min(3, NetClient.i(f, "rar", 0)))];
            boolean hot = mouseX >= x && mouseX < x + 45 && mouseY >= y && mouseY < y + 78;
            g.fill(x, y, x + 45, y + 78, alpha(hot ? 0xFF181818 : 0xFF101010, a));
            g.renderOutline(x, y, 45, 78, alpha(hot ? TEXT : LINE, a));
            g.fill(x, y, x + 45, y + 2, alpha(rc, a));
            float bob = hot ? (float) Math.sin(now / 200.0) * 2 : 0;
            if (a > 0.5f) { if (f.has("t")) StickerScreen.drawPrize(g, NetClient.i(f, "t", 0), NetClient.i(f, "n", 0), x + 22, y + 28 + bob, 38); else StickerScreen.thumb(g, NetClient.s(f, "key", ""), x + 5, Math.round(y + 10 + bob), 35); }
            String nm = NetClient.s(f, "name", "").toUpperCase(java.util.Locale.ROOT);
            float ns = Math.min(0.7f, 41f / Math.max(1, width(nm, 1f)));
            label(g, nm, x + (45 - width(nm, ns)) / 2, y + 54, ns, alpha(hot ? TEXT : SOFT, a));
            String rn = StickerScreen.RAR_NAME[Math.max(0, Math.min(3, NetClient.i(f, "rar", 0)))];
            label(g, rn, x + (45 - width(rn, 0.6f)) / 2, y + 66, 0.6f, alpha(rc, a));
        }
        if (pool.isEmpty()) body(g, "Todavía no tiene nada adentro.", 16, 110, alpha(MUTED, a));
        // at the right: how likely each rarity is
        var odds = NetClient.arr(StickerScreen.state, "odds");
        int tot = 0;
        for (var o : odds) tot += o.getAsInt();
        label(g, "PROBABILIDAD", 470, 96, 0.8f, alpha(MUTED, a));
        for (int r = 0; r < 4; r++) {
            int cnt = StickerScreen.capPoolCount(gr, r);
            String l = StickerScreen.RAR_NAME[r] + (tot > 0 && r < odds.size() ? "  " + pct(odds.get(r).getAsInt() * 100f / tot) + "%" : "");
            g.fill(470, 112 + r * 22, 476, 126 + r * 22, alpha(StickerScreen.RAR[r], a));
            label(g, l, 482, 112 + r * 22, 0.9f, alpha(cnt > 0 ? TEXT : MUTED, a));
            body(g, cnt + (cnt == 1 ? " cosa" : " cosas"), 482, 122 + r * 22, alpha(MUTED, a));
        }
        if (pool.size() > 18) body(g, (viewPage + 1) + " de " + ((pool.size() + 17) / 18), 470, 268, alpha(MUTED, a));
        if (now - StickerScreen.saidAt < 6000 && !StickerScreen.said.isEmpty()) body(g, StickerScreen.said, 410, 300, alpha(StickerScreen.saidOk ? CYAN : Ui.DANGER, a));
    }

    void shop(GuiGraphics g, long now) {
        float a = t(now, 40, 300);
        String have = "TENÉS " + NetClient.i(NetClient.roomPc, "safe", 0);   // (encima y en los cofres: lo que se puede gastar)
        label(g, have, VW - 34 - width(have, 1.2f), 43, 1.2f, alpha(SOFT, a));
        if (a > 0.5f) ClientEvents.icon(g, Items.DIAMOND, VW - 30, 39, 1f);
        if (shopEdit && owner()) {
            label(g, "QUÉ SE VENDE EN LA TIENDA", 16, 46, 1.1f, alpha(TEXT, a));
            body(g, "Prendé o apagá cada cosa: la tienda se acomoda sola.", 230, 48, alpha(MUTED, a));
            return;
        }
        if (capView != 0 && capOf(capView) != null) { capShow(g, capOf(capView), a, now); return; }
        List<Integer> shown = shopShown();
        List<JsonObject> cs = capsOn() ? caps() : List.of();
        int n = Math.min(3, cs.size() - capPage * 3);
        if (n > 0 && shown.isEmpty() && a > 0.5f) {   // (0.73.3) what the capsules give, going by under them: bigger, all of it
            List<JsonObject> all = new ArrayList<>();
            int grp = 0;
            for (JsonObject c : cs) grp |= NetClient.i(c, "groups", 0);
            all.addAll(StickerScreen.poolOf(grp));
            if (!all.isEmpty()) {
                int m = Math.min(40, all.size()), span = Math.max(m * 38, VW);
                float off = (now / 28f) % span;
                g.fill(0, 250, VW, 292, alpha(0xFF0C0C0C, a));
                g.fill(0, 250, VW, 251, alpha(LINE, a)); g.fill(0, 291, VW, 292, alpha(LINE, a));
                for (int rep = 0; rep < 2; rep++) for (int j = 0; j < m; j++) {
                    float ix = j * (span / (float) m) + rep * span - off;
                    if (ix < -34 || ix > VW) continue;
                    JsonObject f = all.get(j);
                    int rc = StickerScreen.RAR[Math.max(0, Math.min(3, NetClient.i(f, "rar", 0)))];
                    g.fill(Math.round(ix) + 2, 287, Math.round(ix) + 30, 289, alpha(rc, a));
                    g.pose().pushPose(); g.pose().translate(ix, 254, 0);
                    if (f.has("t")) StickerScreen.drawPrize(g, NetClient.i(f, "t", 0), NetClient.i(f, "n", 0), 16, 16, 30);
                    else StickerScreen.thumb(g, NetClient.s(f, "key", ""), 2, 1, 28);
                    g.pose().popPose();
                }
            }
        }
        if (n > 0) {
            float[][] cr = capRects(n, shown.isEmpty());
            String tt = "CÁPSULAS";
            float ts = shown.isEmpty() ? 2.2f : 1.1f;
            label(g, tt, (VW - width(tt, ts)) / 2, shown.isEmpty() ? 56 : 46, ts, alpha(TEXT, a));
            if (shown.isEmpty()) { String sub = "Se abren en el momento: sale algo al azar, por rareza, y va a tu inventario."; body(g, sub, (VW - font.width(ClientEvents.mono(sub))) / 2, 80, alpha(MUTED, a)); }
            for (int i = 0; i < n; i++) {
                float k = cr[i][2], ra = t(now, 150 + i * 80, 260);
                float bob = shown.isEmpty() ? (float) Math.sin(now / 700.0 + i * 1.3) * 2 : 0;
                boolean over = mouseX >= cr[i][0] && mouseX < cr[i][0] + 132 * k && mouseY >= cr[i][1] && mouseY < cr[i][1] + 60 * k;
                g.pose().pushPose();
                g.pose().translate(cr[i][0], cr[i][1] + bob, 0);
                g.pose().scale(k, k, 1);
                capCard(g, cs.get(capPage * 3 + i), 0, 0, ra, now, over);
                g.pose().popPose();
                String ds = NetClient.s(cs.get(capPage * 3 + i), "desc", "");   // its line, the owner's
                if (!ds.isEmpty()) { float dsc = Math.min(0.9f, (132 * k) / (float) Math.max(1, width(ds, 1f))); label(g, ds, Math.round(cr[i][0] + (132 * k - width(ds, dsc)) / 2), Math.round(cr[i][1] + 60 * k + 6), dsc, alpha(SOFT, ra)); }
            }
            if (cs.size() > 3) { String pg = (capPage + 1) + " / " + ((cs.size() + 2) / 3); label(g, pg, (VW - width(pg, 0.9f)) / 2, Math.round(cr[0][1] + 60 * cr[0][2] + 6), 0.9f, alpha(MUTED, a)); }
        } else if (shown.isEmpty()) { String e = "LA TIENDA ABRE PRONTO"; label(g, e, (VW - width(e, 1.6f)) / 2, 150, 1.6f, alpha(MUTED, a)); }
        int[][] tr = tileRects(shown.size(), n > 0);
        if (!shown.isEmpty() && n > 0) label(g, "TAMBIÉN", 16, 148, 0.8f, alpha(MUTED, a));
        for (int t = 0; t < shown.size(); t++) {
            int i = shown.get(t), x = tr[t][0], y = tr[t][1], w = tr[t][2], h = tr[t][3];
            float ra = t(now, 260 + t * 50, 260);
            card(g, x, y, w, h, ra);
            g.fill(x, y, x + w, y + 2, alpha(RED, ra));
            float ns = Math.min(1f, (w - 8) / (float) Math.max(1, width(SHOP_NAME[i], 1f)));
            label(g, SHOP_NAME[i], x + (w - width(SHOP_NAME[i], ns)) / 2, y + 6, ns, alpha(TEXT, ra));
            if (ra > 0.5f) {
                int ix = x + w / 2 - 12, iy = y + 18 + (h - 70) / 2;
                List<JsonObject> sale = i < 10 && SELL[i] >= 0 ? onSale(SELL[i]) : List.of();
                if (!sale.isEmpty()) StickerScreen.thumb(g, NetClient.s(sale.get((int) (now / 1500 % sale.size())), "key", ""), ix, iy, 24);   // what it sells, one after the other
                else if (i == 3) fake(g, 1, x + w / 2 - 18, iy - 4, ra);
                else if (i == 9) fake(g, 0, x + w / 2 - 18, iy - 4, ra);
                else if (i != 10) ClientEvents.icon(g, i == 11 ? Items.CHEST : i == 12 ? NetworkMod.RADIO_ITEM.get() : i == 4 ? Items.PAINTING : i == 5 ? Items.LEATHER_HELMET : i == 6 ? Items.LEATHER_CHESTPLATE : i == 7 ? Items.LEATHER_LEGGINGS : Items.LEATHER_BOOTS, ix, iy, 1.5f);
                if (i == 10) {   // the TV: its bars going
                    g.fill(ix - 3, iy, ix + 27, iy + 18, alpha(0xFF0D0D0D, ra));
                    int[] bars = {0xFFF2F2F2, 0xFFFFD23F, 0xFF00E5FF, 0xFF53FC18, 0xFF9B4DFF, 0xFFE11D3A};
                    for (int k = 0; k < 6; k++) { int bx = ix - 1 + (int) ((k * 26 / 6 + now / 120) % 26); g.fill(bx, iy + 2, Math.min(ix + 25, bx + 5), iy + 16, alpha(bars[k], ra * 0.9f)); }
                }
            }
            if (h > 80) { float ss = Math.min(0.8f, (w - 8) / (float) Math.max(1, width(SHOP_SUB[i], 1f))); label(g, SHOP_SUB[i], x + (w - width(SHOP_SUB[i], ss)) / 2, y + h - 34, ss, alpha(SOFT, ra)); }
        }
        if (now - StickerScreen.saidAt < 6000 && !StickerScreen.said.isEmpty()) {   // what the shop answered (no alcanza, inventario lleno...)
            String sd = StickerScreen.said.toUpperCase(java.util.Locale.ROOT);
            float ss = Math.min(0.9f, 420f / Math.max(1, width(sd, 1f)));
            int sx = (VW - Math.round(width(sd, ss))) / 2;
            g.fill(sx - 6, 298, sx + Math.round(width(sd, ss)) + 6, 314, alpha(StickerScreen.saidOk ? CYAN : Ui.DANGER, a));
            label(g, sd, sx, 302, ss, alpha(INK, a));
        }
    }

    // ------------------------------------------------------------------ MAPA

    /** MAPA: the terminals you found (pick your favourite: it comes first in the lift), the network under the world, your house turning, and the two maps. */
    void maps(GuiGraphics g, long now) {
        float a = t(now, 40, 300);
        label(g, "TUS TERMINALES", 16, 50, 1.2f, alpha(TEXT, a));
        JsonArray pcs = NetClient.pcs;
        if (pcs.isEmpty()) { body(g, "Todavía no descubriste ninguna.", 16, 78, alpha(MUTED, a)); body(g, "Salí al exterior y encontrá una.", 16, 90, alpha(MUTED, a)); }
        for (int i = 0; i < Math.min(8, pcs.size()); i++) {
            JsonObject pc = pcs.get(i).getAsJsonObject();
            int ry = 74 + i * 20;
            g.fill(16, ry, 142, ry + 16, alpha(PANEL, a));
            g.fill(16, ry, 18, ry + 16, alpha(NetClient.b(pc, "fav") ? RED : LINE, a));
            label(g, "#" + NetClient.i(pc, "num", 0), 24, ry + 4, 1f, alpha(TEXT, a));
            body(g, NetClient.i(pc, "x", 0) + ", " + NetClient.i(pc, "z", 0), 68, ry + 4, alpha(MUTED, a));
        }
        // the network under the world: every point joined to the start
        int rx = 208, ry = 62, rs = 176, cx = rx + rs / 2, cy = ry + rs / 2;
        label(g, "LA RED BAJO EL MUNDO", rx, 50, 1f, alpha(SOFT, a));
        g.fill(rx, ry, rx + rs, ry + rs, alpha(0xFF0B0B0B, a));
        GenericMap.tint = new float[]{1f, 0.16f, 0.2f};
        GenericMap.draw(g, rx, ry, rs, rs, 30, 40, 180f / rs, 0.85f * a);
        GenericMap.tint = new float[]{1, 1, 1};
        g.fill(rx, ry, rx + rs, ry + rs, alpha(0x88070707, a));
        g.renderOutline(rx, ry, rs, rs, alpha(LINE, a));
        double far = 64;
        for (int i = 0; i < pcs.size(); i++) { JsonObject pc = pcs.get(i).getAsJsonObject(); far = Math.max(far, Math.max(Math.abs(NetClient.i(pc, "x", 0)), Math.abs(NetClient.i(pc, "z", 0))) * 1.15); }
        for (int i = 0; i < pcs.size(); i++) {
            JsonObject pc = pcs.get(i).getAsJsonObject();
            int px = cx + (int) Math.round(NetClient.i(pc, "x", 0) / far * (rs / 2 - 8)), py = cy + (int) Math.round(NetClient.i(pc, "z", 0) / far * (rs / 2 - 8));
            float grow = easeOut((now - openedAt - boot - 300 - i * 150) / 700f), run = ((now + i * 400) % 1600) / 1600f;
            int n = Math.max(2, Math.abs(px - cx) + Math.abs(py - cy));
            for (int q = 0; q < n * grow; q++) {
                float f = q / (float) n, turn = Math.abs(px - cx) / (float) n;
                int lx = f < turn ? cx + Math.round((px - cx) * f / Math.max(0.001f, turn)) : px, ly = f < turn ? cy : cy + Math.round((py - cy) * (f - turn) / Math.max(0.001f, 1 - turn));
                float glow = Math.max(0, 1 - Math.abs(f - run) * 8);
                g.fill(lx, ly, lx + 1, ly + 1, alpha(glow > 0 ? TEXT : RED, a * (0.55f + 0.45f * glow)));
            }
            boolean fav = NetClient.b(pc, "fav");
            g.fill(px - 3, py - 3, px + 4, py + 4, alpha(0xFF000000, a));
            g.fill(px - 2, py - 2, px + 3, py + 3, alpha(fav ? RED : BONE, a));
            label(g, "#" + NetClient.i(pc, "num", 0), px + 6, py - 4, 0.75f, alpha(fav ? RED : BONE, a));
        }
        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, alpha(TEXT, a));
        label(g, "INICIO", cx + 6, cy - 4, 0.75f, alpha(TEXT, a));
        // your house, turning
        int hx = 400, hy = 62;
        label(g, "TU CASA", hx, 50, 1f, alpha(SOFT, a));
        g.fill(hx, hy, hx + 184, hy + 150, alpha(0xFF0B0B0B, a));
        g.renderOutline(hx, hy, 184, 150, alpha(LINE, a));
        if (owned()) {
            if (a > 0.6f) iso(g, hx + 92, hy + 96, 150, now);
            int lots = NetClient.i(me(), "lots", 1);
            label(g, lots + (lots == 1 ? " LOTE" : " LOTES") + "  ·  " + NetClient.i(me(), "size", 0) + " BLOQUES", hx, hy + 158, 1.2f, alpha(TEXT, a));
            body(g, NetClient.i(NetClient.roomPc, "stored", 0) + " objetos en tus cofres", hx, hy + 176, alpha(SOFT, a));
        } else {
            label(g, "SIN CASA", hx + 92 - width("SIN CASA", 1.6f) / 2, hy + 60, 1.6f, alpha(RED, a));
            body(g, "La parcela está en la TIENDA.", hx + 14, hy + 84, alpha(MUTED, a));
        }
    }

    static String modelOf = "";
    int[] miniMap;
    static int[] model = new int[0];
    static net.minecraft.world.level.block.state.BlockState[] palette = new net.minecraft.world.level.block.state.BlockState[0];
    static int modelTop;

    /** Your home lot, block by block, as the server sent it. */
    static void model() {
        JsonObject h = NetClient.roomPc != null && NetClient.roomPc.has("house") && NetClient.roomPc.get("house").isJsonObject() ? NetClient.roomPc.getAsJsonObject("house") : new JsonObject();
        String blocks = NetClient.s(h, "blocks", "");
        if (blocks.equals(modelOf)) return;
        modelOf = blocks;
        JsonArray pa = NetClient.arr(h, "palette");
        palette = new net.minecraft.world.level.block.state.BlockState[pa.size()];
        for (int i = 0; i < pa.size(); i++) palette[i] = net.minecraft.world.level.block.Block.stateById(pa.get(i).getAsInt());
        model = new int[blocks.length() / 5 * 2];
        for (int i = 0; i + 5 <= blocks.length(); i += 5) { model[i / 5 * 2] = Integer.parseInt(blocks.substring(i, i + 3), 36); model[i / 5 * 2 + 1] = Math.min(Math.max(0, palette.length - 1), Integer.parseInt(blocks.substring(i + 3, i + 5), 36)); }
        modelTop = NetClient.i(h, "top", 0);
    }

    /** Your other lots' models (after the home's), as INICIO turns through them. */
    static final java.util.List<Object[]> MORE = new java.util.ArrayList<>();
    static JsonObject moreOf;
    static int lotsShown() {
        JsonObject h = NetClient.roomPc != null && NetClient.roomPc.has("house") && NetClient.roomPc.get("house").isJsonObject() ? NetClient.roomPc.getAsJsonObject("house") : null;
        if (h != moreOf) {
            moreOf = h; MORE.clear();
            if (h != null) for (var e : NetClient.arr(h, "more")) {
                JsonObject m = e.getAsJsonObject(); String blocks = NetClient.s(m, "blocks", ""); JsonArray pa = NetClient.arr(m, "palette");
                var pal = new net.minecraft.world.level.block.state.BlockState[pa.size()];
                for (int i = 0; i < pa.size(); i++) pal[i] = net.minecraft.world.level.block.Block.stateById(pa.get(i).getAsInt());
                int[] md = new int[blocks.length() / 5 * 2];
                for (int i = 0; i + 5 <= blocks.length(); i += 5) { md[i / 5 * 2] = Integer.parseInt(blocks.substring(i, i + 3), 36); md[i / 5 * 2 + 1] = Math.min(Math.max(0, pal.length - 1), Integer.parseInt(blocks.substring(i + 3, i + 5), 36)); }
                MORE.add(new Object[]{md, pal, NetClient.i(m, "top", 0)});
            }
        }
        return 1 + MORE.size();
    }

    /** The house as a little model seen from above at an angle, turning slowly. which: 0 the home lot, 1.. the others. */
    void iso(GuiGraphics g, int cx, int cy, float size, long now) { iso(g, cx, cy, size, now, 0); }
    void iso(GuiGraphics g, int cx, int cy, float size, long now, int which) {
        model();
        int[] model = RoomScreen.model; var palette = RoomScreen.palette; int modelTop = RoomScreen.modelTop;
        if (which > 0 && which - 1 < MORE.size()) { Object[] o = MORE.get(which - 1); model = (int[]) o[0]; palette = (net.minecraft.world.level.block.state.BlockState[]) o[1]; modelTop = (Integer) o[2]; }
        if (model.length == 0 || palette.length == 0) return;
        float s = size / (24f + modelTop * 0.5f);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 250);
        pose.scale(s, -s, s);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(28));
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees((now % 18000) / 18000f * 360));
        pose.translate(-8, -modelTop / 2f, -8);
        var blocks = minecraft.getBlockRenderer();
        for (int i = 0; i < model.length; i += 2) {
            int pos = model[i];
            pose.pushPose();
            pose.translate(pos & 15, pos >> 8, pos >> 4 & 15);
            blocks.renderSingleBlock(palette[model[i + 1]], pose, g.bufferSource(), 0xF000F0, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        g.flush();
        pose.popPose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (entry && key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) { minecraft.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(this, minecraft.options)); return true; }   // the options, and back here (the way out is the SALIR link)
        if (!entry && ClientEvents.MENU.matches(key, scan)) { onClose(); return true; }   // N opens and closes the PC; the menu is on ESC
        if (!entry && ClientEvents.MAP.matches(key, scan)) { minecraft.setScreen(new CityMapScreen()); return true; }
        return super.keyPressed(key, scan, mods);
    }

    /** The shop or the house changed while open: rebuild the buttons. */
    int lastState;

    @Override
    public void tick() {
        super.tick();
        if (hum++ % 70 == 0) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.BEACON_AMBIENT, 0.55f, 0.22f));   // the machine is on
        int h = StickerScreen.stamp * 131 + NetClient.roomState.hashCode() * 31 + NetClient.i(me(), "size", 0) * 7 + NetClient.i(me(), "next", 0) * 13 + (owned() ? 3 : 0) + 1 + NetClient.pcs.hashCode() + RadioClient.stamp * 17;
        if (lastState != 0 && h != lastState) rebuildWidgets();
        lastState = h;
    }
}
