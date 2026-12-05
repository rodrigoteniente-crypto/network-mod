package com.rodsquare.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.file.Files;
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
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.network.PacketDistributor;

import static com.rodsquare.network.Ui.*;

/**
 * The N menu in the NETWORK identity: grain black, a sidebar with the logo and sections (red square on the active
 * one), content panels with one accent each. Every system is reachable from here: the pozo loop, the house,
 * friends and clan, crafting, the map, settings and, for staff, the city admin.
 */
public class MenuScreen extends Screen {
    static final int INICIO = 0, MAPA = 1, POZO = 2, PARCELAS = 3, AMIGOS = 4, CLAN = 5, FABRICAR = 6, ECONOMIA = 7, RANKINGS = 8,
        STATS = 9, TIENDA = 10, AJUSTES = 11, AYUDA = 12, ADMIN = 13;
    private static final String[] SECTIONS = {"INICIO", "MAPA", "EL POZO", "PARCELAS", "AMIGOS", "CLAN", "FABRICAR", "ECONOMÍA", "RANKINGS", "ESTADÍSTICAS", "TIENDA", "AJUSTES", "AYUDA", "ADMIN"};
    private static final Item[] ICONS = {Items.ENDER_EYE, Items.FILLED_MAP, Items.DIAMOND_PICKAXE, Items.OAK_DOOR, Items.PLAYER_HEAD, Items.WHITE_BANNER, Items.CRAFTING_TABLE,
        Items.DIAMOND, Items.GOLD_INGOT, Items.CLOCK, Items.EMERALD, Items.COMPARATOR, Items.BOOK, Items.COMMAND_BLOCK};
    private static final int[] ACCENTS = {RED, CYAN, BONE, YELLOW, CYAN, YELLOW, YELLOW, CYAN, YELLOW, BONE, GREEN, SOFT, BONE, RED};
    private static int selected = 0, adminPage = 0;
    static int clanColor = 0;

    private final long openedAt = Util.getMillis();
    private long sectionAt = Util.getMillis();
    EditBox nameBox, led1, led2;

    public MenuScreen() { super(Component.literal("NETWORK")); }

    static MenuScreen open(int section) { selected = section; return new MenuScreen(); }

    float k = 1;
    int realW, realH;

    int cx() { return 152; }
    int right() { return selected == INICIO || selected == ECONOMIA || selected == STATS ? width - 140 : width - 16; }
    boolean op() { return minecraft.player != null && minecraft.player.hasPermissions(2); }
    int count() { return op() ? SECTIONS.length : SECTIONS.length - 1; }

    Button btn(String label, int x, int y, int w, Button.OnPress press) {
        return addRenderableWidget(new NButton(x, y, w, 16, ClientEvents.vt(label), press, false).accent(ACCENTS[selected]));
    }

    Button primary(String label, int x, int y, int w, Button.OnPress press) {
        return addRenderableWidget(new NButton(x, y, w, 18, ClientEvents.vt(label), press, false).primary(ACCENTS[selected]));
    }

