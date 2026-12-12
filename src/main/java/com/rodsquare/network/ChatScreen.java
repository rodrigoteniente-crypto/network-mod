package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * CHAT (0.74): on the left your chats (the clan's, your groups, each friend); on the right the one open. Under what is
 * said: send where you are, call them to your parcel (standing on it), show the thing in your hand; and FONDO, the
 * stickers you have, faint, behind it all. A group is made with + GRUPO (a name, and who).
 */
final class ChatScreen extends DeckScreen {
    static JsonArray rooms = new JsonArray(), who = new JsonArray();
    static boolean onLot;
    static String cur = "", typed = "", gname = "";
    static final Map<String, List<JsonObject>> HIST = new HashMap<>();
    static final Map<Long, ItemStack> ITEMS = new HashMap<>();
    static final int LX = 16, LW = 156, RX = 180, RW = 404, TOP = 62, BOT = 268;

    int mode;   // 0 the chat, 1 a new group, 2 adding people to this one, 3 choosing a thing of your inventory to show
    static final int SX = RX + (RW - 9 * 22) / 2, SY = 100;
    /** The inventory slot under the mouse in mode 3 (9-35 above, the bar 0-8 below), or -1. */
    static int slotAt(double mx, double my) {
        int c = (int) Math.floor((mx - SX) / 22);
        if (c < 0 || c > 8) return -1;
        if (my >= SY && my < SY + 66) return 9 + (int) ((my - SY) / 22) * 9 + c;
        return my >= SY + 80 && my < SY + 102 ? c : -1;
    }
    static final int WX = RX + 4, WY = 92, WN = 11;   // mode 4: the wallpaper's stickers, to take out or put back
    static Set<String> wallOff() { Set<String> s = new LinkedHashSet<>(); for (String k : Settings.chatWallOff.split("\\|")) if (!k.isEmpty()) s.add(k); return s; }
    final Set<String> pick = new LinkedHashSet<>();
    int scroll, listAt, maxScroll;
    long leaveAt;
    EditBox box, nameBox;
    NButton inv;
    static long asked;
    /** Your list of chats, asked for again (not more than every 2 seconds). */
    static void ask() { if (Util.getMillis() - asked > 2000) { asked = Util.getMillis(); NetClient.send("chList", null); } }
    /** What can be clicked in what is said: {x0, y0, x1, y1, index in the history}. */
    final List<int[]> hot = new ArrayList<>();
    int seenRooms = -1;

    ChatScreen() { super(Component.literal("CHAT")); NetClient.send("chList", null); if (!cur.isEmpty()) NetClient.send("chOpen", Map.of("id", cur)); }
    ChatScreen(String id) { this(); open(id); }
    @Override int tabIndex() { return RoomScreen.AMIGOS; }
    void rebuild() { rebuildWidgets(); }

    static int unread() { int n = 0; for (var e : rooms) n += NetClient.i(e.getAsJsonObject(), "unread", 0); return n; }
    static JsonObject room(String id) { for (var e : rooms) if (NetClient.s(e.getAsJsonObject(), "id", "").equals(id)) return e.getAsJsonObject(); return null; }
    static String me() { return Minecraft.getInstance().player.getUUID().toString(); }
    /** The chat with one friend: the same name from either side (as Chat.dm). */
    static String dm(String other) { java.util.UUID a = java.util.UUID.fromString(me()), b = java.util.UUID.fromString(other); return a.compareTo(b) < 0 ? "d:" + a + "|" + b : "d:" + b + "|" + a; }

    void open(String id) { cur = id; mode = 0; scroll = 0; NetClient.send("chOpen", Map.of("id", id)); JsonObject r = room(id); if (r != null) r.addProperty("unread", 0); if (minecraft != null) rebuildWidgets(); }

    // ------------------------------------------------------------------ from the server
    static void list(JsonObject o) { rooms = NetClient.arr(o, "rooms"); onLot = NetClient.b(o, "onLot"); }
    static void hist(JsonObject o) {
        List<JsonObject> l = new ArrayList<>();
        for (var e : NetClient.arr(o, "msgs")) l.add(e.getAsJsonObject());
        HIST.put(NetClient.s(o, "id", ""), l);
        if (NetClient.s(o, "id", "").equals(cur)) who = NetClient.arr(o, "who");
    }
    static void got(JsonObject o) {
        String id = NetClient.s(o, "id", "");
        JsonObject m = NetClient.obj(o, "m");
        if (m == null) return;
        List<JsonObject> l = HIST.get(id);
        if (l != null) { l.add(m); while (l.size() > Chat.KEEP) l.remove(0); }
        Minecraft mc = Minecraft.getInstance();
        boolean mine = NetClient.s(m, "u", "").equals(me()), here = mc.screen instanceof ChatScreen && id.equals(cur);
        JsonObject r = room(id);
        if (r != null) { r.add("last", m); if (!mine && !here) r.addProperty("unread", NetClient.i(r, "unread", 0) + 1); }
        else NetClient.send("chList", null);
        if (here) { NetClient.send("chSeen", Map.of("id", id)); ((ChatScreen) mc.screen).scroll = 0; }
        else if (!mine) {
            String rn = NetClient.s(o, "room", "");
            NetworkMod.toasts.add(new NetworkMod.Toast(0xF4F4F2, rn.isEmpty() ? "CHAT" : "CHAT · " + rn, NetClient.s(m, "n", "?").toUpperCase() + "|" + line(m)));
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 0.5f));
        }
    }

    /** A message in one line (the list, the notice). */
    static String line(JsonObject m) {
        return switch (NetClient.i(m, "k", 0)) {
            case 1 -> "Mandó su ubicación";
            case 2 -> "Invita a su parcela";
            case 3 -> "Muestra: " + NetClient.s(m, "s", "");
            default -> NetClient.s(m, "s", "");
        };
    }

    List<JsonObject> friends() {
        List<JsonObject> l = new ArrayList<>();
        Set<String> in = new java.util.HashSet<>();
        if (mode == 2) for (var e : who) in.add(NetClient.s(e.getAsJsonObject(), "uuid", ""));
        for (var e : NetClient.arr(NetClient.social, "friends")) if (!in.contains(NetClient.s(e.getAsJsonObject(), "uuid", ""))) l.add(e.getAsJsonObject());
        return l;
    }

    void say(int k) {
        if (cur.isEmpty()) return;
        if (k == 0) { if (typed.isBlank()) return; NetClient.send("chSend", Map.of("id", cur, "k", 0, "s", typed.trim())); typed = ""; if (box != null) box.setValue(""); }
        else NetClient.send("chSend", Map.of("id", cur, "k", k));
    }

    // ------------------------------------------------------------------ widgets
    @Override
    void build() {
        tabs(tabIndex());
        seenRooms = rooms.size();
        inv = null; box = null;
        addRenderableWidget(new NButton(LX, 306, LW, 16, ClientEvents.vt(mode == 1 ? "‹ VOLVER" : "+ GRUPO"), b -> { mode = mode == 1 ? 0 : 1; pick.clear(); rebuildWidgets(); }, mode == 1).accent(BONE));
        if (mode == 1) {
            nameBox = addRenderableWidget(new EditBox(font, RX, 64, 260, 18, Component.literal("grupo")));
            nameBox.setHint(ClientEvents.mono("Nombre del grupo").withColor(MUTED));
            nameBox.setMaxLength(18); nameBox.setValue(gname); nameBox.setResponder(v -> gname = v);
            int i = 0;
            for (JsonObject f : friends()) {
                if (i >= 16) break;
                String u = NetClient.s(f, "uuid", "");
                addRenderableWidget(new NButton(RX + i % 2 * 204, 108 + i / 2 * 20, 200, 16, ClientEvents.vt(NetClient.s(f, "name", "?").toUpperCase()), b -> { if (!pick.remove(u)) pick.add(u); rebuildWidgets(); }, pick.contains(u)).accent(BONE));
                i++;
            }
            addRenderableWidget(new NButton(RX, 284, RW, 22, ClientEvents.vt("CREAR GRUPO"), b -> { if (gname.trim().length() >= 2) { NetClient.send("chNew", Map.of("name", gname.trim(), "who", new ArrayList<>(pick))); gname = ""; } }, false).primary(RED));
            return;
        }
        if (cur.isEmpty()) return;
        boolean group = cur.startsWith("g:");
        if (mode == 2) {
            int i = 0;
            for (JsonObject f : friends()) {
                if (i >= 16) break;
                String u = NetClient.s(f, "uuid", "");
                addRenderableWidget(new NButton(RX + i % 2 * 204, 84 + i / 2 * 20, 200, 16, ClientEvents.vt("+ " + NetClient.s(f, "name", "?").toUpperCase()), b -> { NetClient.send("chAdd", Map.of("id", cur, "uuid", u)); NetClient.send("chOpen", Map.of("id", cur)); mode = 0; rebuildWidgets(); }, false).accent(BONE));
                i++;
            }
            addRenderableWidget(new NButton(RX, 284, 100, 16, ClientEvents.vt("‹ VOLVER"), b -> { mode = 0; rebuildWidgets(); }, false).accent(BONE));
            return;
        }
        if (mode == 4) {
            addRenderableWidget(new NButton(RX, 284, 100, 16, ClientEvents.vt("LISTO"), b -> { mode = 0; rebuildWidgets(); }, false).primary(RED));
            addRenderableWidget(new NButton(RX + 104, 284, 100, 16, ClientEvents.vt("TODOS"), b -> { Settings.chatWall = true; Settings.chatWallOff = ""; Settings.save(); }, false).accent(BONE));
            addRenderableWidget(new NButton(RX + 208, 284, 100, 16, ClientEvents.vt("SIN FONDO"), b -> { Settings.chatWall = false; Settings.save(); mode = 0; rebuildWidgets(); }, false).accent(BONE));
            return;
        }
        if (mode == 3) { addRenderableWidget(new NButton(RX, 284, 100, 16, ClientEvents.vt("‹ VOLVER"), b -> { mode = 0; rebuildWidgets(); }, false).accent(BONE)); return; }
        if (group) {
            addRenderableWidget(new NButton(RX + RW - 128, 40, 62, 14, ClientEvents.vt("+ SUMAR"), b -> { mode = 2; rebuildWidgets(); }, false).accent(BONE));
            addRenderableWidget(new NButton(RX + RW - 62, 40, 62, 14, ClientEvents.vt(Util.getMillis() - leaveAt < 3000 ? "¿SEGURO?" : "SALIR"), b -> {
                if (Util.getMillis() - leaveAt < 3000) { NetClient.send("chLeave", Map.of("id", cur)); HIST.remove(cur); cur = ""; } else leaveAt = Util.getMillis();
                rebuildWidgets(); }, false).accent(RED));
        }
        addRenderableWidget(new NButton(RX, 274, 84, 16, ClientEvents.vt("UBICACIÓN"), b -> say(1), false).accent(BONE));
        inv = addRenderableWidget(new NButton(RX + 88, 274, 148, 16, ClientEvents.vt("INVITAR A MI PARCELA"), b -> say(2), false).accent(BONE));
        addRenderableWidget(new NButton(RX + 240, 274, 96, 16, ClientEvents.vt("MOSTRAR ÍTEM"), b -> { mode = 3; rebuildWidgets(); }, false).accent(BONE));
        addRenderableWidget(new NButton(RX + 340, 274, 64, 16, ClientEvents.vt("FONDO"), b -> { mode = 4; rebuildWidgets(); }, Settings.chatWall).accent(BONE));
        box = addRenderableWidget(new EditBox(font, RX, 296, RW - 76, 18, Component.literal("mensaje")));
        box.setHint(ClientEvents.mono("Escribí un mensaje").withColor(MUTED));
        box.setMaxLength(Chat.TEXT); box.setValue(typed); box.setResponder(v -> typed = v);
        setInitialFocus(box);
        addRenderableWidget(new NButton(RX + RW - 72, 296, 72, 18, ClientEvents.vt("ENVIAR"), b -> say(0), false).primary(RED));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) && box != null && getFocused() == box) { say(0); return true; }
        return super.keyPressed(key, scan, mods);
    }

    // ------------------------------------------------------------------ mouse
    @Override
    boolean down(double mx, double my, int b) {
        if (b == 0 && mx >= LX && mx < LX + LW && my >= TOP && my < 300) {
            int i = listAt + (int) ((my - TOP) / 24);
            if (i >= 0 && i < rooms.size()) { click(); open(NetClient.s(rooms.get(i).getAsJsonObject(), "id", "")); return true; }
        }
        if (b == 0 && mode == 4 && mx >= WX && mx < WX + WN * 34 && my >= WY) {
            List<String> keys = myKeys();
            int i = (int) ((my - WY) / 34) * WN + (int) ((mx - WX) / 34);
            if (i < keys.size()) { click(); Set<String> off = wallOff(); if (!Settings.chatWall) { off.clear(); off.addAll(keys); } if (!off.remove(keys.get(i))) off.add(keys.get(i)); Settings.chatWall = true; Settings.chatWallOff = String.join("|", off); Settings.save(); return true; }
        }
        if (b == 0 && mode == 3 && !cur.isEmpty()) {
            int sl = slotAt(mx, my);
            if (sl >= 0 && !minecraft.player.getInventory().getItem(sl).isEmpty()) { click(); NetClient.send("chSend", Map.of("id", cur, "k", 3, "slot", sl)); mode = 0; rebuildWidgets(); return true; }
        }
        if (b == 0 && mode == 0) for (int[] h : hot) if (mx >= h[0] && mx < h[2] && my >= h[1] && my < h[3]) {
            List<JsonObject> l = HIST.get(cur);
            if (l == null || h[4] >= l.size()) break;
            JsonObject m = l.get(h[4]);
            click();
            if (NetClient.i(m, "k", 0) == 1) { JsonObject o = m.deepCopy(); o.addProperty("uuid", NetClient.s(m, "u", "")); o.addProperty("name", NetClient.s(m, "n", "?")); MapScreen.ping(o); minecraft.setScreen(new MapScreen()); }
            else if (NetClient.i(m, "k", 0) == 2) { NetClient.send("chGo", Map.of("id", cur, "t", NetClient.l(m, "t", 0))); onClose(); }
            return true;
        }
        return super.down(mx, my, b);
    }

    @Override
    boolean wheeled(double mx, double my, double sx, double sy) {
        if (mx < RX) listAt = Math.max(0, Math.min(Math.max(0, rooms.size() - 10), listAt - (int) Math.signum(sy)));
        else scroll = Math.max(0, Math.min(maxScroll, scroll + (int) (sy * 18)));
        return true;
    }

    // ------------------------------------------------------------------ drawing
    static String clock(long t) { var c = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()); return String.format("%02d:%02d", c.getHour(), c.getMinute()); }
    static String cut(String s, int w) { var f = Minecraft.getInstance().font; if (f.width(ClientEvents.mono(s)) <= w) return s; while (s.length() > 1 && f.width(ClientEvents.mono(s + "…")) > w) s = s.substring(0, s.length() - 1); return s + "…"; }

    /** The stickers you have: the ones on your notebook and the ones in your inventory. */
    List<String> myKeys() {
        Set<String> k = new LinkedHashSet<>();
        Object[][] nb = StickerFx.NOTEBOOKS.get(minecraft.player.getUUID());
        if (nb != null) for (Object[] o : nb) k.add((String) o[0]);
        var inv = minecraft.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) { String s = Stickers.data(inv.getItem(i)).getCompound(Stickers.STICKER).getString("k"); if (!s.isEmpty()) k.add(s); }
        return new ArrayList<>(k);
    }

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        header(g, 1);
        List<JsonObject> l = HIST.get(cur);
        if (rooms.size() != seenRooms) rebuildWidgets();
        if (inv != null) inv.active = onLot;   // (only standing on your parcel)
        label(g, "CHATS", LX, 42, 1.6f, TEXT);
        g.fill(RX - 12, 44, RX - 11, 326, LINE);
        for (int i = listAt, y = TOP; i < rooms.size() && y < 296; i++, y += 24) {
            JsonObject r = rooms.get(i).getAsJsonObject();
            String id = NetClient.s(r, "id", "");
            int kind = NetClient.i(r, "kind", 0), un = NetClient.i(r, "unread", 0);
            boolean on = id.equals(cur), over = mx >= LX && mx < LX + LW && my >= y && my < y + 24;
            if (on || over) g.fill(LX, y, LX + LW, y + 22, on ? ACTIVE : alpha(ACTIVE, 0.5f));
            if (on) g.fill(LX, y, LX + 2, y + 22, RED);
            if (kind == 0) { net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, MapData.skin(NetClient.s(r, "other", "")), LX + 5, y + 3, 16); g.fill(LX + 17, y + 15, LX + 22, y + 20, NetClient.i(r, "x", 0) == 1 ? 0xFFF4F4F2 : LINE); }
            else { g.fill(LX + 5, y + 3, LX + 21, y + 19, kind == 2 ? 0xFF000000 | NetClient.i(r, "x", 0xF4F4F2) : BONE); label(g, kind == 2 ? "C" : "" + NetClient.i(r, "n", 0), LX + 10, y + 7, 1f, INK); }
            label(g, cut(NetClient.s(r, "name", "?").toUpperCase(), 100), LX + 26, y + 2, 0.9f, TEXT);
            JsonObject last = NetClient.obj(r, "last");
            body(g, cut(last == null ? (kind == 2 ? "chat del clan" : kind == 1 ? "grupo" : "sin mensajes") : line(last), LW - 46), LX + 26, y + 12, MUTED);
            if (un > 0) { g.fill(LX + LW - 16, y + 5, LX + LW - 3, y + 17, RED); label(g, un > 9 ? "9+" : "" + un, LX + LW - (un > 9 ? 15 : 12), y + 8, 0.8f, INK); }
        }
        if (rooms.isEmpty()) { body(g, "Agregá amigos en AMIGOS", LX, TOP + 4, MUTED); body(g, "y aparecen acá.", LX, TOP + 14, MUTED); }

        if (mode == 1) {
            label(g, "NUEVO GRUPO", RX, 42, 1.6f, TEXT);
            label(g, "QUIÉNES · " + pick.size() + " ELEGIDOS", RX, 94, 0.8f, MUTED);
            if (friends().isEmpty()) body(g, "Todavía no tenés amigos para sumar.", RX, 112, MUTED);
            return;
        }
        JsonObject r = room(cur);
        if (cur.isEmpty() || r == null) { label(g, "ELEGÍ UN CHAT", RX, 42, 1.6f, MUTED); body(g, "Uno a uno con cada amigo, grupos (+ GRUPO) y el chat de tu clan.", RX, 64, MUTED); return; }
        int kind = NetClient.i(r, "kind", 0);
        label(g, cut(NetClient.s(r, "name", "?").toUpperCase(), 160), RX, 40, 1.4f, TEXT);
        StringBuilder sub = new StringBuilder();
        if (kind == 0) sub.append(NetClient.i(r, "x", 0) == 1 ? "conectado" : "desconectado: lo lee cuando entre");
        else for (var e : who) { if (sub.length() > 0) sub.append(", "); sub.append(NetClient.s(e.getAsJsonObject(), "name", "?")); }
        body(g, cut(sub.toString(), kind == 1 ? RW - 140 : RW), RX, 53, MUTED);
        if (mode == 2) { label(g, "SUMAR A ESTE GRUPO", RX, 72, 0.8f, MUTED); return; }
        if (mode == 4) {   // the wallpaper: every sticker you have; a touch takes one out or puts it back
            List<String> keys = myKeys();
            Set<String> off = wallOff();
            label(g, "TU FONDO", RX, 72, 0.9f, TEXT);
            body(g, keys.isEmpty() ? "Todavía no tenés stickers: salen de las cápsulas." : "Tocá un sticker para sacarlo o ponerlo.", RX + width("TU FONDO", 0.9f) + 8, 72, MUTED);
            for (int i = 0; i < keys.size() && i < WN * 5; i++) {
                int x = WX + i % WN * 34, y = WY + i / WN * 34;
                boolean on = Settings.chatWall && !off.contains(keys.get(i));
                g.fill(x, y, x + 32, y + 32, 0xFF161616);
                StickerScreen.thumb(g, keys.get(i), x + 4, y + 4, 24);
                g.flush();
                g.pose().pushPose(); g.pose().translate(0, 0, 20);
                if (on) g.renderOutline(x, y, 32, 32, BONE); else g.fill(x, y, x + 32, y + 32, 0xC00B0B0B);
                g.pose().popPose();
            }
            return;
        }
        if (mode == 3) {   // your inventory: touch the thing to show
            label(g, "ELEGÍ QUÉ MOSTRAR", RX, 76, 1f, TEXT);
            label(g, "BARRA 1 A 9", SX, SY + 71, 0.7f, MUTED);
            var inv = minecraft.player.getInventory();
            int over = slotAt(mx, my);
            for (int sl = 0; sl < 36; sl++) {
                int x = SX + sl % 9 * 22, y = sl < 9 ? SY + 80 : SY + (sl / 9 - 1) * 22;
                ItemStack st = inv.getItem(sl);
                g.fill(x, y, x + 20, y + 20, sl == over && !st.isEmpty() ? 0xFF2A2926 : 0xFF161616);
                if (sl == over && !st.isEmpty()) g.renderOutline(x, y, 20, 20, BONE);
                if (sl < 9) label(g, "" + (sl + 1), x + 1, y + 1, 0.6f, MUTED);
                if (!st.isEmpty()) { g.renderItem(st, x + 2, y + 2); g.renderItemDecorations(font, st, x + 2, y + 2); }
            }
            if (over >= 0 && !inv.getItem(over).isEmpty()) g.renderTooltip(font, inv.getItem(over), mx, my);
            return;
        }

        g.fill(RX, TOP + 2, RX + RW, BOT, 0xFF0B0B0B);
        scissor(g, RX, TOP + 2, RX + RW, BOT);
        if (Settings.chatWall) {   // your stickers, faint, behind what is said
            List<String> keys = myKeys();
            keys.removeAll(wallOff());
            if (!keys.isEmpty()) {   // (0.74.2) a collage: each in its own place, size and tilt, the same every time for this chat
                java.util.Random rnd = new java.util.Random(cur.hashCode());
                List<String> bag = new ArrayList<>();
                for (int row = 0; row < 4; row++) for (int c = 0; c < 8; c++) {
                    if (bag.isEmpty()) { bag.addAll(keys); java.util.Collections.shuffle(bag, rnd); }   // (all of them once before any twice)
                    int s = 26 + rnd.nextInt(26);
                    float px = RX + 26 + c * 50 + rnd.nextInt(30) - 15, py = TOP + 28 + row * 50 + rnd.nextInt(30) - 15;
                    g.pose().pushPose(); g.pose().translate(px, py, 0);
                    g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(rnd.nextInt(50) - 25));
                    StickerScreen.thumb(g, bag.remove(bag.size() - 1), -s / 2, -s / 2, s);
                    g.pose().popPose();
                }
                g.flush();
                g.pose().pushPose(); g.pose().translate(0, 0, 20);
                g.fill(RX, TOP + 2, RX + RW, BOT, 0xD20B0B0B);
                g.pose().popPose();
            }
        }
        g.pose().pushPose(); g.pose().translate(0, 0, 30);
        hot.clear();
        ItemStack tip = ItemStack.EMPTY;
        int total = 0;
        if (l == null || l.isEmpty()) body(g, l == null ? "Cargando…" : "Nadie dijo nada todavía. Escribí abajo.", RX + 8, BOT - 16, MUTED);
        else {
            int y = BOT - 6 + scroll;
            String meId = me();
            for (int i = l.size() - 1; i >= 0; i--) {
                JsonObject m = l.get(i);
                int k = NetClient.i(m, "k", 0);
                boolean mineMsg = NetClient.s(m, "u", "").equals(meId), named = !mineMsg && kind != 0;
                long t = NetClient.l(m, "t", 0);
                var lines = k == 0 ? font.split(ClientEvents.mono(NetClient.s(m, "s", "")), 250) : java.util.List.<net.minecraft.util.FormattedCharSequence>of();
                String head = k == 1 ? "UBICACIÓN" : k == 2 ? (mineMsg ? "INVITASTE A TU PARCELA" : "TE INVITA A SU PARCELA") : "";
                boolean live = k == 2 && System.currentTimeMillis() - t < Chat.CALL_MS;
                String act = k == 1 ? "VER EN EL MAPA ›" : k == 2 ? (mineMsg ? (live ? "vale 5 minutos" : "venció") : live ? "IR AHORA ›" : "venció") : "";
                String where = k == 1 ? place(NetClient.s(m, "dim", "")) + " · " + NetClient.i(m, "x", 0) + ", " + NetClient.i(m, "z", 0) : "";
                int w = k == 0 ? 0 : k == 3 ? 26 + font.width(ClientEvents.mono(cut(shown(m, thing(m, t)), 220))) : Math.max(width(head, 0.9f), Math.max(font.width(ClientEvents.mono(where)), width(act, 0.9f)));
                for (var ln : lines) w = Math.max(w, font.width(ln));
                int h = (named ? 10 : 0) + (k == 0 ? lines.size() * 10 : k == 3 ? 18 : k == 1 ? 32 : 22) + 6;
                w = Math.max(w, 30) + 12;
                int x0 = mineMsg ? RX + RW - 8 - w : RX + 8, y0 = y - h;
                total += h + 4;
                if (y0 < BOT && y > TOP) {
                    g.fill(x0, y0, x0 + w, y, mineMsg ? 0xFF2A2926 : 0xFF161616);
                    g.fill(mineMsg ? x0 + w - 2 : x0, y0, mineMsg ? x0 + w : x0 + 2, y, mineMsg ? BONE : k == 2 ? RED : LINE);
                    int ty = y0 + 4;
                    if (named) { label(g, NetClient.s(m, "n", "?").toUpperCase(), x0 + 6, ty, 0.8f, BONE); ty += 10; }
                    if (k == 0) for (var ln : lines) { g.drawString(font, ln, x0 + 6, ty, TEXT, false); ty += 10; }
                    else if (k == 3) {
                        ItemStack st = thing(m, t);
                        int tint = StickerScreen.tint(st);   // (0.74.2) the colour of its rarity behind it, as in the inventory
                        if (tint != 0) g.fill(x0 + 4, ty - 2, x0 + 22, ty + 16, 0xFF000000 | tint);
                        g.renderItem(st, x0 + 5, ty - 1); g.renderItemDecorations(font, st, x0 + 5, ty - 1);
                        body(g, cut(shown(m, st), 220), x0 + 26, ty + 4, TEXT);
                        if (mx >= x0 && mx < x0 + w && my >= y0 && my < y && my > TOP && my < BOT) tip = st;
                    } else {
                        label(g, head, x0 + 6, ty, 0.9f, TEXT); ty += 10;
                        if (k == 1) { body(g, where, x0 + 6, ty, MUTED); ty += 10; }
                        boolean can = k == 1 || live && !mineMsg, over = can && mx >= x0 && mx < x0 + w && my >= y0 && my < y;
                        label(g, act, x0 + 6, ty, 0.9f, !can ? MUTED : over ? TEXT : k == 2 ? RED : BONE);
                        if (can && y0 > TOP && y < BOT + 1) hot.add(new int[]{x0, y0, x0 + w, y, i});
                    }
                    label(g, clock(t), mineMsg ? x0 - 26 : x0 + w + 4, y - 9, 0.7f, MUTED);
                }
                y = y0 - 4;
            }
        }
        maxScroll = Math.max(0, total - (BOT - TOP - 10));
        g.pose().popPose();
        unscissor(g);
        if (!tip.isEmpty()) g.renderTooltip(font, tip, mx, my);
    }

    /** The thing's name in your own language (the server's is in English), with how many. */
    static String shown(JsonObject m, ItemStack st) { return st.isEmpty() ? NetClient.s(m, "s", "") : st.getHoverName().getString() + (st.getCount() > 1 ? " ×" + st.getCount() : ""); }
    /** The thing a message shows, read once. */
    static ItemStack thing(JsonObject m, long t) { return ITEMS.computeIfAbsent(t, q -> { try { var mc = Minecraft.getInstance(); return ItemStack.parse(mc.level.registryAccess(), net.minecraft.nbt.TagParser.parseTag(NetClient.s(m, "it", ""))).orElse(ItemStack.EMPTY); } catch (Exception ex) { return ItemStack.EMPTY; } }); }
    static String place(String dim) { return dim.contains("overworld") ? "en el exterior" : dim.contains("ciudad") || dim.contains("city") ? "en la ciudad" : dim.contains("lobby") ? "en su habitación" : "en otro lado"; }
}
