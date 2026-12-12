package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * CLAN (0.73), a page of its own. Without one: what a clan is in three squares, a name, a colour, FUNDAR; and who
 * invited you. With one: its name in its colour, who is in it (and where each is), its places and what is saved towards
 * more, the parcel all of you share with its guests, and your friends to call in. Everything it does was already there.
 */
final class ClanScreen extends DeckScreen {
    final long openedAt = Util.getMillis();
    EditBox box;
    static String typed = "";
    static int invAt, guestAt;
    long leaveAt;
    int seen;
    boolean had = NetClient.obj(NetClient.social, "clan") != null;

    ClanScreen() { super(Component.literal("CLAN")); }
    @Override int tabIndex() { return RoomScreen.CLAN; }

    JsonObject clan() { return NetClient.obj(NetClient.social, "clan"); }
    String meId() { return minecraft.player.getUUID().toString(); }
    static final int LX = 16, LW = 280, RX = 308, RW = 276;

    /** Your friends who are not in the clan, the ones online first. */
    List<JsonObject> friends(Set<String> out) {
        List<JsonObject> l = new ArrayList<>();
        for (var e : NetClient.arr(NetClient.social, "friends")) { JsonObject o = e.getAsJsonObject(); if (!out.contains(NetClient.s(o, "name", "").toLowerCase())) l.add(o); }
        l.sort((a, b) -> Boolean.compare(NetClient.b(b, "online"), NetClient.b(a, "online")));
        return l;
    }

