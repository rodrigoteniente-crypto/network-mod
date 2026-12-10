package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * TVS EN VIVO: who is showing their screen now — their title, for how long, how many are near — with them turning in 3D,
 * their numbers and their house with the TV in it. The picture itself only for the staff, who also choose its pictures a
 * second (and the next transmissions').
 */
final class TvLiveScreen extends DeckScreen {
    /** The one looked at (their uuid), and whose house HouseView holds. */
    static String sel = "", houseOf = "";
    /** OP · AJUSTES: the staff's settings instead of the one looked at. */
    static boolean ajustes;
    static final String[] CFG_NAME = {"", "DISTANCIA DEL SONIDO (BLOQUES)", "DISTANCIA DE LA IMAGEN (BLOQUES)", "TRANSMISIONES A LA VEZ", "TELES POR TRANSMISIÓN"};
    static final int[] CFG_STEP = {0, 4, 8, 1, 1};
    final long openedAt = Util.getMillis();
    String asked = "";

    TvLiveScreen() { super(Component.literal("TVS EN VIVO")); NetClient.send("tvLiveGet", null); }
    @Override int tabIndex() { return RoomScreen.TELE; }

    static boolean staff() { var p = net.minecraft.client.Minecraft.getInstance().player; return p != null && p.hasPermissions(2); }

    /** The one looked at: the one chosen while it is still on, else the first. */
    static JsonObject cur() {
        for (JsonObject o : TvClient.live) if (NetClient.s(o, "u", "").equals(sel)) return o;
        sel = TvClient.live.isEmpty() ? "" : NetClient.s(TvClient.live.get(0), "u", "");
        return TvClient.live.isEmpty() ? null : TvClient.live.get(0);
    }

    /** Their house, from the server: into HouseView, marked as someone else's. */
    static void house(JsonObject o) {
        if (!NetClient.s(o, "who", "").equals(sel)) return;
        HouseView.onData(o);
        HouseView.foreign = true;
        houseOf = sel;
    }

    static BlockPos at(JsonObject o) { return new BlockPos(NetClient.i(o, "x", 0), NetClient.i(o, "y", 0), NetClient.i(o, "z", 0)); }
    static String ago(JsonObject o) {
        long s = NetClient.i(o, "ago", 0) + (Util.getMillis() - (o.has("got") ? o.get("got").getAsLong() : Util.getMillis())) / 1000;
        return s < 60 ? "HACE " + s + " S" : s < 3600 ? "HACE " + s / 60 + " MIN" : "HACE " + s / 3600 + " H " + s % 3600 / 60 + " MIN";
    }

    /** Asked once per one looked at: their house, and (staff) their picture. */
    void follow() {
        JsonObject o = cur();
        String u = o == null ? "" : sel;
        if (u.equals(asked)) return;
        asked = u;
        if (u.isEmpty()) { if (staff()) NetClient.send("tvUnwatch", null); return; }
        NetClient.send("tvHouse", Map.of("who", u));
        if (staff()) NetClient.send("tvWatch", Map.of("who", u));
    }

    @Override
    void build() {
        tabs(tabIndex());
        follow();
        List<JsonObject> l = TvClient.live;
        for (int k = 0; k < Math.min(5, l.size()); k++) {   // the list: a card each (clicked: looked at)
            String u = NetClient.s(l.get(k), "u", "");
            addRenderableWidget(new NButton(16, 74 + k * 42, 180, 38, Component.empty(), b -> { sel = u; HouseView.selected = -1; rebuildWidgets(); }, false) {
                @Override protected void renderWidget(GuiGraphics g, int mx, int my, float pt) { }   // (drawn with the page: drawUi)
            });
        }
        if (staff()) addRenderableWidget(new NButton(470, 44, 114, 14, ClientEvents.vt("OP · AJUSTES"), b -> { ajustes = !ajustes; rebuildWidgets(); }, ajustes).accent(YELLOW));
        if (staff() && ajustes) for (int k = 1; k < Tv.CFG_KEY.length; k++) {   // each setting: − and +
            int kk = k, y = 84 + (k - 1) * 30;
            addRenderableWidget(new NButton(470, y, 24, 16, ClientEvents.vt("−"), b -> NetClient.send("tvCfg", Map.of("k", kk, "v", TvClient.cfg[kk] - CFG_STEP[kk])), false));
            addRenderableWidget(new NButton(560, y, 24, 16, ClientEvents.vt("+"), b -> NetClient.send("tvCfg", Map.of("k", kk, "v", TvClient.cfg[kk] + CFG_STEP[kk])), false));
        }
        JsonObject o = staff() && ajustes ? null : cur();
        if (o != null) {
            String n = NetClient.s(o, "n", "?"), d = NetClient.s(o, "d", WorldMap.CITY);
            int x = NetClient.i(o, "x", 0), z = NetClient.i(o, "z", 0);
            boolean own = minecraft.player != null && minecraft.player.getUUID().toString().equals(sel), cut = own || staff();
            addRenderableWidget(new NButton(452, 284, cut ? 64 : 132, 16, ClientEvents.vt(cut ? "MARCAR" : "MARCAR PARA IR"), b -> { WorldMap.addMark(d, x, z, RED, "TELE DE " + n.toUpperCase()); said = "MARCADO EN EL MAPA"; saidAt = Util.getMillis(); }, false).primary(RED));
            if (cut) addRenderableWidget(new NButton(520, 284, 64, 16, ClientEvents.vt(own ? "CORTAR" : "OP · CORTAR"), b -> { NetClient.send("tvCut", Map.of("who", sel)); said = own ? "CORTASTE TU TRANSMISIÓN" : "TRANSMISIÓN CORTADA"; saidAt = Util.getMillis(); }, false));   // off from here: yours, or (staff) anyone's
            if (staff()) {   // (0.69) this one on the cinema's screen, or off it
                boolean inCine = NetClient.b(o, "cine");
                addRenderableWidget(new NButton(352, 178, 88, 14, ClientEvents.vt(inCine ? "SACAR DEL CINE" : "OP · AL CINE"), b -> { NetClient.send("tvCine", Map.of("who", sel)); said = inCine ? "SALIÓ DEL CINE" : "AHORA SE VE EN EL CINE"; saidAt = Util.getMillis(); }, inCine).accent(YELLOW));
            }
            if (staff()) for (int i = 0; i < Tv.FPS.length; i++) {   // this one's pictures a second
                int f = Tv.FPS[i];
                addRenderableWidget(new NButton(452 + i * 22, 318, 20, 14, ClientEvents.vt(String.valueOf(f)), b -> NetClient.send("tvFps", Map.of("who", sel, "f", f)), NetClient.i(o, "f", 24) == f).accent(RED));
            }
        }
        if (staff()) for (int i = 0; i < Tv.FPS.length; i++) {   // and what the next ones start with
            int f = Tv.FPS[i];
            addRenderableWidget(new NButton(16 + i * 30, 318, 28, 14, ClientEvents.vt(String.valueOf(f)), b -> NetClient.send("tvFpsDef", Map.of("f", f)), TvClient.fpsDef == f).accent(YELLOW));
        }
    }

    String said = "";
    long saidAt;
    int seen = -1;

    @Override
    boolean down(double mx, double my, int b) {
        if (super.down(mx, my, b)) return true;
        return b == 0 && HouseView.has() && HouseView.foreign && HouseView.down(mx, my);
    }
    @Override
    boolean up(double mx, double my, int b) { HouseView.up(); return super.up(mx, my, b); }
    @Override
    boolean dragged(double mx, double my, int b, double dx, double dy) {
        if (HouseView.dragging) { HouseView.drag(dx, dy); return true; }
        return super.dragged(mx, my, b, dx, dy);
    }
    @Override
    boolean wheeled(double mx, double my, double sx, double sy) {
        if (HouseView.foreign && HouseView.wheel(mx, my, sy)) return true;
        return super.wheeled(mx, my, sx, sy);
    }

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float a = easeOut((now - openedAt) / 300f);
        g.fill(0, 0, VW, VH, 0xFF070707);
        header(g, 1);
        List<JsonObject> l = TvClient.live;
        String[] cineNow = Halls.cinema();
        int sig = l.size() * 31 + sel.hashCode() + (l.isEmpty() ? 0 : NetClient.i(cur(), "f", 0)) + TvClient.fpsDef * 7 + java.util.Arrays.hashCode(TvClient.cfg) + (cineNow == null ? 0 : cineNow[0].hashCode() * 13);
        if (sig != seen) { seen = sig; rebuildWidgets(); }   // someone went on or off, or the numbers changed: the buttons follow
        label(g, "TVS EN VIVO", 16, 44, 1.6f, alpha(TEXT, a));
        label(g, l.size() + (l.size() == 1 ? " TRANSMITIENDO" : " TRANSMITIENDO"), 16 + width("TVS EN VIVO", 1.6f) + 10, 50, 0.9f, alpha(l.isEmpty() ? MUTED : RED, a));
        if (staff()) {
            label(g, "OP · PRÓXIMAS TRANSMISIONES · CUADROS POR SEGUNDO", 16, 306, 0.7f, alpha(MUTED, a));
            if (!l.isEmpty()) label(g, "OP · ESTA · CUADROS POR SEGUNDO", 452, 306, 0.7f, alpha(MUTED, a));
        }
        if (staff() && ajustes) {   // the settings, on the right
            g.fill(204, 60, 584, 330, alpha(0xFF0C0C0C, a));
            g.renderOutline(204, 60, 380, 270, alpha(YELLOW, a));
            label(g, "OP · AJUSTES DE LAS TELES", 214, 66, 1f, alpha(YELLOW, a));
            for (int k = 1; k < Tv.CFG_KEY.length; k++) {
                int y = 84 + (k - 1) * 30;
                label(g, CFG_NAME[k], 214, y + 4, 0.8f, alpha(TEXT, a));
                String v = String.valueOf(TvClient.cfg[k]);
                label(g, v, 527 - width(v, 1.2f) / 2, y + 3, 1.2f, alpha(TEXT, a));
            }
            body(g, "El sonido y la imagen: para las que se prendan desde ahora", 214, 210, alpha(MUTED, a));
            body(g, "(el sonido cambia también en las que están en vivo).", 214, 222, alpha(MUTED, a));
            body(g, "Cada uno muestra lo suyo en sus teles cercanas (64 bloques).", 214, 240, alpha(MUTED, a));
        }
        if (l.isEmpty()) {
            body(g, "Nadie está transmitiendo ahora.", 16, 82, alpha(MUTED, a));
            body(g, "Cuando alguien prenda su tele, aparece acá.", 16, 94, alpha(MUTED, a));
            return;
        }
        for (int k = 0; k < Math.min(5, l.size()); k++) {   // the cards
            JsonObject o = l.get(k);
            int y = 74 + k * 42;
            boolean on = NetClient.s(o, "u", "").equals(sel), over = mx >= 16 && mx < 196 && my >= y && my < y + 38;
            g.fill(16, y, 196, y + 38, alpha(on ? 0xFF1A0C0F : over ? 0xFF141414 : 0xFF0E0E0E, a));
            g.renderOutline(16, y, 180, 38, alpha(on ? RED : over ? TEXT : LINE, a));
            face(g, NetClient.s(o, "u", ""), 22, y + 6, 14);
            label(g, NetClient.s(o, "n", "?").toUpperCase(), 42, y + 6, 1f, alpha(TEXT, a));
            String t = NetClient.s(o, "t", "");
            body(g, t.isEmpty() ? "sin título" : t.length() > 30 ? t.substring(0, 29) + "…" : t, 42, y + 16, alpha(t.isEmpty() ? MUTED : SOFT, a));
            if (now / 600 % 2 == 0) g.fill(22, y + 29, 26, y + 33, alpha(RED, a));
            label(g, NetClient.i(o, "near", 0) + " CERCA · " + ago(o) + (staff() ? " · " + NetClient.i(o, "f", 24) + " FPS" : ""), 30, y + 28, 0.7f, alpha(MUTED, a));
        }
        JsonObject o = cur();
        if (o == null || staff() && ajustes) return;
        // the middle: (staff) the picture as it comes, and the house with the TV in it
        int hy = 60, hh = 264;
        if (staff()) {
            TvClient.Scr s = TvClient.screen(at(o));
            g.fill(204, 60, 444, 195, alpha(0xFF040404, a));
            g.renderOutline(204, 60, 240, 135, alpha(RED, a));
            if (s != null) g.blit(s.rl, 205, 61, 238, 133, 0, 0, s.w, s.h, s.w, s.h);
            else body(g, "Conectando con la imagen…", 214, 124, alpha(MUTED, a));
            label(g, "OP · ● EN VIVO · SOLO LO VES VOS", 210, 64, 0.7f, alpha(RED, a));
            hy = 200; hh = 124;
        }
        if (houseOf.equals(sel)) HouseView.draw(g, 204, hy, 240, hh, mx, my, a, now);
        else { g.fill(204, hy, 444, hy + hh, alpha(0xFF090909, a)); body(g, "Buscando su casa…", 214, hy + hh / 2 - 4, alpha(MUTED, a)); }
        // the right: them, turning; their title and numbers
        g.fill(452, 60, 584, 172, alpha(0xFF0C0C0C, a));
        g.renderOutline(452, 60, 132, 112, alpha(LINE, a));
        var who = avatar(o);
        if (who != null && a > 0.5f) {
            g.flush();
            try { net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g, 518, 162, 46, new Vector3f(), new Quaternionf().rotateZ((float) Math.PI).rotateY(now / 1400f), null, who); }
            catch (Exception ignored) { }
        }
        label(g, NetClient.s(o, "n", "?").toUpperCase(), 452, 178, 1.2f, alpha(TEXT, a));
        String t = NetClient.s(o, "t", "");
        body(g, t.isEmpty() ? "Sin título." : t.length() > 24 ? t.substring(0, 23) + "…" : t, 452, 192, alpha(t.isEmpty() ? MUTED : YELLOW, a));
        String clan = NetClient.s(o, "clan", "");
        String[][] st = {{"EXPERIENCIA", String.valueOf(NetClient.i(o, "exp", 0))}, {"DIAMANTES", String.valueOf(NetClient.i(o, "dia", 0))}, {"MUERTES", String.valueOf(NetClient.i(o, "deaths", 0))},
            {"CASA", NetClient.i(o, "lvl", 0) == 0 ? "—" : "NIVEL " + NetClient.i(o, "lvl", 0) + " · " + NetClient.i(o, "size", 0)}, {"LOTES", String.valueOf(NetClient.i(o, "lots", 0))}, {"CLAN", clan.isEmpty() ? "—" : clan.toUpperCase()},
            {"CERCA", NetClient.i(o, "near", 0) + (NetClient.i(o, "near", 0) == 1 ? " PERSONA" : " PERSONAS")}};
        for (int i = 0; i < st.length; i++) {
            int y = 206 + i * 11;
            label(g, st[i][0], 452, y, 0.7f, alpha(MUTED, a));
            label(g, st[i][1], 584 - width(st[i][1], 0.8f), y, 0.8f, alpha(TEXT, a));
        }
        if (now - saidAt < 3000) label(g, said, 452, 274, 0.7f, alpha(CYAN, a));
    }

    /** Them as the game draws a player: the one in your world if they are near, else one made for the picture (with their skin). */
    static net.minecraft.client.player.RemotePlayer fake;
    net.minecraft.world.entity.LivingEntity avatar(JsonObject o) {
        if (minecraft.level == null) return null;
        try {
            UUID u = UUID.fromString(NetClient.s(o, "u", ""));
            var p = minecraft.level.getPlayerByUUID(u);
            if (p != null) return p;
            if (fake == null || !fake.getUUID().equals(u) || fake.level() != minecraft.level) fake = new net.minecraft.client.player.RemotePlayer(minecraft.level, new com.mojang.authlib.GameProfile(u, NetClient.s(o, "n", "?")));
            return fake;
        } catch (Exception e) { return null; }
    }

    void face(GuiGraphics g, String uuid, int x, int y, int size) {
        try {
            UUID u = UUID.fromString(uuid);
            var info = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(u);
            var skin = info != null ? info.getSkin() : net.minecraft.client.resources.DefaultPlayerSkin.get(u);
            net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, skin, x, y, size);
        } catch (Exception e) { g.fill(x, y, x + size, y + size, 0xFF2A2A2A); }
    }

    @Override
    public void removed() {
        super.removed();
        if (staff()) NetClient.send("tvUnwatch", null);
        HouseView.dragging = false;
    }
}
