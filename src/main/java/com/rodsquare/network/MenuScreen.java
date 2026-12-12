package com.rodsquare.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.network.PacketDistributor;

import static com.rodsquare.network.Ui.*;

/**
 * The N menu, kept simple: seven places (eight for staff), each with one job and its actions in plain sight.
 * INICIO what to do now · EL POZO the loop and terminals · MI CASA your house · AMIGOS friends and clan ·
 * RANKING diamonds, deaths and house level (and your own numbers) · AJUSTES · AYUDA · ADMIN.
 */
public class MenuScreen extends DeckScreen {
    static final int INICIO = 0, POZO = 1, CASA = 2, AMIGOS = 3, RANKING = 4, AJUSTES = 5, AYUDA = 6, ADMIN = 7;
    /** Old names still used around the code: PARCELAS is MI CASA, CLAN opens AMIGOS on the clan tab, MAPA only advances the tutorial. */
    static final int PARCELAS = CASA, CLAN = 103, MAPA = 99;
    private static final String[] SECTIONS = {"INICIO", "EL EXTERIOR", "MI CASA", "AMIGOS", "RANKING", "PERSONALIZACIÓN", "AYUDA", "ADMIN"};
    private static final Item[] ICONS = {Items.ENDER_EYE, Items.DIAMOND_PICKAXE, Items.OAK_DOOR, Items.PLAYER_HEAD, Items.GOLD_INGOT, Items.COMPARATOR, Items.BOOK, Items.COMMAND_BLOCK};
    private static final int[] ACCENTS = {RED, BONE, YELLOW, CYAN, YELLOW, SOFT, BONE, RED};
    private static int selected = 0, adminPage = 0, tab = 0, rankTab = 0;
    static int casaTab;
    /** When a picture was bought here: the PC that answers does not take the screen. */
    static long stayAt;
    int seenFrames = -1;
    static long rankAt;
    int seenHouse;
    static int clanColor = 0;

    private final long openedAt = Util.getMillis();
    private long sectionAt = Util.getMillis();
    EditBox nameBox, led1, led2;

    public MenuScreen() { super(Component.literal("NETWORK")); }
    /** CONFIGURACIÓN was pressed: the next pause menu is Minecraft's own, not this one. */
    static boolean vanilla;
    /** AMIGOS shows your friends; with this, the clan's page (a tab of its own, beside it). */
    static boolean clanPage;

    static MenuScreen open(int section) {
        if (section == CLAN) { selected = AMIGOS; tab = 1; clanPage = true; }
        else if (section == AMIGOS) { selected = AMIGOS; clanPage = false; }
        else if (section >= 0 && section < SECTIONS.length) selected = section;
        return new MenuScreen();
    }

    int seenScreens;

    /** The ESC list and the admin panel lie flat over the game; every other page is one of the notebook's. */
    boolean flat() { return selected == INICIO || selected == ADMIN; }
    @Override int mode() { return flat() || NetClient.entryOn ? FLAT : SIDE; }
    /** Flat, the list hangs from the window's left edge whatever its shape. */
    @Override float[] flatRect(int W, int H) { if (!flat()) return super.flatRect(W, H); float s = Math.min(W / (float) VW, H / (float) VH); return new float[]{0, (H - VH * s) / 2, VW * s, VH * s}; }

    int cx() { return flat() ? 158 : 16; }
    int right() { return width - 18; }
    int cw() { return flat() ? Math.min(300, right() - cx()) : 340; }
    @Override int tabIndex() { return flat() ? -1 : selected == CASA ? RoomScreen.CASA : selected == RANKING ? RoomScreen.RANKING : selected == AMIGOS ? (clanPage ? RoomScreen.CLAN : RoomScreen.AMIGOS) : -1; }
    boolean realOp() { return minecraft.player != null && minecraft.player.hasPermissions(2); }
    boolean op() { return realOp() && !NetClient.asUser; }
    int count() { return op() ? SECTIONS.length : SECTIONS.length - 1; }

    Button btn(String label, int x, int y, int w, Button.OnPress press) {
        return addRenderableWidget(new NButton(x, y, w, 18, ClientEvents.vt(label), press, false).accent(ACCENTS[selected]));
    }

    Button primary(String label, int x, int y, int w, Button.OnPress press) {
        return addRenderableWidget(new NButton(x, y, w, 22, ClientEvents.vt(label), press, false).primary(ACCENTS[selected]));
    }

    @Override
    void build() {
        NHud.menuOpened(selected);
        if (selected == ADMIN && !op()) selected = INICIO;
        if (selected == RANKING && (NetClient.rank.isEmpty() || Util.getMillis() - rankAt > 10000)) { rankAt = Util.getMillis(); NetClient.send("rank", null); }
        if (flat()) list(); else tabs(tabIndex());   // (CASA too: it was left unmarked)
        sections();
    }