    @Override
    void build() {
        tabs(tabIndex());
        JsonObject c = clan();
        if (c == null) {
            box = addRenderableWidget(new EditBox(font, 170, 196, 260, 18, Component.literal("clan")));
            box.setHint(ClientEvents.mono("Nombre del clan").withColor(MUTED));
            box.setMaxLength(14); box.setValue(typed); box.setResponder(v -> typed = v);
            for (int i = 0; i < Social.CLAN_COLORS.length; i++) { int v = i; addRenderableWidget(new NButton(170 + i * 33, 222, 29, 16, Component.literal(""), b -> { MenuScreen.clanColor = v; rebuildWidgets(); }, MenuScreen.clanColor == i).primary(0xFF000000 | Social.CLAN_COLORS[i])); }
            addRenderableWidget(new NButton(170, 246, 260, 26, ClientEvents.vt("FUNDAR CLAN"), b -> { if (!typed.isBlank()) NetClient.send("clanCreate", Map.of("name", typed.trim(), "color", MenuScreen.clanColor)); }, false).primary(0xFF000000 | Social.CLAN_COLORS[MenuScreen.clanColor]).big(1.4f));
            int y = 284;
            for (var e : NetClient.arr(NetClient.social, "invites")) {
                if (y > 310) break;
                JsonObject o = e.getAsJsonObject();
                String id = NetClient.s(o, "id", "");
                addRenderableWidget(new NButton(170, y, 260, 16, ClientEvents.vt("TE INVITARON: UNIRSE A " + NetClient.s(o, "name", "?").toUpperCase()), b -> NetClient.send("clanJoin", Map.of("id", id)), false).accent(YELLOW));
                y += 20;
            }
            return;
        }
        boolean owner = NetClient.s(c, "owner", "").equals(meId());
        int y = 92;
        Set<String> in = new HashSet<>();
        for (var e : NetClient.arr(c, "members")) {
            JsonObject o = e.getAsJsonObject();
            String u = NetClient.s(o, "uuid", "");
            in.add(NetClient.s(o, "name", "").toLowerCase());
            if (y > 250) continue;
            if (!u.equals(meId())) {
                NButton loc = addRenderableWidget(new NButton(LX + LW - (owner ? 126 : 76), y + 3, 72, 14, ClientEvents.vt("UBICACIÓN"), b -> NetClient.send("sendLoc", Map.of("uuid", u)), false));
                loc.active = NetClient.b(o, "online");
                if (owner) addRenderableWidget(new NButton(LX + LW - 50, y + 3, 46, 14, ClientEvents.vt("SACAR"), b -> NetClient.send("clanKick", Map.of("uuid", u)), false).accent(RED));
            }
            y += 22;
        }
        boolean sure = Util.getMillis() - leaveAt < 4000;
        NButton leave = new NButton(LX, 304, 150, 16, ClientEvents.vt(sure ? "¿SEGURO? TOCÁ DE NUEVO" : "SALIR DEL CLAN"), b -> { if (Util.getMillis() - leaveAt < 4000) NetClient.send("clanLeave", null); else leaveAt = Util.getMillis(); rebuildWidgets(); }, false);
        addRenderableWidget(sure ? leave.primary(RED) : leave.accent(RED));
        addRenderableWidget(new NButton(LX + 154, 304, LW - 154, 16, ClientEvents.vt("CHAT DEL CLAN"), b -> minecraft.setScreen(new ChatScreen("c:" + NetClient.s(c, "id", ""))), false).primary(RED));   // (0.74) there by itself, with the clan
        // right: places, the parcel, friends
        addRenderableWidget(new NButton(RX + 8, 124, 128, 16, ClientEvents.vt("APORTAR 10"), b -> NetClient.send("clanFund", Map.of("n", 10)), false).icon(net.minecraft.world.item.Items.DIAMOND));
        addRenderableWidget(new NButton(RX + 140, 124, 128, 16, ClientEvents.vt("APORTAR 1"), b -> NetClient.send("clanFund", Map.of("n", 1)), false).icon(net.minecraft.world.item.Items.DIAMOND));
        var ch = NetClient.obj(NetClient.me, "clanHome");
        if (ch == null) addRenderableWidget(new NButton(RX + 8, 184, RW - 16, 20, ClientEvents.vt("COMPRAR LA PARCELA DEL CLAN"), b -> { CityMapScreen.forClan = true; minecraft.setScreen(new CityMapScreen()); }, false).primary(YELLOW));
        else {
            if (NetClient.i(ch, "next", 0) > 0) addRenderableWidget(new NButton(RX + RW - 128, 166, 120, 14, ClientEvents.vt("MEJORAR · " + NetClient.i(ch, "next", 0)), b -> NetClient.send("houseUp", Map.of("clan", true)), false).primary(YELLOW).icon(net.minecraft.world.item.Items.DIAMOND));
            Set<String> gin = new HashSet<>(in);
            int gx = RX + 8, n = 0;
            for (var e : NetClient.arr(c, "guests")) {   // its guests: a touch takes one out
                String nm = e.getAsString();
                gin.add(nm.toLowerCase());
                int w = Math.min(86, font.width(ClientEvents.vt(nm.toUpperCase() + "  X")) + 12);
                if (n++ >= 3 || gx + w > RX + RW - 8) continue;
                addRenderableWidget(new NButton(gx, 198, w, 14, ClientEvents.vt(nm.toUpperCase() + "  X"), b -> NetClient.send("clanUnguest", Map.of("name", nm)), true));
                gx += w + 4;
            }
            List<String> near = new ArrayList<>();
            if (minecraft.getConnection() != null) for (var info : minecraft.getConnection().getOnlinePlayers()) { String nm = info.getProfile().getName(); if (!gin.contains(nm.toLowerCase())) near.add(nm); }
            guestAt = Math.max(0, Math.min(guestAt, Math.max(0, near.size() - 3)));
            for (int k = 0; k < 3 && guestAt + k < near.size(); k++) { String nm = near.get(guestAt + k); addRenderableWidget(new NButton(RX + 8 + k * 80, 216, 76, 14, ClientEvents.vt("+ " + nm.toUpperCase()), b -> NetClient.send("clanGuest", Map.of("name", nm)), false)); }
            if (near.size() > 3) addRenderableWidget(new NButton(RX + RW - 26, 216, 18, 14, ClientEvents.vt("▶"), b -> { guestAt = guestAt + 3 >= near.size() ? 0 : guestAt + 3; rebuildWidgets(); }, false));
        }
        List<JsonObject> fr = friends(in);
        invAt = Math.max(0, Math.min(invAt, Math.max(0, fr.size() - 6)));
        for (int n = 0; n < 6 && invAt + n < fr.size(); n++) {
            JsonObject o = fr.get(invAt + n);
            String nm = NetClient.s(o, "name", "?"), u = NetClient.s(o, "uuid", "");
            addRenderableWidget(new NButton(RX + 8 + (n % 3) * 80, 264 + (n / 3) * 18, 76, 14, ClientEvents.vt("+ " + nm.toUpperCase()), b -> NetClient.send("clanInvite", Map.of("name", nm, "uuid", u)), false).accent(NetClient.b(o, "online") ? GREEN : LINE));
        }
        if (fr.size() > 6) addRenderableWidget(new NButton(RX + RW - 26, 264, 18, 14, ClientEvents.vt("▶"), b -> { invAt = invAt + 6 >= fr.size() ? 0 : invAt + 6; rebuildWidgets(); }, false));
    }

