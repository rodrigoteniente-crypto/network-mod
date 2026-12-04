package com.rodsquare.network;

import java.util.Arrays;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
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

/** The NETWORK menu: paper-and-ink liminal style, avatar on the right, own world map with marks. */
public class MenuScreen extends Screen {
    static final int INICIO = 0, MAPA = 1, ECONOMIA = 2, PARCELAS = 3, RANKINGS = 4, STATS = 5, CLAN = 6, TIENDA = 7, AYUDA = 8;
    private static final String[] SECTIONS = {"INICIO", "MAPA", "ECONOMÍA", "PARCELAS", "RANKINGS", "ESTADÍSTICAS", "CLAN", "TIENDA", "AYUDA"};
    private static final Item[] ICONS = {Items.ENDER_EYE, Items.FILLED_MAP, Items.DIAMOND, Items.OAK_DOOR, Items.GOLD_INGOT, Items.CLOCK, Items.WHITE_BANNER, Items.EMERALD, Items.BOOK};
    private static int selected = 0;
    private static double mapX = Double.NaN, mapZ;
    private static float zoom = 1.5f;

    private final long openedAt = Util.getMillis();
    private long sectionAt = Util.getMillis();
    private boolean dragged;

    public MenuScreen() { super(Component.literal("NETWORK")); }

    int cx() { return 168; }
    int right() { return selected == MAPA ? width - 24 : width - 140; }

    private Button btn(String label, int x, int y, int w, Button.OnPress press) {
        return addRenderableWidget(new NButton(x, y, w, 18, ClientEvents.vt(label), press, false));
    }

