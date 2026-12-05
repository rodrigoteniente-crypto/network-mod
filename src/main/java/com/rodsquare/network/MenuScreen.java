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

    static MenuScreen open(int section) { selected = section; return new MenuScreen(); }

    /** Layout is designed for at least 600x330 GUI units; on big GUI scales everything is drawn smaller to fit. */
    float k = 1;
    int realW, realH;

    int cx() { return 168; }
    int right() { return selected == MAPA ? width - 24 : width - 140; }

    private Button btn(String label, int x, int y, int w, Button.OnPress press) {
        return addRenderableWidget(new NButton(x, y, w, 18, ClientEvents.vt(label), press, false));
    }

    @Override
    protected void init() {
        NHud.menuOpened(selected);
        realW = minecraft.getWindow().getGuiScaledWidth(); realH = minecraft.getWindow().getGuiScaledHeight();
        k = Math.min(1f, Math.min(realW / 600f, realH / 330f));
        width = Math.round(realW / k); height = Math.round(realH / k);
        for (int i = 0; i < SECTIONS.length; i++) {
            int idx = i;
            addRenderableWidget(new NButton(24, 56 + i * 20, 128, 17, ClientEvents.vt(SECTIONS[i]), b -> { selected = idx; sectionAt = Util.getMillis(); rebuildWidgets(); }, i == selected).icon(ICONS[i]));
        }
        int x = cx(), y = height - 46;
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        switch (selected) {
            case INICIO -> {
                btn(pi.myLots() > 0 ? "IR A MI PARCELA" : "ELEGIR MI LOTE", x, y, 130, b -> send(NetworkMod.GO_PLOT, ""));
                btn("VOLVER A LA CIUDAD", x + 136, y, 130, b -> send(NetworkMod.GO_SPAWN, ""));
            }
            case MAPA -> {
                btn("CENTRAR EN MÍ", x, y, 110, b -> mapX = Double.NaN);
                btn("BORRAR MARCAS", x + 116, y, 110, b -> WorldMap.clearMarks());
            }
            case PARCELAS -> {
                boolean has = pi.myLots() > 0;
                btn(has ? "IR A MI PARCELA" : "IR A ELEGIR LOTE", x, 104, 150, b -> send(NetworkMod.GO_PLOT, ""));
                if (pi.here() == NetworkMod.PlotInfo.HERE_BUYABLE) btn("COMPRAR ESTE LOTE", x, 126, 150, b -> send(NetworkMod.BUY_LOT, ""));
                if (has) btn("AMPLIAR +5 INVITADOS", x, 148, 150, b -> send(NetworkMod.UPGRADE, ""));
                List<String> mine = split(pi.myGuests());
                int i = 0;
                if (has) for (var info : minecraft.getConnection().getOnlinePlayers()) {
                    String n = info.getProfile().getName();
                    if (n.equals(minecraft.player.getGameProfile().getName()) || i >= 6) continue;
                    boolean in = mine.stream().anyMatch(n::equalsIgnoreCase);
                    btn((in ? "QUITAR " : "INVITAR ") + n, x + 176, 104 + 22 * i++, 140, b -> send(in ? NetworkMod.UNINVITE : NetworkMod.INVITE, n));
                }
                int j = 0;
                for (String host : split(pi.invitedTo())) if (j < 3) btn("VISITAR A " + host, x, 180 + 22 * j++, 150, b -> send(NetworkMod.VISIT, host));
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
        // the entity renderer scissors in real screen pixels, so draw it outside our layout scale
        g.pose().pushPose();
        g.pose().scale(1 / k, 1 / k, 1);
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, Math.round(x0 * k), Math.round((y0 + 4) * k), Math.round((x0 + w) * k), Math.round((y0 + h - 18) * k),
            Math.round(52 * k), 0.0625f, mx * k, my * k, minecraft.player);
        g.pose().popPose();
        Component name = ClientEvents.vt(minecraft.player.getGameProfile().getName().toUpperCase());
        g.drawString(font, name, x0 + w / 2 - font.width(name) / 2, y0 + h - 14, alpha(INK, in), false);
        ClientEvents.icon(g, Items.DIAMOND, x0 + 6, y0 + h + 6, 0.75f);
        g.drawString(font, ClientEvents.mono(minecraft.player.getInventory().countItem(Items.DIAMOND) + " diamantes"), x0 + 20, y0 + h + 9, alpha(INK_CYAN, in), false);
    }

    void content(GuiGraphics g, int x, int mx, int my, float a, long now) {
        int y = 82, hand = minecraft.player == null ? 0 : minecraft.player.getInventory().countItem(Items.DIAMOND);
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        switch (selected) {
            case INICIO -> tutorial(g, x, y, a, now);
            case MAPA -> map(g, x, mx, my, a);
            case ECONOMIA -> {
                tile(g, Items.DIAMOND, String.valueOf(hand), "en tu inventario", x, y, INK_CYAN, a);
                tile(g, Items.GRASS_BLOCK, String.valueOf(pi.myLots()), pi.myLots() == 1 ? "lote tuyo" : "lotes tuyos", x + 126, y, INK_YELLOW, a);
                String[][] rows = {
                    {"El diamante es la única moneda.", "Hay mucho menos que en vanilla: cada uno vale."},
                    {"Solo están seguros en tu parcela.", "Guardalos en cofres ahí: nadie más los abre."},
                    {"Tu parcela cuesta 5. Cada lote vecino, 16.", "Así tu terreno crece dentro de la ciudad."},
                    {"Si morís con diamantes encima,", "se caen como cualquier ítem."}};
                int ry = y + 44;
                for (String[] r : rows) {
                    ClientEvents.icon(g, Items.DIAMOND, x, ry, 0.6f);
                    text(g, r[0], x + 14, ry, INK, a);
                    text(g, r[1], x + 14, ry + 10, DIM, a);
                    ry += 26;
                }
            }
            case PARCELAS -> {
                text(g, pi.myLots() > 0 ? "Tenés " + pi.myLots() + (pi.myLots() == 1 ? " lote" : " lotes") + ". Invitados: " + split(pi.myGuests()).size() + " / " + pi.limit()
                    : "Caminá la ciudad y comprá el lote libre que quieras (bandera amarilla).", x, y, INK, a);
                int[][] prices = pi.myLots() > 0 ? new int[][]{{126, Plots.LOT_PRICE}, {148, Plots.UPGRADE_PRICE}} : new int[][]{{126, Plots.HOME_PRICE}};
                for (int[] pr : prices) if (pr[0] != 126 || pi.here() == NetworkMod.PlotInfo.HERE_BUYABLE) {
                    ClientEvents.icon(g, Items.DIAMOND, x + 154, pr[0] + 4, 0.6f);
                    text(g, String.valueOf(pr[1]), x + 166, pr[0] + 5, INK_CYAN, a);
                }
                if (pi.myLots() > 0 && pi.here() != NetworkMod.PlotInfo.HERE_BUYABLE)
                    text(g, "Para sumar un lote, parate en uno libre pegado al tuyo.", x, height - 64, DIM, a);
            }
            case RANKINGS -> {
                text(g, "Los dueños con más lotes en la ciudad.", x, y, DIM, a);
                int i = 0;
                for (String row : split(NetworkMod.clientRanking)) {
                    String[] kv = row.split(":");
                    if (kv.length < 2) continue;
                    int ry = y + 18 + i * 15;
                    title(g, String.format("%02d  %s", i + 1, kv[0].toUpperCase()), x, ry, 1, i == 0 ? INK_YELLOW : INK, a);
                    ClientEvents.icon(g, Items.GRASS_BLOCK, x + 160, ry - 1, 0.6f);
                    text(g, kv[1] + " lotes", x + 174, ry, INK_YELLOW, a);
                    g.fill(x, ry + 11, x + 220, ry + 12, alpha(RULE, a));
                    i++;
                }
                if (i == 0) text(g, "Todavía nadie compró su parcela.", x, y + 18, DIM, a);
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
                String[] lines = {"N  abre y cierra este menú.", "E  sobre una escalera: sentarse.", "Ciudad: seguí la línea de color y entrá por la puerta.",
                    "Mapa: click marca, click en una marca la borra.", "Tus marcas aparecen en la brújula de arriba.", "M  abre el mapa directo.", "Diamantes: mirá la sección ECONOMÍA."};
                for (int i = 0; i < lines.length; i++) text(g, lines[i], x, y + i * 14, i % 2 == 0 ? INK : DIM, a);
            }
            default -> { }
        }
    }

    /** Three steps of the diamond loop; one lights up at a time and a diamond drops to the next. */
    void tutorial(GuiGraphics g, int x, int y, float a, long now) {
        text(g, "Así funciona NETWORK:", x, y, INK, a);
        Item[] icons = {Items.DIAMOND_ORE, Items.CHEST, Items.GRASS_BLOCK};
        String[][] t = {{"MINÁ", "Los diamantes salen en MUNDO y son escasos."}, {"GUARDÁ", "En cofres de tu parcela: ahí nadie los toca."}, {"CRECÉ", "Comprá lotes vecinos y agrandá tu casa."}};
        float cyc = (now % 7200) / 2400f;
        int step = (int) cyc, w = Math.min(300, right() - x - 8), rh = 38, top = y + 16;
        for (int i = 0; i < 3; i++) {
            boolean on = i == step;
            int cy = top + i * (rh + 6), shift = on ? Math.round(easeOut((cyc - step) * 4) * 4) : 0;
            if (on) g.fill(x + shift, cy, x + w, cy + rh, alpha(INK, a));
            else g.renderOutline(x, cy, w, rh, alpha(RULE, a));
            float bob = on ? (float) Math.sin(now / 180.0) * 1.5f : 0;
            ClientEvents.icon(g, icons[i], x + 8 + shift, Math.round(cy + 7 + bob), 1.4f);
            title(g, (i + 1) + ". " + t[i][0], x + 40 + shift, cy + 6, 1.3f, on ? PAPER : INK, a);
            g.drawString(font, ClientEvents.mono(t[i][1]), x + 40 + shift, cy + 24, alpha(on ? PAPER2 : DIM, a), false);
        }
        float f = cyc - step;
        if (step < 2 && f > 0.55f) {   // the diamond falls into the next step
            float p = easeOut((f - 0.55f) / 0.45f);
            ClientEvents.icon(g, Items.DIAMOND, x + w - 22, Math.round(top + step * (rh + 6) + 12 + p * (rh + 6)), 0.75f);
        }
        int py = top + 3 * (rh + 6) + 4;
        ClientEvents.icon(g, Items.DIAMOND, x, py - 1, 0.6f);
        text(g, "Tu parcela: " + Plots.HOME_PRICE + "  ·  Lote vecino: " + Plots.LOT_PRICE, x + 14, py, INK_CYAN, a);
        text(g, "Ciudad: seguí la línea de color. Hueso MUNDO · Rojo PVP · Amarillo PARCELAS", x, py + 13, DIM, a);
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
        text(g, "Click: marcar o borrar · Rueda: zoom · Arrastrá", x, height - 26, DIM, a);
    }

    boolean inMap(double mx, double my) {
        int[] b = mapBox();
        return selected == MAPA && WorldMap.usable(minecraft) && mx >= b[0] && my >= b[1] && mx < b[0] + b[2] && my < b[1] + b[3];
    }

    @Override
    public boolean mouseClicked(double rx, double ry, int button) {
        double mx = rx / k, my = ry / k;
        dragged = false;
        return super.mouseClicked(mx, my, button) || inMap(mx, my);
    }

    @Override
    public boolean mouseReleased(double rx, double ry, int button) {
        double mx = rx / k, my = ry / k;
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
    public boolean mouseDragged(double rx, double ry, int button, double rdx, double rdy) {
        double mx = rx / k, my = ry / k, dx = rdx / k, dy = rdy / k;
        if (inMap(mx, my)) { dragged = true; mapX -= dx / zoom; mapZ -= dy / zoom; return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double rx, double ry, double sx, double sy) {
        double mx = rx / k, my = ry / k;
        if (inMap(mx, my)) { zoom = Math.max(0.5f, Math.min(6f, zoom * (sy > 0 ? 1.25f : 0.8f))); return true; }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public void mouseMoved(double rx, double ry) { super.mouseMoved(rx / k, ry / k); }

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