    /** The big words of ESC (small, at the side, while the admin panel is open). */
    void list() {
        // ESC opens this: only a list of big words over the game. With a section open (friends, admin) the list shrinks to make room.
        boolean big = selected == INICIO;
        float ls = big ? 2.2f : 1.3f;
        int step = big ? 30 : 19, lx = big ? 20 : 12, row = 0;
        addRenderableWidget(new Tab(lx, 70 + row++ * step, "TU PC", ls, false, b -> ClientEvents.Game.notebook()).hover().color(SOFT));
        addRenderableWidget(new Tab(lx, 70 + row++ * step, "CONFIGURACIÓN", ls, false, b -> { vanilla = true; minecraft.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)); }).hover().color(SOFT));
        Tab giveUp = addRenderableWidget(new Tab(lx, 70 + row++ * step, "RENDIRSE", ls, false, b -> ClientEvents.Game.quitToRoom()).hover().color(SOFT));
        giveUp.active = minecraft.level != null && minecraft.level.dimension() != Lobby.WORLD;
        addRenderableWidget(new Tab(lx, 70 + row++ * step, "TUTORIAL", ls, false, b -> minecraft.setScreen(new TutorialScreen())).hover().color(SOFT));
        if (op()) addRenderableWidget(new Tab(lx, 70 + row++ * step, "ADMIN", ls, selected == ADMIN, b -> { selected = selected == ADMIN ? INICIO : ADMIN; sectionAt = Util.getMillis(); rebuildWidgets(); }).hover().color(SOFT));
        // only the operator; and once it is on, nothing shows it: open this menu holding SHIFT to get the switch back
        if (realOp() && (!NetClient.asUser || hasShiftDown())) addRenderableWidget(new Tab(lx, 70 + row++ * step, NetClient.asUser ? "VERME COMO JUGADOR: SÍ" : "VERME COMO JUGADOR: NO", ls, NetClient.asUser, b -> { NetClient.asUser = Settings.asUser = !NetClient.asUser; Settings.save(); rebuildWidgets(); }).hover().color(SOFT));
        addRenderableWidget(new Tab(lx + 10, height - 30, "kick.com/rodsquare", 1.3f, false, b -> minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmLinkScreen(
            ok -> { if (ok) Util.getPlatform().openUri("https://kick.com/rodsquare"); minecraft.setScreen(this); }, "https://kick.com/rodsquare", true))).color(GREEN));
    }

    /** The buttons of the page that is open. */
    void sections() {
        int x = cx(), w = cw();
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        boolean lobbyOrPlots = minecraft.level.dimension() == Lobby.WORLD || minecraft.level.dimension() == Plots.WORLD;
        switch (selected) {
            case INICIO -> {
            }
            case POZO -> {
                Button go = primary("SALIR AL EXTERIOR", x, 196, w / 2 - 3, b -> send(NetworkMod.GO_WORLD, ""));
                go.active = lobbyOrPlots;
                btn("CÓMO VOLVER", x + w / 2 + 3, 198, w / 2 - 3, b -> minecraft.setScreen(new TutorialScreen(1)));
                JsonArray pcs = NetClient.pcs;
                for (int i = 0; i < Math.min(pcs.size(), 4); i++) {
                    JsonObject o = pcs.get(i).getAsJsonObject();
                    long key = NetClient.l(o, "key", 0);
                    boolean fav = NetClient.b(o, "fav");
                    addRenderableWidget(new NButton(x + w - 92, 248 + i * 20, 92, 18, ClientEvents.vt(fav ? "★ FAVORITA" : "☆ FAVORITA"), b -> NetClient.send("pcFav", java.util.Map.of("key", key)), fav).accent(YELLOW));
                }
            }
            case CASA -> {
                boolean has = pi.myLots() > 0;
                HouseView.dragging = false;
                addRenderableWidget(new NButton(108, 37, 62, 16, ClientEvents.vt("MI CASA"), b -> { casaTab = 0; rebuildWidgets(); }, casaTab == 0).accent(YELLOW));
                if (has) addRenderableWidget(new NButton(173, 37, 116, 16, ClientEvents.vt("LOTES E INVITADOS"), b -> { casaTab = 1; rebuildWidgets(); }, casaTab == 1).accent(YELLOW));
                addRenderableWidget(new NButton(has ? 292 : 173, 37, 120, 16, ClientEvents.vt("DEPARTAMENTOS"), b -> { casaTab = 3; rebuildWidgets(); }, casaTab == 3));
                if (casaTab == 2) casaTab = 0;   // (the pictures page is gone: they are bought in the shop and hung where you build)
                if (casaTab == 3) AptView.build(this);
                else if (casaTab == 2) {   // the pictures you bought: change their image, or buy another
                    JsonArray fr = NetClient.arr(NetClient.roomState, "frames");
                    for (int i = 0; i < Math.min(6, fr.size()); i++) { int idx = i; btn("CAMBIAR IMAGEN", 16 + (i % 3) * 192, 64 + (i / 3) * 118 + 96, 180, b -> { stayAt = Util.getMillis(); RoomScreen.pick(idx); }); }
                    int max = NetClient.i(NetClient.roomState, "max", 6), price = NetClient.i(NetClient.roomState, "price", Rooms.FRAME_PRICE);
                    if (fr.size() < max) primary("COMPRAR UN CUADRO · " + price + " DIAMANTES", 16, 304, 260, b -> { stayAt = Util.getMillis(); NetClient.send("shopBuy", java.util.Map.of("item", "foto")); });
                } else if (has && casaTab == 0) {
                    HouseView.ask(HouseView.lot, false);
                    if (HouseView.data != null && NetClient.i(HouseView.data, "lots", 1) > 1) {
                        addRenderableWidget(new NButton(210, 64, 18, 16, ClientEvents.vt("◀"), b -> HouseView.ask(HouseView.lot - 1, true), false).accent(YELLOW));   // (inside the view: they covered DEPARTAMENTOS)
                        addRenderableWidget(new NButton(230, 64, 18, 16, ClientEvents.vt("▶"), b -> HouseView.ask(HouseView.lot + 1, true), false).accent(YELLOW));
                    }
                    addRenderableWidget(new NButton(452, 37, 66, 16, ClientEvents.vt("RAYOS X"), b -> { HouseView.xray = !HouseView.xray; rebuildWidgets(); }, HouseView.xray).accent(RED));
                    addRenderableWidget(new NButton(522, 37, 62, 16, ClientEvents.vt("ACTUALIZAR"), b -> HouseView.ask(HouseView.lot, true), false).accent(BONE));
                    int op = NetClient.i(NetClient.me, "open", 1);   // who comes in: INVITADOS NADIE / AMIGOS / TODOS
                    String[] ops = {"NADIE", "AMIGOS", "TODOS"};
                    for (int i = 0; i < 3; i++) { int v = i; addRenderableWidget(new NButton(414 + i * 58, 284, 54, 16, ClientEvents.vt(ops[i]), b -> { send(NetworkMod.OPEN, "" + v); if (NetClient.me != null) NetClient.me.addProperty("open", v); rebuildWidgets(); }, op == i).accent(YELLOW)); }
                    int nx = NetClient.i(NetClient.me, "next", 0);   // growing and guests, on the first page: no need to look for them
                    if (nx > 0) addRenderableWidget(new NButton(356, 306, 132, 18, ClientEvents.vt("AGRANDAR · " + nx + " ◆"), b -> NetClient.send("houseUp", null), false).primary(YELLOW));
                    addRenderableWidget(new NButton(nx > 0 ? 492 : 356, 306, nx > 0 ? 92 : 228, 18, ClientEvents.vt("INVITADOS " + split(pi.myGuests()).size() + "/" + pi.limit() + " ›"), b -> { casaTab = 1; rebuildWidgets(); }, false).accent(YELLOW));
                    if (minecraft.level != null && minecraft.level.dimension() == Plots.WORLD) addRenderableWidget(new NButton(252, 64, 92, 16, ClientEvents.vt("IR A MI CASA"), b -> { NetClient.send("goHome", null); onClose(); }, false).primary(YELLOW));   // only in the city: from the pozo you come back by a terminal
                } else {   // LOTES E INVITADOS (0.73.3): for the guests above all: who comes in, who is in, who to add; no IR A MI CASA nor EL MAPA here
                int next = NetClient.i(NetClient.me, "next", 0);
                int hw = w / 2 - 6, rx = x + w / 2 + 6;
                if (!has) primary("ELEGIR DÓNDE EN EL MAPA", x, 204, w / 2 - 3, b -> minecraft.setScreen(new CityMapScreen()));
                else {
                    List<String> guests = split(pi.myGuests());
                    int op = NetClient.i(NetClient.me, "open", 1);
                    String[] ops = {"NADIE", "AMIGOS E INVITADOS", "TODOS"};
                    int[] ow = {hw / 4, hw / 2, hw / 4};
                    for (int i = 0, ox = x; i < 3; ox += ow[i], i++) { int v = i; addRenderableWidget(new NButton(ox, 96, ow[i] - 3, 16, ClientEvents.vt(ops[i]), b -> { send(NetworkMod.OPEN, "" + v); if (NetClient.me != null) NetClient.me.addProperty("open", v); rebuildWidgets(); }, op == i).accent(YELLOW)); }
                    for (int i = 0; i < Math.min(6, guests.size()); i++) { String n = guests.get(i); addRenderableWidget(new NButton(x + hw - 62, 134 + i * 20, 62, 16, ClientEvents.vt("QUITAR"), b -> send(NetworkMod.UNINVITE, n), false).accent(RED)); }
                    EditBox who = addRenderableWidget(new EditBox(font, x, 276, hw - 72, 18, Component.literal("invitado")));
                    who.setHint(ClientEvents.mono("nombre de usuario").withColor(MUTED));
                    who.setMaxLength(16);
                    btn("INVITAR", x + hw - 68, 276, 68, b -> { if (!who.getValue().isBlank()) send(NetworkMod.INVITE, who.getValue().trim()); });
                    List<String> sug = new ArrayList<>();   // one touch: your friends who are on, then whoever else is
                    String meName = minecraft.player.getGameProfile().getName();
                    for (var e : NetClient.arr(NetClient.social, "friends")) { String n = NetClient.s(e.getAsJsonObject(), "name", ""); if (NetClient.b(e.getAsJsonObject(), "online") && guests.stream().noneMatch(n::equalsIgnoreCase) && sug.stream().noneMatch(n::equalsIgnoreCase)) sug.add(n); }
                    for (var info : minecraft.getConnection().getOnlinePlayers()) { String n = info.getProfile().getName(); if (!n.equals(meName) && guests.stream().noneMatch(n::equalsIgnoreCase) && sug.stream().noneMatch(n::equalsIgnoreCase)) sug.add(n); }
                    for (int i = 0; i < Math.min(8, sug.size()); i++) { String n = sug.get(i); btn("+ " + n, rx + (i % 2) * (hw / 2), 96 + 20 * (i / 2), hw / 2 - 3, b -> send(NetworkMod.INVITE, n)); }
                    if (next > 0) btn("AGRANDAR MI LOTE · " + next + " DIAMANTES", rx, 286, hw, b -> NetClient.send("houseUp", null));
                }
                int j = 0;
                for (String host : split(pi.invitedTo())) if (j < 3) btn("VISITAR A " + host, x + w / 2 + 6, 204 + 20 * j++, w / 2 - 6, b -> send(NetworkMod.VISIT, host));
                }
            }
            case AMIGOS -> { if (clanPage) { clanInfo(FX, FW); clan(KX, FW); } else amigos(FX, FW); }   // two tabs: your friends, your clan
            case RANKING -> {
                addRenderableWidget(new NButton(108, 37, 76, 16, ClientEvents.vt("LA CIUDAD"), b -> { rankTab = 0; sectionAt = Util.getMillis(); rebuildWidgets(); }, rankTab != 4).accent(YELLOW));
                addRenderableWidget(new NButton(187, 37, 40, 16, ClientEvents.vt("VOS"), b -> { rankTab = 4; rebuildWidgets(); }, rankTab == 4).accent(YELLOW));
                addRenderableWidget(new NButton(230, 37, 72, 16, ClientEvents.vt("ACTUALIZAR"), b -> NetClient.send("rank", null), false).accent(BONE));
            }
            case AJUSTES -> {
                int y = 66;
                addRenderableWidget(new Toggle(x, y, w / 2 - 3, "GIFS ANIMADOS", Settings.gifs, v -> { Settings.gifs = v; Settings.save(); }));
                addRenderableWidget(new Toggle(x + w / 2 + 3, y, w / 2 - 3, "LUCES DE LA CIUDAD", Settings.cityLights, v -> { Settings.cityLights = v; Settings.save(); }));   // (the soft light of lamps and screens: off, the game runs lighter)
                addRenderableWidget(new Toggle(x, y + 20, w, "AMIGOS Y CLAN EN EL HUD", Settings.friendsHud, v -> { Settings.friendsHud = v; Settings.save(); }));
                addRenderableWidget(new Toggle(x, y + 40, w, "MARCADORES EN EL MUNDO", Settings.compass, v -> { Settings.compass = v; Settings.save(); }));
                addRenderableWidget(new Toggle(x, y + 60, w, "BALANCEO DE BRAZOS Y ARMAS", Settings.sway, v -> { Settings.sway = v; Settings.save(); }));
                addRenderableWidget(new Slider(x, y + 84, w, "ANIMACIONES EN PRIMERA PERSONA", 0, 1.5, Settings.anim, v -> Math.round(v * 100) + "%", v -> { Settings.anim = (float) v; Settings.save(); }).accent(SOFT));
                btn("OPCIONES DE MINECRAFT", x, y + 118, w / 2 - 3, b -> minecraft.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(this, minecraft.options)));
                btn("VER TUTORIALES DE NUEVO", x + w / 2 + 3, y + 118, w / 2 - 3, b -> {
                    for (String f : new String[]{"network-tutorial2.txt", "network-tutorial-casa2.txt", "network-tutorial-pozo.txt"}) try { Files.deleteIfExists(minecraft.gameDirectory.toPath().resolve(f)); } catch (Exception ignored) { }
                    NHud.step = -1; NHud.load();
                });
                if (ClientEvents.fpCore() != null) addRenderableWidget(new Toggle(x, y + 142, w, "VER TU CUERPO EN PRIMERA PERSONA", Settings.body, v -> { Settings.body = v; Settings.save(); ClientEvents.fpSet(v); }));
                for (int i = 0; i < StickerFx.KEYCOLS.length; i++) {   // one colour for everything: the keys (as the others see them), the interface, the logo
                    int col = 0xFF000000 | StickerFx.KEYCOLS[i], idx = i;
                    addRenderableWidget(new NButton(x + 110 + i * 22, y + 166, 18, 16, Component.empty(), b -> {
                        Ui.accent(col);
                        int look = minecraft.player == null ? 1 : StickerFx.LOOKS.getOrDefault(minecraft.player.getUUID(), 1);
                        NetClient.send("stLook", java.util.Map.of("v", look & ~(7 << 5) | idx << 5));
                        rebuildWidgets();
                    }, false).primary(col));
                }
            }
            case AYUDA -> {
                btn("TUTORIAL: DIAMANTES Y TU CASA", x, height - 44, w / 2 - 3, b -> minecraft.setScreen(new TutorialScreen()));
                btn("TUTORIAL: CÓMO VOLVER", x + w / 2 + 3, height - 44, w / 2 - 3, b -> minecraft.setScreen(new TutorialScreen(1)));
            }
            case ADMIN -> admin(x);
            default -> { }
        }
    }

    static boolean mine(NetworkMod.PlotInfo pi) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        return mc.level.dimension() == Plots.WORLD && pi.here() == NetworkMod.PlotInfo.HERE_OWNED && pi.host().equalsIgnoreCase(mc.player.getGameProfile().getName());
    }

    // ------------------------------------------------------------------ friends and clan

    /** AMIGOS on the notebook: two columns, friends on the left and the clan on the right. */
    static final int FX = 16, KX = 308, FW = 276;
    EditBox clanBox;
    int friendsTop() { return 94 + 20 * Math.min(2, NetClient.arr(NetClient.social, "requests").size()); }

    void amigos(int x, int w) {
        addRenderableWidget(new NButton(KX, 40, FW, 22, ClientEvents.vt(ChatScreen.unread() > 0 ? "CHATS · " + ChatScreen.unread() + " SIN LEER" : "CHATS"), b -> minecraft.setScreen(new ChatScreen()), false).primary(RED));   // (0.74) one to one, groups, the clan's
        ChatScreen.ask();
        nameBox = addRenderableWidget(new EditBox(font, x, 64, w - 84, 18, Component.literal("nombre")));
        nameBox.setHint(ClientEvents.mono("Nombre del jugador").withColor(MUTED));
        nameBox.setMaxLength(16);
        btn("AGREGAR", x + w - 80, 64, 80, b -> { if (!nameBox.getValue().isBlank()) { NetClient.send("friendAdd", java.util.Map.of("name", nameBox.getValue().trim())); nameBox.setValue(""); } });
        int y = 88;
        for (var e : NetClient.arr(NetClient.social, "requests")) {
            if (y > 108) break;
            String u = NetClient.s(e.getAsJsonObject(), "uuid", "");
            btn("ACEPTAR", x + w - 110, y, 70, b -> NetClient.send("friendAccept", java.util.Map.of("uuid", u)));
            btn("NO", x + w - 36, y, 36, b -> NetClient.send("friendDeny", java.util.Map.of("uuid", u)));
            y += 20;
        }
        JsonObject myClan = NetClient.obj(NetClient.social, "clan");
        java.util.Set<String> clanMates = new java.util.HashSet<>();
        if (myClan != null) for (var e : NetClient.arr(myClan, "members")) clanMates.add(NetClient.s(e.getAsJsonObject(), "uuid", ""));
        int fy = friendsTop(), skip = friendScroll = Math.max(0, Math.min(friendScroll, NetClient.arr(NetClient.social, "friends").size() - 1));
        for (var e : NetClient.arr(NetClient.social, "friends")) {
            if (skip-- > 0) continue;   // (the wheel moves the list)
            if (fy > 264) break;
            JsonObject o = e.getAsJsonObject();
            String u = NetClient.s(o, "uuid", "");
            Button loc = btn("UBICACIÓN", x + w - 128, fy, 74, b -> NetClient.send("sendLoc", java.util.Map.of("uuid", u)));
            loc.active = NetClient.b(o, "online");
            btn("QUITAR", x + w - 50, fy, 50, b -> NetClient.send("friendRemove", java.util.Map.of("uuid", u)));
            btn("CHAT", x + w - 170, fy, 38, b -> minecraft.setScreen(new ChatScreen(ChatScreen.dm(u))));   // (0.74)
            if (myClan != null && !clanMates.contains(u)) { String nm = NetClient.s(o, "name", ""); btn("AL CLAN", x + w - 228, fy, 54, b -> NetClient.send("clanInvite", java.util.Map.of("name", nm, "uuid", u))); }   // call a friend into your clan
            fy += 24;
        }
        java.util.Set<String> known = new java.util.HashSet<>();
        for (var e : NetClient.arr(NetClient.social, "friends")) known.add(NetClient.s(e.getAsJsonObject(), "name", "").toLowerCase());
        int n = 0;
        for (var info : minecraft.getConnection().getOnlinePlayers()) {
            String nm = info.getProfile().getName();
            if (nm.equals(minecraft.player.getGameProfile().getName()) || known.contains(nm.toLowerCase()) || n >= 3) continue;
            btn("+ " + nm, x + n * (w / 3), height - 28, w / 3 - 4, b -> NetClient.send("friendAdd", java.util.Map.of("name", nm)));
            n++;
        }
    }

    /** The clan's page, left side: what a clan is; and with one, its places, the diamonds towards 5 more, and who may come into its parcel. */
    void clanInfo(int x, int w) {
        JsonObject c = NetClient.obj(NetClient.social, "clan");
        if (c == null) return;
        btn("APORTAR 10 ◆", x, 132, 96, b -> NetClient.send("clanFund", java.util.Map.of("n", 10)));
        btn("APORTAR 1 ◆", x + 100, 132, 90, b -> NetClient.send("clanFund", java.util.Map.of("n", 1)));
        if (NetClient.obj(NetClient.me, "clanHome") == null) return;
        java.util.Set<String> in = new java.util.HashSet<>();
        for (var e : NetClient.arr(c, "members")) in.add(NetClient.s(e.getAsJsonObject(), "name", "").toLowerCase());
        int y = 196;
        for (var e : NetClient.arr(c, "guests")) {
            if (y > 236) break;
            String nm = e.getAsString();
            in.add(nm.toLowerCase());
            btn("SACAR", x + w - 50, y, 50, b -> NetClient.send("clanUnguest", java.util.Map.of("name", nm)));
            y += 20;
        }
        int n = 0;
        for (var info : minecraft.getConnection().getOnlinePlayers()) {
            String nm = info.getProfile().getName();
            if (in.contains(nm.toLowerCase()) || n >= 3) continue;
            btn("INVITAR " + nm, x + n * (w / 3), height - 28, w / 3 - 4, b -> NetClient.send("clanGuest", java.util.Map.of("name", nm)));
            n++;
        }
    }

    void clanInfoDraw(GuiGraphics g, float a) {
        JsonObject c = NetClient.obj(NetClient.social, "clan");
        int x = FX, w = FW;
        title(g, "CLAN", x, 42, 1.6f, TEXT, a);
        if (c == null) {
            String[] l = {"Un clan es un grupo de hasta 5 personas.", "", "· UNA PARCELA PARA TODOS: la compra uno, por 10 ◆,", "  y es de todos. Todos construyen adentro.", "· Cada cofre es de quien lo puso.", "· Cualquiera del clan invita gente a la parcela.", "· Comparten el mapa: marcas, dibujos e imágenes.", "", "PARA SER MÁS DE 5: junten 100 ◆ entre todos", "y entran 5 personas más. Y así cada vez."};
            for (int i = 0; i < l.length; i++) text(g, l[i], x, 70 + i * 13, l[i].startsWith("PARA") || l[i].startsWith("y entran") ? YELLOW : i == 0 ? TEXT : MUTED, a);
            return;
        }
        int col = 0xFF000000 | NetClient.i(c, "color", 0xF4F4F2), n = NetClient.arr(c, "members").size(), cap = NetClient.i(c, "cap", 5), pool = NetClient.i(c, "pool", 0), grow = Math.max(1, NetClient.i(c, "grow", 100));
        title(g, "LUGARES", x, 70, 1f, SOFT, a);
        text(g, "cuántas personas entran en el clan", x + 54, 71, MUTED, a);
        for (int i = 0; i < cap && i < 30; i++) { int sx = x + (i % 15) * 18, sy = 82 + (i / 15) * 12; g.fill(sx, sy, sx + 14, sy + 8, i < n ? alpha(col, a) : alpha(0xFF1C1C1C, a)); g.renderOutline(sx, sy, 14, 8, alpha(LINE, a)); }
        text(g, n + " de " + cap, x + w - 44, 70, TEXT, a);
        title(g, "PARA 5 PERSONAS MÁS · " + pool + " DE " + grow + " ◆", x, 108, 1f, SOFT, a);
        g.fill(x, 120, x + w, 126, alpha(0xFF1C1C1C, a));
        g.fill(x, 120, x + Math.round(w * Math.min(1f, pool / (float) grow)), 126, alpha(CYAN, a));
        text(g, "Los diamantes salen de lo que llevás encima.", x, 156, MUTED, a);
        var ch = NetClient.obj(me(), "clanHome");
        title(g, "INVITADOS A LA PARCELA DEL CLAN", x, 182, 1f, SOFT, a);
        if (ch == null) { text(g, "El clan todavía no tiene parcela: cuesta 10 ◆,", x, 198, MUTED, a); text(g, "la compra cualquiera y es de todos.", x, 210, MUTED, a); return; }
        int y = 200;
        JsonArray gs = NetClient.arr(c, "guests");
        for (var e : gs) { if (y > 240) break; text(g, e.getAsString(), x, y, TEXT, a); y += 20; }
        if (gs.isEmpty()) text(g, "Nadie todavía. Cualquiera del clan puede invitar.", x, 200, MUTED, a);
    }
    static JsonObject me() { return NetClient.me; }

    void clan(int x, int w) {
        JsonObject c = NetClient.obj(NetClient.social, "clan");
        if (c == null) {
            clanBox = addRenderableWidget(new EditBox(font, x, 64, w, 18, Component.literal("clan")));
            clanBox.setHint(ClientEvents.mono("Nombre del clan").withColor(MUTED));
            clanBox.setMaxLength(14);
            primary("FUNDAR CLAN", x, 152, w / 2, b -> { if (!clanBox.getValue().isBlank()) NetClient.send("clanCreate", java.util.Map.of("name", clanBox.getValue().trim(), "color", clanColor)); });
            int y = 198;
            for (var e : NetClient.arr(NetClient.social, "invites")) {
                if (y > height - 30) break;
                JsonObject o = e.getAsJsonObject();
                String id = NetClient.s(o, "id", "");
                btn("UNIRSE A " + NetClient.s(o, "name", "?"), x, y, w / 2, b -> NetClient.send("clanJoin", java.util.Map.of("id", id)));
                y += 22;
            }
            return;
        }
        boolean owner = NetClient.s(c, "owner", "").equals(minecraft.player.getUUID().toString());
        int y = 78;
        for (var e : NetClient.arr(c, "members")) {
            if (y > 226) break;
            JsonObject o = e.getAsJsonObject();
            String u = NetClient.s(o, "uuid", "");
            if (!u.equals(minecraft.player.getUUID().toString())) {
                Button loc = btn("UBICACIÓN", x + w - (owner ? 128 : 74), y, 74, b -> NetClient.send("sendLoc", java.util.Map.of("uuid", u)));
                loc.active = NetClient.b(o, "online");
                if (owner) btn("SACAR", x + w - 50, y, 50, b -> NetClient.send("clanKick", java.util.Map.of("uuid", u)));
            }
            y += 24;
        }
        java.util.Set<String> members = new java.util.HashSet<>();
        for (var e : NetClient.arr(c, "members")) members.add(NetClient.s(e.getAsJsonObject(), "name", "").toLowerCase());
        java.util.List<JsonObject> fr = new java.util.ArrayList<>();   // your friends, online first: the ones you can call in (no one else is suggested)
        for (var e : NetClient.arr(NetClient.social, "friends")) { JsonObject o = e.getAsJsonObject(); if (!members.contains(NetClient.s(o, "name", "").toLowerCase())) fr.add(o); }
        fr.sort((p1, p2) -> Boolean.compare(NetClient.b(p2, "online"), NetClient.b(p1, "online")));
        clanInvAt = Math.max(0, Math.min(clanInvAt, Math.max(0, fr.size() - 6)));
        int cw3 = (w - 40) / 3;
        for (int n = 0; n < 6 && clanInvAt + n < fr.size(); n++) {
            JsonObject o = fr.get(clanInvAt + n);
            String nm = NetClient.s(o, "name", "?"), u = NetClient.s(o, "uuid", "");
            btn("INVITAR " + nm, x + (n % 3) * (cw3 + 4), height - 76 + (n / 3) * 24, cw3, b -> NetClient.send("clanInvite", java.util.Map.of("name", nm, "uuid", u)));
        }
        if (fr.size() > 6) {
            btn("◀", x + w - 34, height - 76, 16, b -> { clanInvAt = Math.max(0, clanInvAt - 3); rebuildWidgets(); });
            btn("▶", x + w - 16, height - 76, 16, b -> { clanInvAt += 3; rebuildWidgets(); });
        }
        btn("SALIR DEL CLAN", x, height - 28, w / 3, b -> NetClient.send("clanLeave", null));
        var ch = NetClient.obj(NetClient.me, "clanHome");
        if (ch == null) btn("COMPRAR LA PARCELA DEL CLAN", x + w / 3 + 4, height - 28, w - w / 3 - 4, b -> { CityMapScreen.forClan = true; minecraft.setScreen(new CityMapScreen()); });
        else if (NetClient.i(ch, "next", 0) > 0) btn("MEJORAR LA DEL CLAN · " + NetClient.i(ch, "next", 0), x + w / 3 + 4, height - 28, w - w / 3 - 4, b -> NetClient.send("houseUp", java.util.Map.of("clan", true)));
    }

    // ------------------------------------------------------------------ admin

    static final java.util.Map<String, Integer> PENDING_SCREEN = new java.util.HashMap<>();

    void admin(int x) {
        int per = Math.max(1, (height - 150) / 20), pages = (CityPlan.SCREENS.size() + per - 1) / per;
        adminPage = Math.max(0, Math.min(adminPage, pages - 1));
        int y = 84;
        for (int i = adminPage * per; i < Math.min(CityPlan.SCREENS.size(), (adminPage + 1) * per); i++) {
            int idx = i;
            CityPlan.Spec sp = CityPlan.Spec.parse(NetClient.screens.get(Integer.toString(i)));
            btn("+IMG", x + 96, y, 30, b -> pickFor(idx));
            btn(CityPlan.FX[sp.fx()], x + 128, y, 50, b -> NetClient.send("adminScreenOpt", java.util.Map.of("idx", idx, "k", "fx")));
            addRenderableWidget(new NButton(x + 180, y, 30, 18, ClientEvents.vt("CHAT"), b -> NetClient.send("adminScreenOpt", java.util.Map.of("idx", idx, "k", "chat")), sp.chat()).accent(CYAN));
            addRenderableWidget(new NButton(x + 212, y, 30, 18, ClientEvents.vt("AZAR"), b -> NetClient.send("adminScreenOpt", java.util.Map.of("idx", idx, "k", "rand")), sp.rand()).accent(YELLOW));
            btn("IR", x + 244, y, 18, b -> { NetClient.send("adminGo", java.util.Map.of("idx", idx)); onClose(); });
            boolean lastNew = idx >= CityPlan.BASE && idx == CityPlan.SCREENS.size() - 1;
            Button r = btn("X", x + 264, y, 14, b -> { if (lastNew && !NetClient.screens.containsKey(Integer.toString(idx))) NetClient.send("adminDelLast", null); else NetClient.send("adminScreen", java.util.Map.of("idx", idx, "media", "")); });
            r.active = NetClient.screens.containsKey(Integer.toString(idx)) || lastNew;
            y += 20;
        }
        btn(LobbyFx.edit ? "DEJAR DE EDITAR" : "EDITAR CARTELES", x + 60, y + 4, 104, b -> { LobbyFx.edit = !LobbyFx.edit; onClose(); });
        btn("BANCO DE IMÁGENES", x + 168, y + 4, 110, b -> minecraft.setScreen(new BillboardScreen(-1)));
        if (pages > 1) {
            btn("◀", x, y + 4, 24, b -> { adminPage--; rebuildWidgets(); }).active = adminPage > 0;
            btn("▶", x + 28, y + 4, 24, b -> { adminPage++; rebuildWidgets(); }).active = adminPage < pages - 1;
        }
        int rx = x + 286, rw = Math.max(110, right() - rx);
        // try the game as a newcomer: start over, get diamonds to spend, come back to admin
        btn("DE CERO", x, height - 34, 72, b -> { NetClient.send("adminFresh", null); onClose(); });
        btn("+64 DIAM", x + 75, height - 34, 72, b -> NetClient.send("adminDiamonds", null));
        btn("MODO ADMIN", x + 150, height - 34, 72, b -> NetClient.send("adminStaff", null));
        btn("FALSOS", x + 225, height - 34, 50, b -> NetClient.send("adminFakes", null));
        btn("STICKERS", x + 278, height - 34, 60, b -> { StickerScreen.tab = StickerScreen.CREAR; minecraft.setScreen(new StickerScreen()); });
        if (rx + 110 > right()) return;
        led1 = addRenderableWidget(new EditBox(font, rx, 96, rw, 16, Component.literal("led1")));
        led1.setValue(NetClient.cfg.getOrDefault("led1", "RODSQUARE.ONLINE"));
        led1.setMaxLength(40);
        led2 = addRenderableWidget(new EditBox(font, rx, 116, rw, 16, Component.literal("led2")));
        led2.setValue(NetClient.cfg.getOrDefault("led2", "NETWORK"));
        led2.setMaxLength(40);
        btn("GUARDAR TEXTOS", rx, 136, rw, b -> {
            NetClient.send("adminCfg", java.util.Map.of("k", "led1", "v", led1.getValue()));
            NetClient.send("adminCfg", java.util.Map.of("k", "led2", "v", led2.getValue()));
        });
        String[][] toggles = {{"planes", "AVIONES"}, {"searchlights", "REFLECTORES"}, {"cars", "AUTOS"}, {"steam", "HUMO"}};
        for (int i = 0; i < toggles.length; i++) {
            String key = toggles[i][0];
            addRenderableWidget(new Toggle(rx, 174 + i * 17, rw, toggles[i][1], !"off".equals(NetClient.cfg.get(key)), v -> NetClient.send("adminCfg", java.util.Map.of("k", key, "v", v ? "on" : "off"))));
        }
        // the colours of THIS zone's map only (EL POZO, PARCELAS…)
        String zone = "@" + WorldMap.dim;
        int sy = 174 + toggles.length * 17 + 22;
        String[][] map = {{"mapHue", "TONO", "-180", "180", "0"}, {"mapSat", "SATURACIÓN", "0", "2", "1"}, {"mapCon", "CONTRASTE", "0", "2", "1"}};
        for (int i = 0; i < map.length; i++) {
            String key = map[i][0] + zone;
            double min = Double.parseDouble(map[i][2]), max = Double.parseDouble(map[i][3]);
            double v0 = parse(NetClient.cfg.get(key), Double.parseDouble(map[i][4]));
            boolean hue = i == 0;
            addRenderableWidget(new Slider(rx, sy + i * 22, rw, map[i][1], min, max, v0, v -> hue ? Math.round(v) + "°" : Math.round(v * 100) + "%",
                v -> mapCfg = new String[]{key, String.format(java.util.Locale.ROOT, "%.2f", v)}).accent(RED));
        }
    }

    static String[] mapCfg;   // sent when the slider is released, not on every drag step

    void adminText(GuiGraphics g, int x, float a) {
        text(g, "+IMG suma imágenes (se turnan) · efecto · CHAT · AZAR las mezcla · IR te lleva · X limpia o borra el último nuevo", x, 66, MUTED, a);
        int per = Math.max(1, (height - 150) / 20), y = 84;
        for (int i = adminPage * per; i < Math.min(CityPlan.SCREENS.size(), (adminPage + 1) * per); i++) {
            CityPlan.Screen s = CityPlan.SCREENS.get(i);
            String kind = CityPlan.name(i);
            CityPlan.Spec sp = CityPlan.Spec.parse(NetClient.screens.get(Integer.toString(i)));
            boolean custom = NetClient.screens.containsKey(Integer.toString(i));
            title(g, String.format("%02d", i), x, y + 5, 1f, custom ? RED : MUTED, a);
            String label = (kind.length() > 10 ? kind.substring(0, 9) + "…" : kind) + (sp.keys().isEmpty() ? "" : " ·" + sp.keys().size());
            text(g, label, x + 18, y + 5, custom ? TEXT : SOFT, a);
            y += 20;
        }
        int rx = x + 286;
        if (rx + 110 > right()) return;
        title(g, "TEXTOS LED", rx, 84, 1f, SOFT, a);
        title(g, "CIUDAD", rx, 162, 1f, SOFT, a);
        String zone = WorldMap.dim.contains("overworld") ? "EL EXTERIOR" : WorldMap.dim.contains("ciudad") ? "LA CIUDAD" : WorldMap.dim.isEmpty() ? "—" : "ESTA ZONA";
        title(g, "MAPA DE " + zone, rx, 174 + 4 * 17 + 8, 1f, SOFT, a);
    }

    static double parse(String s, double def) { try { return s == null ? def : Double.parseDouble(s); } catch (NumberFormatException e) { return def; } }

    /** Pick an image for city screen i: upload, then assign once the server has it. */
    void pickFor(int idx) {
        java.nio.file.Path p = Pick.file();
        if (p == null) { NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "ADMIN", "Sin diálogo de archivos en esta PC|Copiá la imagen a network-imagenes y usá el mapa.")); return; }
        try {
            String key = Images.importFile(p);
            PENDING_SCREEN.put(key, idx);
            Images.upload(key);
        } catch (Exception e) {
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "ADMIN", e.getMessage() == null ? "No se pudo abrir la imagen." : e.getMessage()));
        }
    }

    @Override
    boolean up(double mx, double my, int button) {
        if (mapCfg != null) { NetClient.send("adminCfg", java.util.Map.of("k", mapCfg[0], "v", mapCfg[1])); mapCfg = null; }
        HouseView.up();
        return super.up(mx, my, button);
    }

    @Override
    boolean dragged(double mx, double my, int b, double dx, double dy) {
        if (HouseView.dragging) { HouseView.drag(dx, dy); return true; }   // turning your house (MI CASA)
        return super.dragged(mx, my, b, dx, dy);
    }

    NButton addBtn(NButton b) { return addRenderableWidget(b); }
    <T extends net.minecraft.client.gui.components.AbstractWidget> T addBtn(T b) { return addRenderableWidget(b); }
    void reb() { rebuildWidgets(); }
    static int friendScroll;
    @Override
    boolean wheeled(double mx, double my, double sx, double sy) {
        if (selected == AMIGOS && !clanPage && mx < 300) { int was = friendScroll; friendScroll = Math.max(0, Math.min(NetClient.arr(NetClient.social, "friends").size() - 1, friendScroll + (sy > 0 ? -1 : 1))); if (was != friendScroll) rebuildWidgets(); return true; }
        if (selected == CASA && casaTab == 0 && HouseView.wheel(mx, my, sy)) return true;
        if (selected == CASA && casaTab == 3) { AptView.scroll = Math.max(0, AptView.scroll + (sy > 0 ? -1 : 1)); rebuildWidgets(); return true; }
        return super.wheeled(mx, my, sx, sy);
    }

    static List<String> split(String csv) { return csv.isEmpty() ? List.of() : Arrays.asList(csv.split(",")); }

    private void send(int id, String arg) {
        PacketDistributor.sendToServer(new NetworkMod.Action(id, arg));
        onClose();
    }

    // ------------------------------------------------------------------ drawing helpers

    void text(GuiGraphics g, String s, int x, int y, int color, float a) { g.drawString(font, ClientEvents.mono(s), x, y, alpha(color, a), false); }

    void title(GuiGraphics g, String s, int x, int y, float scale, int color, float a) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, ClientEvents.vt(s), 0, 0, alpha(color, a), false);
        g.pose().popPose();
    }

    /** Icon + big number + caption. */
    void tile(GuiGraphics g, Item icon, String value, String caption, int x, int y, int w, int accent, float a) {
        g.fill(x, y, x + w, y + 38, alpha(PANEL, a));
        g.renderOutline(x, y, w, 38, alpha(LINE, a));
        g.fill(x, y, x + 2, y + 38, alpha(accent, a));
        ClientEvents.icon(g, icon, x + 8, y + 11, 1f);
        title(g, value, x + 30, y + 6, 1.6f, accent, a);
        text(g, caption, x + 30, y + 25, MUTED, a);
    }

    @Override
    void backdrop(GuiGraphics g, int W, int H) {   // flat over the game: dark where the words are, the game beyond; the admin panel covers it all
        float in = easeOut((Util.getMillis() - openedAt) / 320f);
        if (selected == INICIO) for (int i = 0; i < 28; i++) g.fill(W * i / 52, 0, W * (i + 1) / 52, H, alpha(0xFF050505, in * 0.93f * (1 - i / 28f) * (1 - i / 64f)));
        else g.fill(0, 0, W, H, alpha(0xF2070707, in));
    }

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float in = easeOut((now - openedAt) / 320f), sec = easeOut((now - sectionAt) / 260f);
        boolean big = selected == INICIO;
        int x = cx(), slide = Math.round((1 - sec) * 10);
        if (flat()) {
            if (!big) { Loading.grain(g, width, height, 0.5f * in); g.fill(150, 0, 151, height, alpha(LINE, in)); }
            if (big) Brand.network(g, 20 + 75, 22, 150, in, 0); else Brand.network(g, 76, 22, 124, in, 0);
            g.fill(big ? 25 : 17, height - 23, big ? 31 : 23, height - 17, alpha(GREEN, in));   // live, next to the link
            if (big) return;
            String route = ClientEvents.route(minecraft);
            g.drawString(font, ClientEvents.vt(route), right() - font.width(ClientEvents.vt(route)), 14, alpha(SOFT, in), false);
            g.pose().pushPose();
            g.pose().translate(slide, 0, 0);
            title(g, SECTIONS[selected], x, 22, 2.6f, TEXT, sec);
            g.fill(x, 50, x + 28, 52, alpha(ACCENTS[selected], sec));
            content(g, x, mx, my, sec, now);
            g.pose().popPose();
            return;
        }
        // a page of the notebook: its screen, the header with the tabs, the page's name when no tab carries it
        g.fill(0, 0, VW, VH, 0xFF070707);
        for (int gx = 20; gx < VW; gx += 20) g.fill(gx, 0, gx + 1, VH, 0x08FFFFFF);
        for (int gy = 18; gy < VH; gy += 20) g.fill(0, gy, VW, gy + 1, 0x08FFFFFF);
        header(g, in);
        g.pose().pushPose();
        g.pose().translate(slide, 0, 0);
        if (selected != AMIGOS) { title(g, SECTIONS[selected], x, 40, 1.4f, TEXT, sec); g.fill(x, 54, x + 28, 55, alpha(ACCENTS[selected], sec)); }
        content(g, x, mx, my, sec, now);
        g.pose().popPose();
    }

    /** Bottom of the sidebar: your face, name and diamonds. */
    void avatarSmall(GuiGraphics g, float a) {
        if (minecraft.player == null) return;
        int y = height - 46;
        g.fill(10, y, 140, y + 36, alpha(PANEL, a));
        net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, MapData.skin(minecraft.player.getUUID().toString()), 16, y + 6, 24);
        title(g, minecraft.player.getGameProfile().getName().toUpperCase(), 46, y + 6, 1f, TEXT, a);
        ClientEvents.icon(g, Items.DIAMOND, 46, y + 18, 0.6f);
        text(g, String.valueOf(minecraft.player.getInventory().countItem(Items.DIAMOND)), 58, y + 21, CYAN, a);
        int risk = NHud.risk();
        if (risk > 0) text(g, risk + " sin guardar", 80, y + 21, RED, a);
    }

    void content(GuiGraphics g, int x, int mx, int my, float a, long now) {
        int y = 66, w = cw();
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        JsonObject me = NetClient.me;
        switch (selected) {
            case INICIO -> { }
            case POZO -> {
                text(g, "Bajás, juntás y volvés por una terminal prendida.", x, y, SOFT, a);
                text(g, "Lo que traés está SIN GUARDAR hasta que lo guardes en tu casa.", x, y + 11, MUTED, a);
                int tw = (w - 6) / 2, risk = NHud.risk();
                tile(g, Items.REDSTONE, String.valueOf(risk), "sin guardar ahora", x, y + 30, tw, risk > 0 ? RED : MUTED, a);
                tile(g, Items.CHEST, String.valueOf(NetClient.i(me, "exp", 0)), "viajes guardados", x + tw + 6, y + 30, tw, BONE, a);
                tile(g, Items.DIAMOND, String.valueOf(NetClient.i(me, "secured", 0)), "objetos guardados", x, y + 74, tw, CYAN, a);
                tile(g, Items.SKELETON_SKULL, String.valueOf(NetClient.i(me, "lost", 0)), "objetos perdidos", x + tw + 6, y + 74, tw, DANGER, a);
                title(g, "TUS TERMINALES · " + NetClient.pcs.size(), x, 232, 1.1f, BONE, a);
                for (int i = 0; i < Math.min(NetClient.pcs.size(), 4); i++) {
                    JsonObject o = NetClient.pcs.get(i).getAsJsonObject();
                    int ry = 250 + i * 20;
                    SpawnScreen.monitor(g, x, ry + 2, alpha(BONE, a));
                    title(g, "#" + NetClient.i(o, "num", 0), x + 20, ry + 4, 1.1f, TEXT, a);
                    text(g, NetClient.i(o, "x", 0) + ", " + NetClient.i(o, "z", 0), x + 74, ry + 5, MUTED, a);
                }
                if (NetClient.pcs.isEmpty()) text(g, "Ninguna todavía: en el exterior, seguí el pitido.", x, 252, MUTED, a);
            }
            case CASA -> {
                int lvl = NetClient.i(me, "level", 0), next = NetClient.i(me, "next", 0), nextArea = NetClient.i(me, "nextArea", 0), lotsN = NetClient.i(me, "lots", 1), size = NetClient.i(me, "size", 0);
                boolean has = pi.myLots() > 0;
                if (casaTab == 3) AptView.draw(this, g, mx, my, a, now);
                else if (casaTab == 2) {
                    JsonArray fr = NetClient.arr(NetClient.roomState, "frames");
                    for (int i = 0; i < Math.min(6, fr.size()); i++) {
                        int fx = 16 + (i % 3) * 192, fy = 64 + (i / 3) * 118;
                        String key = fr.get(i).getAsString();
                        g.fill(fx, fy, fx + 180, fy + 92, alpha(0xFF101010, a));
                        if (!key.isEmpty()) {   // the picture, whole, in its frame
                            float asp = Images.aspect(key), pw = Math.min(172, 84 * asp), ph = pw / asp;
                            g.pose().pushPose(); g.pose().translate(fx + 90 - pw / 2, fy + 46 - ph / 2, 0); Images.draw(g, key, pw, ph, 0, 1, 1, a); g.pose().popPose();
                        } else text(g, "sin imagen", fx + 62, fy + 42, MUTED, a);
                        g.renderOutline(fx, fy, 180, 92, alpha(LINE, a));
                        title(g, "CUADRO " + (i + 1), fx + 4, fy + 4, 1f, TEXT, a);
                    }
                    if (fr.isEmpty()) { title(g, "TODAVÍA NO TENÉS CUADROS", 16, 70, 1.4f, YELLOW, a); text(g, "Cuelgan en tu habitación con la imagen o el GIF que quieras.", 16, 92, SOFT, a); }
                    else text(g, "Soltá una imagen sobre esta pantalla para el último que tocaste.", 290, 309, MUTED, a);
                } else if (has && casaTab == 0) {   // the house itself
                    int rank = 1, houses = 0;
                    for (var e : NetClient.arr(me, "sizes")) { houses++; if (e.getAsInt() > size) rank++; }
                    HouseView.draw(g, 16, 60, 332, 264, mx, my, a, now);
                    HouseView.panel(g, 356, 60, 228, 220, mx, my, a, now, rank, houses);
                    text(g, "INVITADOS:", 356, 289, SOFT, a);
                } else {   // LOTES E INVITADOS: the guests
                int hw = w / 2 - 6, rx = x + w / 2 + 6;
                if (has) {
                    List<String> gl = split(pi.myGuests());
                    title(g, "INVITADOS · " + gl.size() + " DE " + pi.limit(), x, 62, 1.6f, YELLOW, a);
                    text(g, "Quién puede entrar a tu casa:", x, 82, SOFT, a);
                    title(g, "PUEDEN ENTRAR SIEMPRE", x, 120, 1f, SOFT, a);
                    for (int i = 0; i < Math.min(6, gl.size()); i++) { g.fill(x, 134 + i * 20, x + hw, 150 + i * 20, alpha(i % 2 == 0 ? 0xFF111111 : 0xFF0C0C0C, a)); title(g, gl.get(i).toUpperCase(), x + 6, 138 + i * 20, 1f, TEXT, a); }
                    if (gl.isEmpty()) { text(g, "Nadie todavía. Sumá a alguien con un toque", x, 138, MUTED, a); text(g, "o escribí su nombre acá abajo.", x, 150, MUTED, a); }
                    if (gl.size() > 6) text(g, "y " + (gl.size() - 6) + " más", x, 256, MUTED, a);
                    title(g, "INVITAR POR NOMBRE", x, 264, 1f, SOFT, a);
                    title(g, "SUMAR CON UN TOQUE", rx, 62, 1.6f, TEXT, a);
                    text(g, "tus amigos conectados y quien esté en el server", rx, 82, MUTED, a);
                    title(g, "TE INVITARON A SU CASA", rx, 190, 1f, SOFT, a);
                    if (split(pi.invitedTo()).isEmpty()) text(g, "Nadie todavía.", rx, 208, MUTED, a);
                    text(g, lotsN + (lotsN == 1 ? " lote" : " lotes") + " · " + size + " bloques" + (next > 0 ? "" : " · lotes completos"), rx, 272, MUTED, a);
                } else {
                    title(g, "SIN CASA TODAVÍA", x, y, 1.6f, YELLOW, a);
                    text(g, "Elegí dónde en el mapa: doble click en un lote libre. Cuesta " + Plots.HOME_PRICE + " DIAMANTES.", x, y + 18, SOFT, a);
                }
                }
            }
            case AMIGOS -> {
                if (!clanPage) {
                JsonArray friends = NetClient.arr(NetClient.social, "friends");
                title(g, "AMIGOS · " + friends.size(), FX, 42, 1.6f, TEXT, a);
                int ry = 88;
                for (var e : NetClient.arr(NetClient.social, "requests")) { if (ry > 108) break; title(g, NetClient.s(e.getAsJsonObject(), "name", "?").toUpperCase() + " QUIERE SER TU AMIGO", FX, ry + 5, 1f, CYAN, a); ry += 20; }
                int fy = friendsTop();
                int skip = friendScroll;
                for (var e : friends) { if (skip-- > 0) continue; if (fy > 264) break; person(g, e.getAsJsonObject(), FX, fy, a); fy += 24; }
                if (friendScroll > 0) text(g, "▲", FX + FW - 140, friendsTop() + 4, MUTED, a);
                if (friends.size() - friendScroll > (264 - friendsTop()) / 24 + 1) text(g, "▼ rueda: más", FX + 100, height - 24, MUTED, a);
                if (friends.isEmpty()) text(g, "Todavía no agregaste a nadie.", FX, friendsTop() + 4, MUTED, a);
                boolean others = false;   // somebody online who is not a friend yet: the buttons to add them are at the bottom
                for (var info : minecraft.getConnection().getOnlinePlayers()) {
                    String nm = info.getProfile().getName();
                    boolean known = nm.equals(minecraft.player.getGameProfile().getName());
                    for (var e : friends) known |= NetClient.s(e.getAsJsonObject(), "name", "").equalsIgnoreCase(nm);
                    others |= !known;
                }
                if (others) title(g, "CONECTADOS AHORA", FX, height - 40, 0.75f, MUTED, a);
                }
                if (clanPage) {
                g.fill(300, 44, 301, height - 10, alpha(LINE, a));
                clanInfoDraw(g, a);
                JsonObject c = NetClient.obj(NetClient.social, "clan");
                if (c == null) {
                    title(g, "FUNDÁ EL TUYO", KX, 42, 1.6f, TEXT, a);
                    title(g, "COLOR", KX, 94, 1f, SOFT, a);
                    for (int i = 0; i < Social.CLAN_COLORS.length; i++) {
                        int sx = KX + 40 + i * 18;
                        g.fill(sx, 90, sx + 14, 104, 0xFF000000 | Social.CLAN_COLORS[i]);
                        if (i == clanColor) g.renderOutline(sx - 2, 88, 18, 18, TEXT);
                    }
                    text(g, "Un clan comparte el mapa: imágenes, dibujos", KX, 112, MUTED, a);
                    text(g, "y marcas. Y pueden COMPRAR UNA PARCELA EN", KX, 124, YELLOW, a);
                    text(g, "CONJUNTO: todos construyen adentro.", KX, 136, YELLOW, a);
                    if (!NetClient.arr(NetClient.social, "invites").isEmpty()) title(g, "TE INVITARON", KX, 186, 1f, YELLOW, a);
                } else {
                    int col = 0xFF000000 | NetClient.i(c, "color", 0xF4F4F2);
                    g.fill(KX, 44, KX + 12, 56, col);
                    title(g, NetClient.s(c, "name", "CLAN"), KX + 18, 42, 1.6f, col, a);
                    var ch = NetClient.obj(me, "clanHome");
                    text(g, NetClient.arr(c, "members").size() + " de " + NetClient.i(c, "cap", 5) + " miembros · " + (ch != null ? "parcela de " + NetClient.i(ch, "size", 0) + " bloques" : "sin parcela todavía"), KX, 62, MUTED, a);
                    int my2 = 78;
                    for (var e : NetClient.arr(c, "members")) { if (my2 > 226) break; person(g, e.getAsJsonObject(), KX, my2, a); my2 += 24; }
                    title(g, "INVITÁ A TUS AMIGOS", KX, height - 90, 1f, SOFT, a);
                    if (NetClient.arr(NetClient.social, "friends").isEmpty()) text(g, "Agregá amigos en AMIGOS y aparecen acá para invitarlos.", KX, height - 74, MUTED, a);
                }
                }
            }
            case RANKING -> ranking(g, x, w, a);
            case AJUSTES -> { text(g, "TU COLOR", x, 66 + 170, SOFT, a); text(g, "Teclas, interfaz y logo: lo ven todos.", x, height - 24, MUTED, a); }
            case AYUDA -> {
                String[][] lines = {
                    {"N", "menú (también desde el inventario y con ESC)"}, {"M", "en la ciudad: el mapa de las casas · en el exterior: marcas y dibujos"},
                    {"PC", "en tu habitación: entrar a la ciudad, tus números y la tienda"},
                    {"EXTERIOR", "subite al ascensor del centro de la ciudad y elegí dónde salir"}, {"VOLVER", "buscá en el mapa una terminal prendida (3 min prendidas, 5 apagadas)"},
                    {"GUARDAR", "lo del exterior se guarda en tu casa"}, {"MORIR", "en el exterior perdés lo que no guardaste; volvés a tu habitación"},
                    {"CASA", "cuesta " + Plots.HOME_PRICE + "; arranca 8×8 y crece con cada mejora"}};
                for (int i = 0; i < lines.length; i++) {
                    int ry = y + i * 18;
                    g.fill(x, ry, x + 52, ry + 14, alpha(PANEL, a));
                    title(g, lines[i][0], x + 4, ry + 3, 1f, BONE, a);
                    text(g, lines[i][1], x + 60, ry + 3, SOFT, a);
                }
            }
            case ADMIN -> adminText(g, x, a);
            default -> { }
        }
    }

    /** A friend / clan member row: face, online dot, name and where they are. */
    void person(GuiGraphics g, JsonObject o, int x, int y, float a) {
        String u = NetClient.s(o, "uuid", "");
        boolean on = NetClient.b(o, "online");
        if (!u.isEmpty()) net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, MapData.skin(u), x, y, 18);
        g.fill(x + 14, y + 14, x + 19, y + 19, on ? GREEN : LINE);
        title(g, NetClient.s(o, "name", "?").toUpperCase(), x + 26, y + 1, 1.1f, on ? TEXT : MUTED, a);
        String dim = NetClient.s(o, "dim", "");
        String where = !on ? "desconectado" : (dim.contains("overworld") ? "en EL EXTERIOR" : dim.contains("ciudad") ? "en la ciudad" : dim.contains("lobby") ? "en su habitación" : "en otro lado");
        text(g, where, x + 26, y + 12, MUTED, a);
    }

    /** The ESC menu's home: four numbers (unsaved, saved diamonds, your house, terminals found). */
    void home(GuiGraphics g, int x, int y, int w, float a, long now) {
        int ty = y, tw = (w - 6) / 2;
        JsonObject me = NetClient.me;
        tile(g, Items.REDSTONE, String.valueOf(NHud.risk()), "sin guardar", x, ty, tw, NHud.risk() > 0 ? RED : MUTED, a);
        tile(g, Items.DIAMOND, String.valueOf(NetClient.i(me, "safe", 0)), "diamantes guardados", x + tw + 6, ty, tw, CYAN, a);
        tile(g, Items.OAK_DOOR, NetworkMod.clientPlot.myLots() > 0 ? String.valueOf(NetClient.i(me, "size", 0)) : "—", NetworkMod.clientPlot.myLots() > 0 ? "tu casa" : "sin casa: elegila en el mapa", x, ty + 44, tw, YELLOW, a);
        tile(g, Items.COMPASS, String.valueOf(NetClient.pcs.size()), "terminales descubiertas", x + tw + 6, ty + 44, tw, BONE, a);
    }

    /** RANKING: diamonds secured, deaths and house level for everyone; VOS: your own numbers. */
    /**
     * RANKING: the four lists side by side (diamonds kept, deaths, houses, trips), the first eight of each with a bar that
     * grows, and where you are in each; out of the first eight, your own row takes the last place. VOS: your own numbers.
     */
    void ranking(GuiGraphics g, int x, int w, float a) {
        int y = 88;
        if (rankTab == 4) {
            var st = minecraft.player.getStats();
            int tw = (w - 6) / 2;
            int ore = st.getValue(Stats.BLOCK_MINED.get(Blocks.DIAMOND_ORE)) + st.getValue(Stats.BLOCK_MINED.get(Blocks.DEEPSLATE_DIAMOND_ORE));
            tile(g, Items.CLOCK, String.format("%.1fh", st.getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 72000f), "jugadas", x, y, tw, TEXT, a);
            tile(g, Items.SKELETON_SKULL, String.valueOf(st.getValue(Stats.CUSTOM.get(Stats.DEATHS))), "muertes", x + tw + 6, y, tw, DANGER, a);
            tile(g, Items.IRON_SWORD, String.valueOf(st.getValue(Stats.CUSTOM.get(Stats.MOB_KILLS))), "mobs", x, y + 44, tw, TEXT, a);
            tile(g, Items.LEATHER_BOOTS, String.format("%.1fkm", st.getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM)) / 100000f), "caminados", x + tw + 6, y + 44, tw, TEXT, a);
            tile(g, Items.DIAMOND_ORE, String.valueOf(ore), "menas de diamante", x, y + 88, tw, CYAN, a);
            tile(g, Items.CHEST, String.valueOf(NetClient.i(NetClient.me, "exp", 0)), "viajes guardados", x + tw + 6, y + 88, tw, BONE, a);
            return;
        }
        long now = Util.getMillis();
        String[] keys = {"diamonds", "spent", "deaths", "level", "trips"}, names = {"DIAMANTES", "GASTADOS", "MUERTES", "CASAS", "VIAJES"}, what = {"encima y en cofres", "en total", "en el exterior", "bloques de casa", "completos"};
        int[] cols = {CYAN, 0xFFB06CFF, DANGER, YELLOW, BONE};
        Item[] icons = {Items.DIAMOND, Items.EMERALD, Items.SKELETON_SKULL, Items.OAK_DOOR, Items.CHEST};
        List<JsonObject> all = new ArrayList<>();
        for (var e : NetClient.rank) all.add(e.getAsJsonObject());
        int gap = 6, cw = (VW - 32 - 4 * gap) / 5, top = 62, ch = VH - top - 12;
        for (int c = 0; c < 5; c++) {
            String key = keys[c];
            int cx = 16 + c * (cw + gap), col = cols[c];
            float ca = a * easeOut((now - sectionAt - 80 * c) / 400f);
            card(g, cx, top, cw, ch, ca);
            g.fill(cx, top, cx + cw, top + 2, alpha(col, ca));
            if (ca > 0.5f) ClientEvents.icon(g, icons[c], cx + 6, top + 8, 0.75f);
            title(g, names[c], cx + 22, top + 9, 1.3f, col, ca);
            text(g, what[c], cx + 6, top + 26, MUTED, ca);
            List<JsonObject> rows = new ArrayList<>(all);
            rows.sort((p, q) -> Integer.compare(NetClient.i(q, key, 0), NetClient.i(p, key, 0)));
            int max = rows.isEmpty() ? 1 : Math.max(1, NetClient.i(rows.get(0), key, 0)), mine = -1;
            for (int i = 0; i < rows.size(); i++) if (NetClient.b(rows.get(i), "me")) mine = i;
            int[] pos = new int[rows.size()];   // the place of each: equal numbers share it, and with nothing yet there is no place
            for (int i = 0; i < rows.size(); i++) pos[i] = i > 0 && NetClient.i(rows.get(i), key, 0) == NetClient.i(rows.get(i - 1), key, 0) ? pos[i - 1] : i + 1;
            int shown = Math.min(9, rows.size());
            for (int i = 0; i < shown; i++) {
                int idx = i == shown - 1 && mine >= shown ? mine : i;
                JsonObject r = rows.get(idx);
                boolean me = idx == mine;
                int ry = top + 44 + i * 23, v = NetClient.i(r, key, 0);
                if (me) g.fill(cx + 2, ry - 3, cx + cw - 2, ry + 17, alpha(ACTIVE, ca));
                title(g, v == 0 ? "--" : String.format("%02d", pos[idx]), cx + 6, ry, 1f, v > 0 && pos[idx] == 1 ? col : MUTED, ca);
                String nm = NetClient.s(r, "name", "?").toUpperCase();
                title(g, nm.length() > 10 ? nm.substring(0, 9) + "…" : nm, cx + 24, ry, 1f, me ? YELLOW : TEXT, ca);
                String vs = String.valueOf(v);
                title(g, vs, cx + cw - 6 - width(vs, 1f), ry, 1f, col, ca);
                float grow = easeOut((now - sectionAt - 200 - 60 * i - 80 * c) / 600f);
                g.fill(cx + 6, ry + 12, cx + cw - 6, ry + 14, alpha(LINE, ca));
                g.fill(cx + 6, ry + 12, cx + 6 + Math.round((cw - 12) * grow * v / (float) max), ry + 14, alpha(col, ca * (me ? 1 : 0.65f)));
            }
            if (rows.isEmpty()) text(g, "Cargando…", cx + 6, top + 46, MUTED, ca);
            else text(g, mine < 0 ? rows.size() + " en la lista" : NetClient.i(rows.get(mine), key, 0) == 0 ? "vos: todavía en cero" : "vos: puesto " + pos[mine] + " de " + rows.size(), cx + 6, top + ch - 12, mine >= 0 ? SOFT : MUTED, ca);
        }
    }

    @Override
    boolean down(double mx, double my, int button) {
        if (selected == AMIGOS && clanPage && NetClient.obj(NetClient.social, "clan") == null) {
            for (int i = 0; i < Social.CLAN_COLORS.length; i++) {
                int sx = KX + i * 18;
                if (mx >= sx + 40 && mx < sx + 54 && my >= 90 && my < 104) { clanColor = i; click(); return true; }
            }
        }
        boolean used = super.down(mx, my, button);   // the buttons first; then the house (MI CASA): turn it, pick a chest
        if (!used && selected == CASA && casaTab == 0 && button == 0) used = HouseView.down(mx, my);
        return used;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientEvents.MENU.matches(key, scan) && !(getFocused() instanceof EditBox)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    static int clanInvAt;
    /** Lists change while the menu is open (a friend logs in, a clan invite arrives): redraw the buttons. */
    int lastSocial;

    @Override
    public void onFilesDrop(List<java.nio.file.Path> files) {
        if (selected == CASA && casaTab == 2 && !files.isEmpty()) { stayAt = Util.getMillis(); RoomScreen.use(files.get(0), RoomScreen.target >= 0 ? RoomScreen.target : NetClient.arr(NetClient.roomState, "frames").size() - 1); }
    }

    @Override
    public void tick() {
        super.tick();
        if (selected == ADMIN && NetClient.screens.hashCode() != seenScreens) { seenScreens = NetClient.screens.hashCode(); rebuildWidgets(); }
        if (selected == CASA && HouseView.stamp != seenHouse) { seenHouse = HouseView.stamp; rebuildWidgets(); }
        if (selected == CASA && casaTab == 2 && NetClient.arr(NetClient.roomState, "frames").size() != seenFrames) { seenFrames = NetClient.arr(NetClient.roomState, "frames").size(); rebuildWidgets(); }   // a new picture of the house: its buttons may change
        int h = NetClient.social.hashCode() * 31 + NetClient.pcs.hashCode();
        if (h != lastSocial && (selected == AMIGOS || selected == POZO) && !(getFocused() instanceof EditBox)) { lastSocial = h; rebuildWidgets(); }
        else lastSocial = h;
    }
}