    @Override
    protected void init() {
        for (int i = 0; i < SECTIONS.length; i++) {
            int idx = i;
            addRenderableWidget(new NButton(24, 56 + i * 20, 128, 17, ClientEvents.vt(SECTIONS[i]), b -> { selected = idx; sectionAt = Util.getMillis(); rebuildWidgets(); }, i == selected).icon(ICONS[i]));
        }
        int x = cx(), y = height - 46;
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        switch (selected) {
            case INICIO -> {
                btn("IR A MI PARCELA", x, y, 120, b -> send(NetworkMod.GO_PLOT, ""));
                btn("VOLVER A LA AZOTEA", x + 126, y, 130, b -> send(NetworkMod.GO_SPAWN, ""));
            }
            case ECONOMIA -> {
                btn("DEPOSITAR TODO", x, y, 120, b -> send(NetworkMod.DEPOSIT, ""));
                btn("RETIRAR 16", x + 126, y, 100, b -> send(NetworkMod.WITHDRAW, ""));
            }
            case MAPA -> {
                btn("CENTRAR EN MÍ", x, y, 110, b -> mapX = Double.NaN);
                btn("BORRAR MARCAS", x + 116, y, 110, b -> WorldMap.clearMarks());
            }
            case PARCELAS -> {
                btn("IR A MI PARCELA", x, 104, 150, b -> send(NetworkMod.GO_PLOT, ""));
                btn("AMPLIAR +5 INVITADOS", x, 126, 150, b -> send(NetworkMod.UPGRADE, ""));
                List<String> mine = split(pi.myGuests());
                int i = 0;
                for (var info : minecraft.getConnection().getOnlinePlayers()) {
                    String n = info.getProfile().getName();
                    if (n.equals(minecraft.player.getGameProfile().getName()) || i >= 6) continue;
                    boolean in = mine.stream().anyMatch(n::equalsIgnoreCase);
                    btn((in ? "QUITAR " : "INVITAR ") + n, x + 160, 104 + 22 * i++, 140, b -> send(in ? NetworkMod.UNINVITE : NetworkMod.INVITE, n));
                }
                int j = 0;
                for (String host : split(pi.invitedTo())) if (j < 3) btn("VISITAR A " + host, x, 158 + 22 * j++, 150, b -> send(NetworkMod.VISIT, host));
            }
            case STATS -> minecraft.getConnection().send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_STATS));
            default -> { }
        }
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
        g.renderOutline(x, y, 118, 34, alpha(RULE, a));
        ClientEvents.icon(g, icon, x + 6, y + 9, 1f);
        title(g, value, x + 28, y + 5, 1.5f, accent, a);
        text(g, caption, x + 28, y + 22, DIM, a);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float in = easeOut((now - openedAt) / 320f), sec = easeOut((now - sectionAt) / 260f);
        g.fillGradient(0, 0, width, height, alpha(0xF2E8DFCC, in), alpha(0xF2B9AD93, in));
        g.pose().pushPose();
        g.pose().translate(0, (1 - in) * 8, 0);

        g.drawString(font, ClientEvents.vt("RODSQUARE PRESENTA:"), 24, 12, DIM, false);
        title(g, "NETWORK", 24, 22, 2, INK, 1);
        String floor = String.format("PISO %02d  ·  %s", selected, ClientEvents.route(minecraft));
        g.drawString(font, ClientEvents.vt(floor), width - 24 - font.width(ClientEvents.vt(floor)), 14, INK, false);
        g.fill(24, 44, width - 24, 45, RULE);

        int x = cx(), slide = Math.round((1 - sec) * 10);
        g.fill(x - 10, 56, x - 9, height - 24, RULE);
        g.pose().pushPose();
        g.pose().translate(slide, 0, 0);
        title(g, SECTIONS[selected], x, 56, 1.6f, INK, sec);
        content(g, x, mx, my, sec, now);
        g.pose().popPose();

        if (selected != MAPA) avatar(g, mx, my, in);
        String foot = "N  CERRAR";
        g.drawString(font, ClientEvents.vt(foot), width - 24 - font.width(ClientEvents.vt(foot)), height - 18, DIM, false);
        super.render(g, mx, my, pt);
        g.pose().popPose();
    }

    /** Your character, following the mouse, sliding in from the right. */
    void avatar(GuiGraphics g, int mx, int my, float in) {
        if (minecraft.player == null) return;
        int x0 = width - 128 + Math.round((1 - in) * 40), y0 = 58, w = 104, h = 150;
        g.renderOutline(x0, y0, w, h, alpha(RULE, in));
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, x0, y0 + 4, x0 + w, y0 + h - 18, 52, 0.0625f, mx, my, minecraft.player);
        Component name = ClientEvents.vt(minecraft.player.getGameProfile().getName().toUpperCase());
        g.drawString(font, name, x0 + w / 2 - font.width(name) / 2, y0 + h - 14, alpha(INK, in), false);
        ClientEvents.icon(g, Items.DIAMOND, x0 + 6, y0 + h + 6, 0.75f);
        g.drawString(font, ClientEvents.mono(NetworkMod.clientBalance + " en el banco"), x0 + 20, y0 + h + 9, alpha(INK_CYAN, in), false);
    }

    void content(GuiGraphics g, int x, int mx, int my, float a, long now) {
        int y = 82, hand = minecraft.player == null ? 0 : minecraft.player.getInventory().countItem(Items.DIAMOND);
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        switch (selected) {
            case INICIO -> {
                text(g, "Bienvenido a NETWORK, la comunidad de rodsquare.", x, y, INK, a);
                tile(g, Items.DIAMOND, String.valueOf(NetworkMod.clientBalance), "en el banco", x, y + 18, INK_CYAN, a);
                tile(g, Items.DIAMOND, String.valueOf(hand), "en el inventario", x + 126, y + 18, INK_CYAN, a);
                tile(g, Items.OAK_DOOR, split(pi.myGuests()).size() + "/" + pi.limit(), "invitados", x, y + 58, INK_YELLOW, a);
                tile(g, Items.FILLED_MAP, String.valueOf(WorldMap.marksHere().size()), "marcas en el mapa", x + 126, y + 58, INK, a);
                text(g, "Desde la azotea, tirate a un pozo para entrar.", x, y + 104, DIM, a);
                text(g, "Blanco MUNDO · Amarillo PARCELAS · Rojo PVP", x, y + 116, DIM, a);
            }
            case MAPA -> map(g, x, mx, my, a);
            case ECONOMIA -> {
                tile(g, Items.DIAMOND, String.valueOf(NetworkMod.clientBalance), "en el banco", x, y, INK_CYAN, a);
                tile(g, Items.DIAMOND, String.valueOf(hand), "en el inventario", x + 126, y, INK_CYAN, a);
                String[][] rows = {
                    {"El diamante es la única moneda.", "Hay mucho menos que en vanilla: cada uno vale."},
                    {"Banco: depositá desde este menú.", "Lo del banco no se pierde si morís."},
                    {"Inventario: lo que llevás encima.", "Si morís, se cae como cualquier ítem."},
                    {"Se usa para ampliar tu parcela,", "y pronto para la tienda y los clanes."}};
                int ry = y + 44;
                for (String[] r : rows) {
                    ClientEvents.icon(g, Items.DIAMOND, x, ry, 0.6f);
                    text(g, r[0], x + 14, ry, INK, a);
                    text(g, r[1], x + 14, ry + 10, DIM, a);
                    ry += 26;
                }
            }
            case PARCELAS -> {
                text(g, "Tu sala de estar. Invitados: " + split(pi.myGuests()).size() + " / " + pi.limit(), x, y, INK, a);
                ClientEvents.icon(g, Items.DIAMOND, x + 152, 130, 0.6f);
                text(g, "16", x + 164, 131, INK_CYAN, a);
            }
            case RANKINGS -> {
                text(g, "Diamantes en el banco, top 10.", x, y, DIM, a);
                int i = 0;
                for (String row : split(NetworkMod.clientRanking)) {
                    String[] kv = row.split(":");
                    if (kv.length < 2) continue;
                    int ry = y + 18 + i * 15;
                    title(g, String.format("%02d  %s", i + 1, kv[0].toUpperCase()), x, ry, 1, i == 0 ? INK_YELLOW : INK, a);
                    ClientEvents.icon(g, Items.DIAMOND, x + 160, ry - 1, 0.6f);
                    text(g, kv[1], x + 174, ry, INK_CYAN, a);
                    g.fill(x, ry + 11, x + 220, ry + 12, alpha(RULE, a));
                    i++;
                }
                if (i == 0) text(g, "Todavía nadie depositó diamantes.", x, y + 18, DIM, a);
            }
            case STATS -> {
                var st = minecraft.player.getStats();
                Stat<?>[] s = {Stats.CUSTOM.get(Stats.PLAY_TIME), Stats.CUSTOM.get(Stats.DEATHS), Stats.CUSTOM.get(Stats.MOB_KILLS), Stats.CUSTOM.get(Stats.PLAYER_KILLS), Stats.CUSTOM.get(Stats.WALK_ONE_CM), Stats.BLOCK_MINED.get(Blocks.DEEPSLATE_DIAMOND_ORE)};
                int ore = st.getValue(Stats.BLOCK_MINED.get(Blocks.DIAMOND_ORE)) + st.getValue(s[5]);
                tile(g, Items.CLOCK, String.format("%.1fh", st.getValue(s[0]) / 72000f), "jugadas", x, y, INK, a);
                tile(g, Items.SKELETON_SKULL, String.valueOf(st.getValue(s[1])), "muertes", x + 126, y, INK_RED, a);
                tile(g, Items.IRON_SWORD, String.valueOf(st.getValue(s[2])), "mobs eliminados", x, y + 40, INK, a);
                tile(g, Items.CROSSBOW, String.valueOf(st.getValue(s[3])), "jugadores eliminados", x + 126, y + 40, INK_RED, a);
                tile(g, Items.LEATHER_BOOTS, String.format("%.1fkm", st.getValue(s[4]) / 100000f), "caminados", x, y + 80, INK, a);
                tile(g, Items.DIAMOND_ORE, String.valueOf(ore), "menas de diamante", x + 126, y + 80, INK_CYAN, a);
            }
            case CLAN -> text(g, "Clanes con territorio en el mapa: muy pronto.", x, y, DIM, a);
            case TIENDA -> text(g, "Skins y objetos por diamantes: muy pronto.", x, y, DIM, a);
            case AYUDA -> {
                String[] lines = {"N  abre y cierra este menú.", "E  sobre una escalera: sentarse.", "Azotea: tirate a un pozo para viajar.",
                    "Mapa: click marca, click en una marca la borra.", "Tus marcas aparecen en la brújula de arriba.", "Diamantes: mirá la sección ECONOMÍA."};
                for (int i = 0; i < lines.length; i++) text(g, lines[i], x, y + i * 14, i % 2 == 0 ? INK : DIM, a);
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ map

    int[] mapBox() { return new int[]{cx(), 78, right() - cx(), height - 78 - 54}; }

    void map(GuiGraphics g, int x, int mx, int my, float a) {
        int[] b = mapBox();
        if (!WorldMap.usable(minecraft)) {
            g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], 0xFF0B0B0B);
            Component c = ClientEvents.vt("EL MAPA NO EXISTE EN LA AZOTEA");
            g.drawString(font, c, b[0] + b[2] / 2 - font.width(c) / 2, b[1] + b[3] / 2 - 4, 0xFF9A9A96, false);
            return;
        }
        if (Double.isNaN(mapX)) { mapX = minecraft.player.getX(); mapZ = minecraft.player.getZ(); }
        WorldMap.draw(g, b[0], b[1], b[2], b[3], mapX, mapZ, zoom, true);
        g.renderOutline(b[0] - 1, b[1] - 1, b[2] + 2, b[3] + 2, INK);
        if (mx >= b[0] && my >= b[1] && mx < b[0] + b[2] && my < b[1] + b[3]) {
            int wx = (int) Math.floor(mapX + (mx - b[0] - b[2] / 2.0) / zoom), wz = (int) Math.floor(mapZ + (my - b[1] - b[3] / 2.0) / zoom);
            g.fill(mx, b[1], mx + 1, b[1] + b[3], 0x33FFFFFF);
            g.fill(b[0], my, b[0] + b[2], my + 1, 0x33FFFFFF);
            g.drawString(font, ClientEvents.mono(wx + ", " + wz), mx + 6, my + 6, 0xFFF4F4F2, true);
        }
        text(g, "Click: marcar  ·  Click en marca: borrar  ·  Rueda: zoom  ·  Arrastrar: mover", x, height - 26, DIM, a);
    }

    boolean inMap(double mx, double my) {
        int[] b = mapBox();
        return selected == MAPA && WorldMap.usable(minecraft) && mx >= b[0] && my >= b[1] && mx < b[0] + b[2] && my < b[1] + b[3];
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        dragged = false;
        return super.mouseClicked(mx, my, button) || inMap(mx, my);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (inMap(mx, my) && !dragged && button == 0) {
            int[] b = mapBox();
            int wx = (int) Math.floor(mapX + (mx - b[0] - b[2] / 2.0) / zoom), wz = (int) Math.floor(mapZ + (my - b[1] - b[3] / 2.0) / zoom);
            if (!WorldMap.removeNear(wx, wz, 6 / zoom + 1)) WorldMap.addMark(wx, wz);
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.4f, 0.5f));
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (inMap(mx, my)) { dragged = true; mapX -= dx / zoom; mapZ -= dy / zoom; return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (inMap(mx, my)) { zoom = Math.max(0.5f, Math.min(6f, zoom * (sy > 0 ? 1.25f : 0.8f))); return true; }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientEvents.MENU.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override
    public boolean isPauseScreen() { return false; }
}