    @Override
    protected void init() {
        NHud.menuOpened(selected);
        realW = minecraft.getWindow().getGuiScaledWidth(); realH = minecraft.getWindow().getGuiScaledHeight();
        k = Math.min(1f, Math.min(realW / 600f, realH / 340f));
        width = Math.round(realW / k); height = Math.round(realH / k);
        if (selected == ADMIN && !op()) selected = INICIO;
        for (int i = 0; i < count(); i++) {
            int idx = i;
            addRenderableWidget(new NButton(10, 62 + i * 18, 126, 16, ClientEvents.vt(SECTIONS[i]), b -> {
                if (idx == MAPA) { minecraft.setScreen(new MapScreen()); return; }
                if (idx == FABRICAR) { minecraft.setScreen(new CraftScreen()); return; }
                selected = idx; sectionAt = Util.getMillis(); rebuildWidgets();
            }, i == selected).icon(ICONS[i]).accent(ACCENTS[i]));
        }
        int x = cx(), y = 84;
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        boolean lobbyOrPlots = minecraft.level.dimension() == Lobby.WORLD || minecraft.level.dimension() == Plots.WORLD;
        switch (selected) {
            case INICIO -> {
                int by = height - 70;
                Button pozo = primary("ENTRAR AL POZO", x, by, 140, b -> send(NetworkMod.GO_WORLD, ""));
                pozo.active = lobbyOrPlots;
                btn(pi.myLots() > 0 ? "IR A MI CASA" : "ELEGIR MI CASA", x + 146, by + 1, 120, b -> send(NetworkMod.GO_PLOT, ""));
                btn("VOLVER A LA CIUDAD", x, by + 22, 140, b -> send(NetworkMod.GO_SPAWN, ""));
                btn("AMIGOS", x + 146, by + 22, 58, b -> { selected = AMIGOS; rebuildWidgets(); });
                btn("MAPA", x + 208, by + 22, 58, b -> minecraft.setScreen(new MapScreen()));
            }
            case POZO -> {
                int by = 186;
                Button sec = primary("ASEGURAR BOTÍN · 5 ◆", x, by, 160, b -> { NetClient.send("secure", null); onClose(); });
                sec.active = mine(pi) && NHud.risk() > 0;
                Button go = btn("ENTRAR AL POZO", x + 166, by + 1, 120, b -> send(NetworkMod.GO_WORLD, ""));
                go.active = lobbyOrPlots;
                JsonArray pcs = NetClient.pcs;
                for (int i = 0; i < Math.min(pcs.size(), 6); i++) {
                    JsonObject o = pcs.get(i).getAsJsonObject();
                    long key = NetClient.l(o, "key", 0);
                    boolean fav = NetClient.b(o, "fav");
                    addRenderableWidget(new NButton(x + 200, 226 + i * 18, 90, 16, ClientEvents.vt(fav ? "★ FAVORITA" : "☆ FAVORITA"), b -> NetClient.send("pcFav", java.util.Map.of("key", key)), fav).accent(YELLOW));
                }
            }
            case PARCELAS -> {
                boolean has = pi.myLots() > 0;
                btn(has ? "IR A MI CASA" : "IR A ELEGIR CASA", x, 84 + 60, 150, b -> send(NetworkMod.GO_PLOT, ""));
                if (pi.here() == NetworkMod.PlotInfo.HERE_BUYABLE) btn("COMPRAR ESTE LOTE", x, 84 + 78, 150, b -> send(NetworkMod.BUY_LOT, ""));
                if (has) {
                    int next = NetClient.i(NetClient.me, "next", 0);
                    Button up = primary(next > 0 ? "MEJORAR CASA · " + next + " ◆" : "CASA AL MÁXIMO", x, 84 + 96, 150, b -> { NetClient.send("houseUp", null); });
                    up.active = next > 0 && mine(pi);
                }
                btn("VER TUTORIAL", x, 84 + 118, 150, b -> minecraft.setScreen(new TutorialScreen()));
                List<String> guests = split(pi.myGuests());
                int i = 0;
                if (has) for (var info : minecraft.getConnection().getOnlinePlayers()) {
                    String n = info.getProfile().getName();
                    if (n.equals(minecraft.player.getGameProfile().getName()) || i >= 6) continue;
                    boolean in = guests.stream().anyMatch(n::equalsIgnoreCase);
                    btn((in ? "QUITAR " : "INVITAR ") + n, x + 176, 162 + 18 * i++, 140, b -> send(in ? NetworkMod.UNINVITE : NetworkMod.INVITE, n));
                }
                int j = 0;
                for (String host : split(pi.invitedTo())) if (j < 3) btn("VISITAR A " + host, x, 230 + 18 * j++, 150, b -> send(NetworkMod.VISIT, host));
            }
            case AMIGOS -> amigos(x);
            case CLAN -> clan(x);
            case STATS -> minecraft.getConnection().send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_STATS));
            case AJUSTES -> {
                int w = Math.min(260, right() - x);
                addRenderableWidget(new Toggle(x, y, w, "GIFS ANIMADOS EN EL MAPA Y LA CIUDAD", Settings.gifs, v -> { Settings.gifs = v; Settings.save(); }));
                addRenderableWidget(new Toggle(x, y + 18, w, "AMIGOS Y CLAN EN EL HUD", Settings.friendsHud, v -> { Settings.friendsHud = v; Settings.save(); }));
                addRenderableWidget(new Toggle(x, y + 36, w, "MARCADORES EN EL MUNDO", Settings.compass, v -> { Settings.compass = v; Settings.save(); }));
                addRenderableWidget(new Toggle(x, y + 54, w, "BALANCEO DE BRAZOS Y ARMAS", Settings.sway, v -> { Settings.sway = v; Settings.save(); }));
                addRenderableWidget(new Slider(x, y + 76, w, "ANIMACIONES EN PRIMERA PERSONA", 0, 1.5, Settings.anim, v -> Math.round(v * 100) + "%", v -> { Settings.anim = (float) v; Settings.save(); }).accent(SOFT));
                btn("OPCIONES DE MINECRAFT", x, y + 106, 150, b -> minecraft.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(this, minecraft.options)));
                btn("REINICIAR TUTORIALES", x + 156, y + 106, 130, b -> {
                    for (String f : new String[]{"network-tutorial.txt", "network-tutorial-casa.txt"}) try { Files.deleteIfExists(minecraft.gameDirectory.toPath().resolve(f)); } catch (Exception ignored) { }
                    NHud.step = -1; NHud.load();
                });
            }
            case AYUDA -> btn("VER TUTORIAL DE PARCELAS", x, height - 60, 170, b -> minecraft.setScreen(new TutorialScreen()));
            case ADMIN -> admin(x);
            default -> { }
        }
    }

    static boolean mine(NetworkMod.PlotInfo pi) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        return mc.level.dimension() == Plots.WORLD && pi.here() == NetworkMod.PlotInfo.HERE_OWNED && pi.host().equalsIgnoreCase(mc.player.getGameProfile().getName());
    }

    // ------------------------------------------------------------------ friends

    void amigos(int x) {
        nameBox = addRenderableWidget(new EditBox(font, x, 84, 150, 16, Component.literal("nombre")));
        nameBox.setHint(ClientEvents.mono("Nombre del jugador").withColor(MUTED));
        nameBox.setMaxLength(16);
        btn("AGREGAR", x + 156, 84, 70, b -> { if (!nameBox.getValue().isBlank()) { NetClient.send("friendAdd", java.util.Map.of("name", nameBox.getValue().trim())); nameBox.setValue(""); } });
        int y = 120;
        for (var e : NetClient.arr(NetClient.social, "requests")) {
            JsonObject o = e.getAsJsonObject();
            String u = NetClient.s(o, "uuid", "");
            btn("ACEPTAR", x + 150, y, 60, b -> NetClient.send("friendAccept", java.util.Map.of("uuid", u)));
            btn("NO", x + 214, y, 30, b -> NetClient.send("friendDeny", java.util.Map.of("uuid", u)));
            y += 18;
            if (y > 160) break;
        }
        int fy = 186;
        for (var e : NetClient.arr(NetClient.social, "friends")) {
            if (fy > height - 40) break;
            JsonObject o = e.getAsJsonObject();
            String u = NetClient.s(o, "uuid", "");
            boolean on = NetClient.b(o, "online");
            int bx = right() - 196;
            Button loc = btn("UBICACIÓN", bx, fy, 70, b -> NetClient.send("sendLoc", java.util.Map.of("uuid", u)));
            loc.active = on;
            Button map = btn("VER", bx + 74, fy, 40, b -> {
                MapData.Track t = MapData.TRACKS.get(u);
                if (t != null && t.dim.equals(WorldMap.dim)) { MapScreen.camXT = t.x; MapScreen.camZT = t.z; }
                minecraft.setScreen(new MapScreen());
            });
            map.active = on;
            btn("QUITAR", bx + 118, fy, 52, b -> NetClient.send("friendRemove", java.util.Map.of("uuid", u)));
            fy += 20;
        }
        // quick add: people online who aren't friends yet
        int qx = x, qy = height - 30, n = 0;
        java.util.Set<String> known = new java.util.HashSet<>();
        for (var e : NetClient.arr(NetClient.social, "friends")) known.add(NetClient.s(e.getAsJsonObject(), "name", "").toLowerCase());
        for (var info : minecraft.getConnection().getOnlinePlayers()) {
            String nm = info.getProfile().getName();
            if (nm.equals(minecraft.player.getGameProfile().getName()) || known.contains(nm.toLowerCase()) || n >= 4) continue;
            btn("+ " + nm, qx + n * 92, qy, 88, b -> NetClient.send("friendAdd", java.util.Map.of("name", nm)));
            n++;
        }
    }

    // ------------------------------------------------------------------ clan

    void clan(int x) {
        JsonObject c = NetClient.obj(NetClient.social, "clan");
        if (c == null) {
            nameBox = addRenderableWidget(new EditBox(font, x, 84, 150, 16, Component.literal("clan")));
            nameBox.setHint(ClientEvents.mono("Nombre del clan").withColor(MUTED));
            nameBox.setMaxLength(14);
            primary("FUNDAR CLAN", x, 128, 150, b -> { if (!nameBox.getValue().isBlank()) NetClient.send("clanCreate", java.util.Map.of("name", nameBox.getValue().trim(), "color", clanColor)); });
            int y = 172;
            for (var e : NetClient.arr(NetClient.social, "invites")) {
                JsonObject o = e.getAsJsonObject();
                String id = NetClient.s(o, "id", "");
                btn("UNIRSE A " + NetClient.s(o, "name", "?"), x, y, 150, b -> NetClient.send("clanJoin", java.util.Map.of("id", id)));
                y += 18;
                if (y > height - 30) break;
            }
            return;
        }
        boolean owner = NetClient.s(c, "owner", "").equals(minecraft.player.getUUID().toString());
        int y = 120;
        for (var e : NetClient.arr(c, "members")) {
            if (y > height - 70) break;
            JsonObject o = e.getAsJsonObject();
            String u = NetClient.s(o, "uuid", "");
            boolean me = u.equals(minecraft.player.getUUID().toString());
            int bx = right() - 150;
            if (!me) {
                Button loc = btn("UBICACIÓN", bx, y, 70, b -> NetClient.send("sendLoc", java.util.Map.of("uuid", u)));
                loc.active = NetClient.b(o, "online");
                if (owner) btn("EXPULSAR", bx + 74, y, 70, b -> NetClient.send("clanKick", java.util.Map.of("uuid", u)));
            }
            y += 20;
        }
        int n = 0;
        java.util.Set<String> members = new java.util.HashSet<>();
        for (var e : NetClient.arr(c, "members")) members.add(NetClient.s(e.getAsJsonObject(), "name", "").toLowerCase());
        for (var info : minecraft.getConnection().getOnlinePlayers()) {
            String nm = info.getProfile().getName();
            if (members.contains(nm.toLowerCase()) || n >= 4) continue;
            btn("INVITAR " + nm, x + n * 104, height - 50, 100, b -> NetClient.send("clanInvite", java.util.Map.of("name", nm)));
            n++;
        }
        btn("SALIR DEL CLAN", x, height - 30, 110, b -> NetClient.send("clanLeave", null)).active = true;
    }

    // ------------------------------------------------------------------ admin

    static final java.util.Map<String, Integer> PENDING_SCREEN = new java.util.HashMap<>();

    void admin(int x) {
        int per = Math.max(1, (height - 210) / 18), pages = (CityPlan.SCREENS.size() + per - 1) / per;
        adminPage = Math.max(0, Math.min(adminPage, pages - 1));
        int y = 84;
        for (int i = adminPage * per; i < Math.min(CityPlan.SCREENS.size(), (adminPage + 1) * per); i++) {
            int idx = i;
            btn("IMAGEN", x + 170, y, 54, b -> pickFor(idx));
            Button r = btn("RESTAURAR", x + 228, y, 66, b -> NetClient.send("adminScreen", java.util.Map.of("idx", idx, "media", "")));
            r.active = NetClient.screens.containsKey(Integer.toString(idx));
            y += 18;
        }
        if (pages > 1) {
            btn("◀", x, y + 2, 20, b -> { adminPage--; rebuildWidgets(); }).active = adminPage > 0;
            btn("▶", x + 24, y + 2, 20, b -> { adminPage++; rebuildWidgets(); }).active = adminPage < pages - 1;
        }
        int rx = x + 310, rw = Math.max(120, right() - rx);
        if (rx + 120 > right()) return;
        led1 = addRenderableWidget(new EditBox(font, rx, 96, rw, 14, Component.literal("led1")));
        led1.setValue(NetClient.cfg.getOrDefault("led1", "RODSQUARE.ONLINE"));
        led1.setMaxLength(40);
        led2 = addRenderableWidget(new EditBox(font, rx, 126, rw, 14, Component.literal("led2")));
        led2.setValue(NetClient.cfg.getOrDefault("led2", "NETWORK"));
        led2.setMaxLength(40);
        btn("GUARDAR TEXTOS", rx, 144, rw, b -> {
            NetClient.send("adminCfg", java.util.Map.of("k", "led1", "v", led1.getValue()));
            NetClient.send("adminCfg", java.util.Map.of("k", "led2", "v", led2.getValue()));
        });
        String[][] toggles = {{"planes", "AVIONES"}, {"searchlights", "REFLECTORES"}, {"cars", "AUTOS"}, {"steam", "HUMO DE ALCANTARILLAS"}};
        for (int i = 0; i < toggles.length; i++) {
            String key = toggles[i][0];
            addRenderableWidget(new Toggle(rx, 172 + i * 16, rw, toggles[i][1], !"off".equals(NetClient.cfg.get(key)), v -> NetClient.send("adminCfg", java.util.Map.of("k", key, "v", v ? "on" : "off"))));
        }
        int sy = 172 + toggles.length * 16 + 8;
        String[][] map = {{"mapHue", "TONO DEL MAPA", "-180", "180", "0"}, {"mapSat", "SATURACIÓN DEL MAPA", "0", "2", "1"}, {"mapCon", "CONTRASTE DEL MAPA", "0", "2", "1"}};
        for (int i = 0; i < map.length; i++) {
            String key = map[i][0];
            double min = Double.parseDouble(map[i][2]), max = Double.parseDouble(map[i][3]);
            double v0 = parse(NetClient.cfg.get(key), Double.parseDouble(map[i][4]));
            addRenderableWidget(new Slider(rx, sy + i * 22, rw, map[i][1], min, max, v0, v -> key.equals("mapHue") ? Math.round(v) + "°" : Math.round(v * 100) + "%",
                v -> mapCfg = new String[]{key, String.format(java.util.Locale.ROOT, "%.2f", v)}).accent(RED));
        }
    }

    static String[] mapCfg;   // sent when the slider is released, not on every drag step

    static double parse(String s, double def) { try { return s == null ? def : Double.parseDouble(s); } catch (NumberFormatException e) { return def; } }

    /** Pick an image for city screen i: upload, then assign once the server has it. */
    void pickFor(int idx) {
        java.nio.file.Path p = Pick.file();
        if (p == null) { minecraft.setScreen(new MapScreen()); NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "ADMIN", "Sin diálogo de archivos en esta PC|Copiá la imagen a network-imagenes y probá de nuevo.")); return; }
        try {
            String key = Images.importFile(p);
            PENDING_SCREEN.put(key, idx);
            Images.upload(key);
        } catch (Exception e) {
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "ADMIN", e.getMessage() == null ? "No se pudo abrir la imagen." : e.getMessage()));
        }
    }

    @Override
    public boolean mouseReleased(double rx, double ry, int button) {
        if (mapCfg != null) { NetClient.send("adminCfg", java.util.Map.of("k", mapCfg[0], "v", mapCfg[1])); mapCfg = null; }
        return super.mouseReleased(rx / k, ry / k, button);
    }

    static List<String> split(String csv) { return csv.isEmpty() ? List.of() : Arrays.asList(csv.split(",")); }

    private void send(int id, String arg) {
        PacketDistributor.sendToServer(new NetworkMod.Action(id, arg));
        onClose();
    }

    // ------------------------------------------------------------------ render

    void text(GuiGraphics g, String s, int x, int y, int color, float a) { g.drawString(font, ClientEvents.mono(s), x, y, alpha(color, a), false); }

    void title(GuiGraphics g, String s, int x, int y, float scale, int color, float a) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, ClientEvents.vt(s), 0, 0, alpha(color, a), false);
        g.pose().popPose();
    }

    /** Icon + big number + caption: the building block for economy and stats. */
    void tile(GuiGraphics g, Item icon, String value, String caption, int x, int y, int accent, float a) {
        g.fill(x, y, x + 118, y + 34, alpha(PANEL, a));
        g.renderOutline(x, y, 118, 34, alpha(LINE, a));
        g.fill(x, y, x + 2, y + 34, alpha(accent, a));
        ClientEvents.icon(g, icon, x + 7, y + 9, 1f);
        title(g, value, x + 28, y + 5, 1.5f, accent, a);
        text(g, caption, x + 28, y + 22, MUTED, a);
    }

    @Override
    public void render(GuiGraphics g, int rmx, int rmy, float pt) {
        int mx = Math.round(rmx / k), my = Math.round(rmy / k);
        g.pose().pushPose();
        g.pose().scale(k, k, 1);
        draw(g, mx, my, pt);
        g.pose().popPose();
    }

    void draw(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float in = easeOut((now - openedAt) / 320f), sec = easeOut((now - sectionAt) / 260f);
        g.fill(0, 0, width, height, alpha(0xF2070707, in));
        Loading.grain(g, width, height, 0.5f * in);
        // sidebar: logo and route
        g.fill(0, 0, 144, height, alpha(SIDEBAR, in));
        g.fill(144, 0, 145, height, alpha(LINE, in));
        g.drawString(font, ClientEvents.vt("RODSQUARE PRESENTA:"), 10, 10, alpha(MUTED, in), false);
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, in);
        g.blit(ClientEvents.LOGO, 10, 22, 124, 35, 0, 0, 600, 170, 600, 170);
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        g.drawString(font, ClientEvents.vt("N  CERRAR"), 10, height - 14, alpha(MUTED, in), false);
        g.pose().pushPose();
        g.pose().translate(0, (1 - in) * 8, 0);
        String route = ClientEvents.route(minecraft);
        g.drawString(font, ClientEvents.vt(route), width - 16 - font.width(ClientEvents.vt(route)), 14, alpha(SOFT, in), false);
        int x = cx(), slide = Math.round((1 - sec) * 10);
        g.pose().pushPose();
        g.pose().translate(slide, 0, 0);
        title(g, SECTIONS[selected], x, 22, 2.4f, TEXT, sec);
        g.fill(x, 48, x + 24, 50, alpha(ACCENTS[selected], sec));
        content(g, x, mx, my, sec, now);
        g.pose().popPose();
        if (selected == INICIO || selected == ECONOMIA || selected == STATS) avatar(g, mx, my, in);
        super.render(g, mx, my, pt);
        g.pose().popPose();
    }

    /** Your character, following the mouse, sliding in from the right. */
    void avatar(GuiGraphics g, int mx, int my, float in) {
        if (minecraft.player == null) return;
        int x0 = width - 128 + Math.round((1 - in) * 40), y0 = 62, w = 112, h = 156;
        g.fill(x0, y0, x0 + w, y0 + h, alpha(PANEL, in));
        g.renderOutline(x0, y0, w, h, alpha(LINE, in));
        g.pose().pushPose();
        g.pose().scale(1 / k, 1 / k, 1);   // the entity renderer scissors in real screen pixels
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, Math.round(x0 * k), Math.round((y0 + 4) * k), Math.round((x0 + w) * k), Math.round((y0 + h - 18) * k),
            Math.round(54 * k), 0.0625f, mx * k, my * k, minecraft.player);
        g.pose().popPose();
        Component name = ClientEvents.vt(minecraft.player.getGameProfile().getName().toUpperCase());
        g.drawString(font, name, x0 + w / 2 - font.width(name) / 2, y0 + h - 14, alpha(TEXT, in), false);
        ClientEvents.icon(g, Items.DIAMOND, x0 + 6, y0 + h + 6, 0.75f);
        g.drawString(font, ClientEvents.mono(minecraft.player.getInventory().countItem(Items.DIAMOND) + " diamantes"), x0 + 20, y0 + h + 9, alpha(CYAN, in), false);
        int risk = NHud.risk();
        if (risk > 0) g.drawString(font, ClientEvents.mono(risk + " en riesgo"), x0 + 20, y0 + h + 21, alpha(RED, in), false);
    }

    void row(GuiGraphics g, String a, String b, int x, int y, int accent, float al) {
        g.fill(x, y + 2, x + 4, y + 6, alpha(accent, al));
        text(g, a, x + 10, y, TEXT, al);
        text(g, b, x + 10, y + 10, MUTED, al);
    }

    void content(GuiGraphics g, int x, int mx, int my, float a, long now) {
        int y = 60, hand = minecraft.player == null ? 0 : minecraft.player.getInventory().countItem(Items.DIAMOND);
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        JsonObject me = NetClient.me;
        switch (selected) {
            case INICIO -> home(g, x, y, a, now);
            case POZO -> {
                text(g, "Todo lo que encontrás en el pozo está EN RIESGO hasta que lo asegures en tu casa.", x, y, SOFT, a);
                int risk = NHud.risk();
                tile(g, Items.REDSTONE, String.valueOf(risk), "en riesgo ahora", x, y + 16, risk > 0 ? RED : MUTED, a);
                tile(g, Items.CHEST, String.valueOf(NetClient.i(me, "exp", 0)), "expediciones", x + 124, y + 16, BONE, a);
                tile(g, Items.SHIELD, String.valueOf(NetClient.i(me, "secured", 0)), "objetos asegurados", x, y + 56, BONE, a);
                tile(g, Items.SKELETON_SKULL, String.valueOf(NetClient.i(me, "lost", 0)), "objetos perdidos", x + 124, y + 56, RED, a);
                text(g, mine(pi) ? "Estás en tu casa: podés asegurar." : "Para asegurar: andá a tu casa (5 diamantes).", x, y + 100, mine(pi) ? GREEN : MUTED, a);
                title(g, "TERMINALES DESCUBIERTAS · " + NetClient.pcs.size(), x, y + 150, 1f, BONE, a);
                for (int i = 0; i < Math.min(NetClient.pcs.size(), 6); i++) {
                    JsonObject o = NetClient.pcs.get(i).getAsJsonObject();
                    int ry = y + 166 + i * 18;
                    SpawnScreen.monitor(g, x, ry + 1, alpha(BONE, a));
                    title(g, "#" + NetClient.i(o, "num", 0), x + 20, ry + 3, 1f, TEXT, a);
                    text(g, NetClient.i(o, "x", 0) + ", " + NetClient.i(o, "z", 0), x + 70, ry + 4, MUTED, a);
                }
                if (NetClient.pcs.isEmpty()) text(g, "Ninguna todavía: en el pozo, seguí el pitido.", x, y + 166, MUTED, a);
            }
            case PARCELAS -> {
                int lvl = NetClient.i(me, "level", 0);
                if (pi.myLots() > 0) {
                    int house = NetClient.i(me, "house", 0);
                    title(g, (house > 0 ? "CASA " + String.format("%02d", house) : "TU CASA") + " · NIVEL " + lvl, x, y, 1.4f, YELLOW, a);
                    text(g, pi.myLots() + " de " + NetClient.i(me, "maxLots", 1) + " lotes · invitados " + split(pi.myGuests()).size() + " de " + pi.limit()
                        + " · diamantes asegurados: " + NetClient.i(me, "safe", 0), x, y + 16, SOFT, a);
                    int next = NetClient.i(me, "next", 0);
                    text(g, next > 0 ? "Nivel " + (lvl + 1) + ": " + next + " diamantes ASEGURADOS y " + (lvl + 1) + " expediciones aseguradas (llevás " + NetClient.i(me, "exp", 0) + ")."
                        : "Llegaste al nivel máximo.", x, y + 28, MUTED, a);
                    if (!mine(pi)) text(g, "Para mejorar tenés que estar adentro de tu casa.", x, y + 128 + 34, MUTED, a);
                    if (!split(pi.myGuests()).isEmpty() || minecraft.getConnection().getOnlinePlayers().size() > 1) title(g, "INVITADOS", x + 176, y + 84, 1f, SOFT, a);
                } else {
                    title(g, "SIN CASA TODAVÍA", x, y, 1.4f, YELLOW, a);
                    text(g, "En PARCELAS hay 30 casas en venta (bandera amarilla). La primera cuesta " + Plots.HOME_PRICE + " diamantes.", x, y + 16, SOFT, a);
                    text(g, "Entrá a la que quieras y mantené E adentro para comprarla.", x, y + 28, MUTED, a);
                }
            }
            case AMIGOS -> {
                text(g, "Agregá por nombre. Tus amigos ven dónde estás y pueden mandarte su ubicación.", x, y + 8, MUTED, a);
                int ry = 120;
                JsonArray req = NetClient.arr(NetClient.social, "requests");
                if (!req.isEmpty()) title(g, "SOLICITUDES", x, 106, 1f, CYAN, a);
                for (var e : req) { if (ry > 160) break; title(g, NetClient.s(e.getAsJsonObject(), "name", "?").toUpperCase(), x, ry + 4, 1f, TEXT, a); ry += 18; }
                title(g, "AMIGOS · " + NetClient.arr(NetClient.social, "friends").size(), x, 172, 1f, SOFT, a);
                int fy = 186;
                for (var e : NetClient.arr(NetClient.social, "friends")) {
                    if (fy > height - 40) break;
                    JsonObject o = e.getAsJsonObject();
                    person(g, o, x, fy, a);
                    fy += 20;
                }
                if (NetClient.arr(NetClient.social, "friends").isEmpty()) text(g, "Todavía no agregaste a nadie.", x, 188, MUTED, a);
                if (minecraft.getConnection().getOnlinePlayers().size() > 1) title(g, "CONECTADOS AHORA", x, height - 44, 1f, MUTED, a);
            }
            case CLAN -> {
                JsonObject c = NetClient.obj(NetClient.social, "clan");
                if (c == null) {
                    text(g, "Un clan comparte el mapa: imágenes, dibujos y marcas, sincronizados.", x, y + 8, MUTED, a);
                    title(g, "COLOR", x, 106, 1f, SOFT, a);
                    for (int i = 0; i < Social.CLAN_COLORS.length; i++) {
                        int sx = x + 40 + i * 14;
                        g.fill(sx, 104, sx + 12, 116, 0xFF000000 | Social.CLAN_COLORS[i]);
                        if (i == clanColor) g.renderOutline(sx - 2, 102, 16, 16, TEXT);
                    }
                    if (!NetClient.arr(NetClient.social, "invites").isEmpty()) title(g, "INVITACIONES", x, 158, 1f, YELLOW, a);
                } else {
                    int col = 0xFF000000 | NetClient.i(c, "color", 0xF4F4F2);
                    g.fill(x, y + 4, x + 10, y + 14, col);
                    title(g, NetClient.s(c, "name", "CLAN"), x + 16, y + 2, 1.6f, col, a);
                    text(g, NetClient.arr(c, "members").size() + " miembros · comparten imágenes, dibujos y marcas del mapa", x, y + 24, MUTED, a);
                    int ry = 120;
                    for (var e : NetClient.arr(c, "members")) {
                        if (ry > height - 70) break;
                        person(g, e.getAsJsonObject(), x, ry, a);
                        ry += 20;
                    }
                }
            }
            case ECONOMIA -> {
                tile(g, Items.DIAMOND, String.valueOf(hand), "en tu inventario", x, y, CYAN, a);
                tile(g, Items.GRASS_BLOCK, String.valueOf(pi.myLots()), pi.myLots() == 1 ? "lote tuyo" : "lotes tuyos", x + 124, y, YELLOW, a);
                String[][] rows = {
                    {"El diamante es la única moneda.", "Son mucho más raros que en vanilla: cada uno vale."},
                    {"Lo que juntás en el pozo está EN RIESGO.", "Asegurarlo en tu casa cuesta " + Loot.FEE + " diamantes."},
                    {"Tu casa cuesta " + Plots.HOME_PRICE + ". Cada lote vecino, " + Plots.LOT_PRICE + ".", "Mejorar la casa: 10, 20, 40, 80… en diamantes asegurados."},
                    {"Si morís en el pozo, lo no asegurado se cae.", "Lo asegurado vuelve con vos."}};
                int ry = y + 46;
                for (String[] r : rows) { ClientEvents.icon(g, Items.DIAMOND, x, ry, 0.6f); text(g, r[0], x + 14, ry, TEXT, a); text(g, r[1], x + 14, ry + 10, MUTED, a); ry += 26; }
            }
            case RANKINGS -> {
                text(g, "Los dueños con más lotes en la ciudad.", x, y, MUTED, a);
                int i = 0;
                for (String r : split(NetworkMod.clientRanking)) {
                    String[] kv = r.split(":");
                    if (kv.length < 2) continue;
                    int ry = y + 18 + i * 16;
                    title(g, String.format("%02d  %s", i + 1, kv[0].toUpperCase()), x, ry, 1.1f, i == 0 ? YELLOW : TEXT, a);
                    ClientEvents.icon(g, Items.GRASS_BLOCK, x + 170, ry - 1, 0.6f);
                    text(g, kv[1] + " lotes", x + 184, ry, YELLOW, a);
                    g.fill(x, ry + 12, x + 240, ry + 13, alpha(LINE, a));
                    i++;
                }
                if (i == 0) text(g, "Todavía nadie compró su casa.", x, y + 18, MUTED, a);
            }
            case STATS -> {
                var st = minecraft.player.getStats();
                Stat<?>[] s = {Stats.CUSTOM.get(Stats.PLAY_TIME), Stats.CUSTOM.get(Stats.DEATHS), Stats.CUSTOM.get(Stats.MOB_KILLS), Stats.CUSTOM.get(Stats.PLAYER_KILLS), Stats.CUSTOM.get(Stats.WALK_ONE_CM), Stats.BLOCK_MINED.get(Blocks.DEEPSLATE_DIAMOND_ORE)};
                int ore = st.getValue(Stats.BLOCK_MINED.get(Blocks.DIAMOND_ORE)) + st.getValue(s[5]);
                tile(g, Items.CLOCK, String.format("%.1fh", st.getValue(s[0]) / 72000f), "jugadas", x, y, TEXT, a);
                tile(g, Items.SKELETON_SKULL, String.valueOf(st.getValue(s[1])), "muertes", x + 124, y, RED, a);
                tile(g, Items.IRON_SWORD, String.valueOf(st.getValue(s[2])), "mobs eliminados", x, y + 40, TEXT, a);
                tile(g, Items.CROSSBOW, String.valueOf(st.getValue(s[3])), "jugadores eliminados", x + 124, y + 40, RED, a);
                tile(g, Items.LEATHER_BOOTS, String.format("%.1fkm", st.getValue(s[4]) / 100000f), "caminados", x, y + 80, TEXT, a);
                tile(g, Items.DIAMOND_ORE, String.valueOf(ore), "menas de diamante", x + 124, y + 80, CYAN, a);
                tile(g, Items.CHEST, String.valueOf(NetClient.i(me, "exp", 0)), "expediciones aseguradas", x, y + 120, BONE, a);
                tile(g, Items.COMPASS, String.valueOf(NetClient.pcs.size()), "terminales", x + 124, y + 120, BONE, a);
            }
            case TIENDA -> text(g, "Skins y objetos por diamantes: muy pronto.", x, y, MUTED, a);
            case AJUSTES -> text(g, "Se guardan en esta PC.", x, height - 30, MUTED, a);
            case AYUDA -> {
                String[] lines = {"N  abre y cierra este menú.  M  el mapa.  K  fabricar.", "E  mantené: comprar una casa o asegurar el botín en la tuya.", "E  sobre una escalera: sentarse. Sobre una terminal: usarla.",
                    "Callejón: tirate al pozo para bajar; las puertas llevan a PVP y PARCELAS.", "Mapa: click marca, arrastrá imágenes del PC, lápiz y goma con pixelado.",
                    "Lo del pozo está EN RIESGO hasta asegurarlo (5 diamantes) en tu casa.", "Las terminales pitan cerca: descubrilas y quedan como spawnpoint.", "Desde una terminal descubierta volvés a NETWORK sin morir."};
                for (int i = 0; i < lines.length; i++) text(g, lines[i], x, y + i * 14, i % 2 == 0 ? TEXT : SOFT, a);
            }
            case ADMIN -> {
                text(g, "Carteles de la ciudad: imagen o GIF para todos. Se guarda en el servidor.", x, y + 8, MUTED, a);
                int per = Math.max(1, (height - 210) / 18), yy = 84;
                for (int i = adminPage * per; i < Math.min(CityPlan.SCREENS.size(), (adminPage + 1) * per); i++) {
                    CityPlan.Screen s = CityPlan.SCREENS.get(i);
                    String kind = switch (s.kind()) { case CityPlan.WAVE -> "ONDAS"; case CityPlan.MOSAIC -> "MOSAICO"; case CityPlan.TEXT -> "LED " + s.text(); case CityPlan.DEST -> "DESTINO " + s.text(); default -> "LOGO"; };
                    boolean custom = NetClient.screens.containsKey(Integer.toString(i));
                    title(g, String.format("%02d", i), x, yy + 4, 1f, custom ? RED : MUTED, a);
                    text(g, (kind.length() > 18 ? kind.substring(0, 17) + "…" : kind), x + 20, yy + 4, custom ? TEXT : SOFT, a);
                    yy += 18;
                }
                int rx = x + 310;
                if (rx + 120 <= right()) {
                    title(g, "TEXTOS LED", rx, 84, 1f, SOFT, a);
                    title(g, "", rx, 114, 1f, SOFT, a);
                    title(g, "CIUDAD", rx, 162, 1f, SOFT, a);
                }
            }
            default -> { }
        }
    }

    /** A friend / clan member row: face, online dot, name and where they are. */
    void person(GuiGraphics g, JsonObject o, int x, int y, float a) {
        String u = NetClient.s(o, "uuid", "");
        boolean on = NetClient.b(o, "online");
        if (!u.isEmpty()) net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, MapData.skin(u), x, y, 14);
        g.fill(x + 11, y + 11, x + 15, y + 15, on ? GREEN : LINE);
        title(g, NetClient.s(o, "name", "?").toUpperCase(), x + 20, y + 1, 1f, on ? TEXT : MUTED, a);
        String dim = NetClient.s(o, "dim", "");
        String where = !on ? "desconectado" : (dim.contains("overworld") ? "EL POZO" : dim.contains("parcelas") ? "PARCELAS" : dim.contains("lobby") ? "LA CIUDAD" : "OTRO") + "  " + NetClient.i(o, "x", 0) + ", " + NetClient.i(o, "z", 0);
        text(g, where, x + 20, y + 10, MUTED, a);
    }

    /** INICIO: hello, the six-step loop with a diamond travelling through it, and where you stand. */
    void home(GuiGraphics g, int x, int y, float a, long now) {
        text(g, "Hola, " + minecraft.player.getGameProfile().getName() + ". Así funciona NETWORK:", x, y, SOFT, a);
        String[] steps = TutorialScreen.LOOP;
        Item[] icons = {Items.COMPASS, Items.CHEST, Items.DIAMOND, Items.ENDER_PEARL, Items.SHIELD, Items.OAK_DOOR};
        int w = Math.min(64, (right() - x) / 6 - 4), top = y + 16;
        float cyc = (now % 9000) / 1500f;
        int cur = (int) cyc;
        for (int i = 0; i < 6; i++) {
            int bx = x + i * (w + 4);
            boolean on = i == cur;
            g.fill(bx, top, bx + w, top + 46, alpha(on ? ACTIVE : PANEL, a));
            g.renderOutline(bx, top, w, 46, alpha(on ? BONE : LINE, a));
            float bob = on ? (float) Math.sin(now / 160.0) * 1.5f : 0;
            ClientEvents.icon(g, icons[i], bx + w / 2 - 8, Math.round(top + 6 + bob), 1f);
            String s = steps[i];
            float sc = Math.min(1f, (w - 4) / (float) font.width(ClientEvents.vt(s)));
            g.pose().pushPose();
            g.pose().translate(bx + w / 2f - font.width(ClientEvents.vt(s)) * sc / 2, top + 30, 0);
            g.pose().scale(sc, sc, 1);
            g.drawString(font, ClientEvents.vt(s), 0, 0, alpha(on ? TEXT : MUTED, a), false);
            g.pose().popPose();
        }
        float f = cyc - cur;   // the diamond hops to the next step
        int dx = x + cur * (w + 4) + w - 10 + Math.round(easeOut(f) * (w + 4)) - (cur == 5 ? Math.round(easeOut(f) * 6 * (w + 4)) : 0);
        ClientEvents.icon(g, Items.DIAMOND, dx, top - 8 - Math.round((float) Math.sin(f * Math.PI) * 8), 0.6f);
        int ty = top + 58;
        JsonObject me = NetClient.me;
        tile(g, Items.REDSTONE, String.valueOf(NHud.risk()), "en riesgo", x, ty, NHud.risk() > 0 ? RED : MUTED, a);
        tile(g, Items.CHEST, String.valueOf(NetClient.i(me, "exp", 0)), "expediciones", x + 124, ty, BONE, a);
        tile(g, Items.OAK_DOOR, "NV " + NetClient.i(me, "level", 0), NetworkMod.clientPlot.myLots() > 0 ? "tu casa" : "sin casa", x, ty + 40, YELLOW, a);
        tile(g, Items.COMPASS, String.valueOf(NetClient.pcs.size()), "terminales", x + 124, ty + 40, BONE, a);
    }

    @Override
    public boolean mouseClicked(double rx, double ry, int button) {
        double mx = rx / k, my = ry / k;
        if (selected == CLAN && NetClient.obj(NetClient.social, "clan") == null) {
            for (int i = 0; i < Social.CLAN_COLORS.length; i++) {
                int sx = cx() + 40 + i * 14;
                if (mx >= sx && mx < sx + 12 && my >= 104 && my < 116) { clanColor = i; click(); return true; }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double rx, double ry, int button, double dx, double dy) { return super.mouseDragged(rx / k, ry / k, button, dx / k, dy / k); }

    @Override
    public boolean mouseScrolled(double rx, double ry, double sx, double sy) { return super.mouseScrolled(rx / k, ry / k, sx, sy); }

    @Override
    public void mouseMoved(double rx, double ry) { super.mouseMoved(rx / k, ry / k); }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientEvents.MENU.matches(key, scan) && (getFocused() == null || !(getFocused() instanceof EditBox))) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    /** Lists change while the menu is open (a friend logs in, a clan invite arrives): redraw the buttons. */
    int lastSocial;

    @Override
    public void tick() {
        int h = NetClient.social.hashCode() * 31 + NetClient.pcs.hashCode();
        if (h != lastSocial && (selected == AMIGOS || selected == CLAN || selected == POZO) && (getFocused() == null || !(getFocused() instanceof EditBox))) { lastSocial = h; rebuildWidgets(); }
        else lastSocial = h;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override
    public boolean isPauseScreen() { return false; }
}