    void panel(GuiGraphics g, int x, int y, int w, int h, String name, int col, float a) {
        card(g, x, y, w, h, a);
        g.fill(x, y, x + w, y + 2, alpha(col, a));
        label(g, name, x + 8, y + 7, 0.9f, alpha(MUTED, a));
    }

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float a = easeOut((now - openedAt) / 300f);
        g.fill(0, 0, VW, VH, 0xFF070707);
        header(g, 1);
        int h = NetClient.social.hashCode();
        JsonObject c = clan();
        if (h != seen || (c != null) != had) { boolean first = seen == 0, turned = (c != null) != had; seen = h; had = c != null; if (turned || !first && !(getFocused() instanceof EditBox)) rebuildWidgets(); }   // (in or out of a clan: the page is another one, whatever you were typing)
        if (c == null) {
            String t1 = "ARMÁ TU CLAN";
            label(g, t1, (VW - width(t1, 2.4f)) / 2, 52, 2.4f, alpha(TEXT, a));
            String[][] why = {{"UNA PARCELA", "PARA TODOS", "la compra uno y es de", "todos: construyen juntos"}, {"UN MAPA", "COMPARTIDO", "marcas, dibujos e", "imágenes, los ven todos"}, {"SIEMPRE", "UBICADOS", "cada uno ve dónde", "están los demás"}};
            for (int i = 0; i < 3; i++) {
                int x = 60 + i * 164, y = 84;
                float ra = easeOut((now - openedAt - 100 - i * 80) / 300f) * a;
                card(g, x, y, 152, 78, ra);
                g.fill(x, y, x + 152, y + 2, alpha(0xFF000000 | Social.CLAN_COLORS[(MenuScreen.clanColor + i) % Social.CLAN_COLORS.length], ra));
                label(g, why[i][0], x + 10, y + 10, 1.2f, alpha(TEXT, ra)); label(g, why[i][1], x + 10, y + 24, 1.2f, alpha(TEXT, ra));
                body(g, why[i][2], x + 10, y + 46, alpha(MUTED, ra)); body(g, why[i][3], x + 10, y + 57, alpha(MUTED, ra));
            }
            label(g, "1 · EL NOMBRE Y EL COLOR", 170, 182, 0.8f, alpha(MUTED, a));
            g.renderOutline(170 + MenuScreen.clanColor * 33 - 2, 220, 33, 20, alpha(TEXT, a));
            body(g, "Hasta 5 personas para empezar.", 170, 322, alpha(MUTED, a));
            return;
        }
        int col = 0xFF000000 | NetClient.i(c, "color", 0xF4F4F2), n = NetClient.arr(c, "members").size(), cap = NetClient.i(c, "cap", 5), pool = NetClient.i(c, "pool", 0), grow = Math.max(1, NetClient.i(c, "grow", 100));
        // its name, in its colour, right across
        g.fill(LX, 46, VW - 16, 74, alpha(0xFF101010, a));
        g.fill(LX, 46, LX + 6, 74, alpha(col, a));
        String nm = NetClient.s(c, "name", "CLAN").toUpperCase();
        label(g, nm, LX + 16, 51, 2.2f, alpha(col, a));
        String cnt = n + " DE " + cap + " MIEMBROS";
        label(g, cnt, VW - 26 - width(cnt, 1f), 56, 1f, alpha(SOFT, a));
        // left: who is in it
        panel(g, LX, 78, LW, 220, "MIEMBROS", col, a);
        int y = 92;
        String owner = NetClient.s(c, "owner", "");
        for (var e : NetClient.arr(c, "members")) {
            if (y > 250) { body(g, "y " + (n - 8) + " más", LX + 8, y + 4, alpha(MUTED, a)); break; }
            JsonObject o = e.getAsJsonObject();
            String u = NetClient.s(o, "uuid", "");
            boolean on = NetClient.b(o, "online");
            if (!u.isEmpty()) net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, MapData.skin(u), LX + 8, y + 1, 18);
            g.fill(LX + 22, y + 15, LX + 27, y + 20, on ? GREEN : LINE);
            String pn = NetClient.s(o, "name", "?").toUpperCase() + (u.equals(owner) ? "  ★" : "");
            label(g, pn, LX + 34, y + 2, 1f, alpha(on ? TEXT : MUTED, a));
            String dim = NetClient.s(o, "dim", "");
            body(g, !on ? "desconectado" : dim.contains("overworld") ? "en el exterior" : dim.contains("ciudad") ? "en la ciudad" : dim.contains("lobby") ? "en su habitación" : "en otro lado", LX + 34, y + 12, alpha(MUTED, a));
            y += 22;
        }
        // right, top: its places
        panel(g, RX, 78, RW, 68, "LUGARES", col, a);
        for (int i = 0; i < cap && i < 15; i++) { int sx = RX + 70 + i * 13; g.fill(sx, 84, sx + 10, 92, i < n ? alpha(col, a) : alpha(0xFF1C1C1C, a)); g.renderOutline(sx, 84, 10, 8, alpha(LINE, a)); }
        String more = "PARA 5 MÁS: " + pool + " DE " + grow;
        label(g, more, RX + 8, 100, 0.9f, alpha(SOFT, a));
        g.fill(RX + 8, 112, RX + RW - 8, 118, alpha(0xFF1C1C1C, a));
        g.fill(RX + 8, 112, RX + 8 + Math.round((RW - 16) * Math.min(1f, pool / (float) grow)), 118, alpha(CYAN, a));
        // middle: the parcel all of you share
        panel(g, RX, 150, RW, 86, "LA PARCELA DEL CLAN", YELLOW, a);
        var ch = NetClient.obj(NetClient.me, "clanHome");
        if (ch == null) body(g, "Todavía no tienen: cuesta 10, la compra uno y es de todos.", RX + 8, 168, alpha(MUTED, a));
        else {
            label(g, NetClient.i(ch, "size", 0) + " BLOQUES", RX + 8, 168, 1.1f, alpha(TEXT, a));
            label(g, "INVITADOS", RX + 8, 186, 0.7f, alpha(MUTED, a));
            if (NetClient.arr(c, "guests").isEmpty()) body(g, "nadie todavía: sumá a alguien de abajo", RX + 8, 201, alpha(MUTED, a));
        }
        // bottom: call your friends in
        panel(g, RX, 240, RW, 80, "INVITAR AMIGOS AL CLAN", GREEN, a);
        if (NetClient.arr(NetClient.social, "friends").isEmpty()) body(g, "Agregá amigos en AMIGOS y aparecen acá.", RX + 8, 268, alpha(MUTED, a));
        body(g, "Los diamantes que aportás salen de lo que llevás.", LX + 160, 308, alpha(MUTED, a));
    }
}
