package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * The tutorial: five pictures that move, one line under each. It is Minecraft; there are almost no diamonds;
 * diamonds are the money; the money makes your house bigger in a city where everybody lives; and how a round goes
 * (down the lift, gather, back through a terminal, save at home). Nothing to read beyond the line, nothing to do.
 * Opened from the PC, the ESC panel and the menu; kind 1 opens on the last picture (how a round goes).
 */
public class TutorialScreen extends Screen {
    static Path file() { return file(0); }
    static Path file(int kind) { return home().resolve(kind == 1 ? "network-tutorial-pozo.txt" : "network-tutorial-casa2.txt"); }
    /** Kept in the user's own folder, not the game's: a new copy of the modpack is a new game folder, and the tutorials came back with every update. */
    static Path home() {
        try { Path p = Path.of(System.getProperty("user.home"), ".network-rodsquare"); Files.createDirectories(p); return p; }
        catch (Exception e) { return Minecraft.getInstance().gameDirectory.toPath(); }
    }
    static boolean seen() { return seen(0); }
    static boolean seen(int kind) { return Files.exists(file(kind)); }

    static final String[][] SLIDES = {
        {"ES MINECRAFT", "El de siempre: picás, construís y sobrevivís."},
        {"PERO CASI NO HAY DIAMANTES", "Aparecen bastante menos que en el juego normal."},
        {"LOS DIAMANTES SON LA PLATA", "Con ellos comprás tu parcela y la hacés cada vez más grande."},
        {"UNA CIUDAD ENTRE TODOS", "Todas las casas juntas. La tuya puede ser la más grande."},
        {"ASÍ SE JUEGA", "Bajás en el ascensor, juntás, volvés por una terminal y guardás en tu casa."}};

    final int kind;
    int page;
    long pageAt = Util.getMillis();
    float k = 1;

    TutorialScreen() { this(0); }
    TutorialScreen(int kind) { super(Component.literal("TUTORIAL")); this.kind = kind; page = kind == 1 ? SLIDES.length - 1 : 0; }

    void go(int p) {
        page = Math.max(0, Math.min(SLIDES.length - 1, p));
        pageAt = Util.getMillis();
        click();
        rebuildWidgets();
    }

    @Override
    protected void init() {
        int realW = minecraft.getWindow().getGuiScaledWidth(), realH = minecraft.getWindow().getGuiScaledHeight();
        k = Math.min(3f, Math.min(realW / 600f, realH / 330f));
        width = Math.round(realW / k); height = Math.round(realH / k);
        int cx = width / 2;
        boolean last = page == SLIDES.length - 1;
        NButton back = addRenderableWidget(new NButton(cx - 170, height - 32, 80, 18, ClientEvents.vt("ATRÁS"), b -> go(page - 1), false));
        back.active = page > 0;
        addRenderableWidget(new NButton(cx + 90, height - 32, 80, 18, ClientEvents.vt(last ? "LISTO" : "SIGUIENTE"), b -> { if (page == SLIDES.length - 1) onClose(); else go(page + 1); }, false).primary(RED));
        addRenderableWidget(new NButton(width - 86, 12, 72, 16, ClientEvents.vt("CERRAR"), b -> onClose(), false));
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override
    public void render(GuiGraphics g, int rmx, int rmy, float pt) {
        long now = Util.getMillis();
        float t = (now - pageAt) / 1000f, in = easeOut(t / 0.4f);
        g.pose().pushPose();
        g.pose().scale(k, k, 1);
        g.fill(0, 0, width, height, 0xF6050505);
        Loading.grain(g, width, height, 0.4f);
        int cx = width / 2, cy = 130;
        switch (page) {
            case 0 -> minecraft(g, cx, cy, t);
            case 1 -> scarce(g, cx, cy, t);
            case 2 -> money(g, cx, cy, t, now);
            case 3 -> city(g, cx, cy, t);
            default -> round(g, cx, cy, t);
        }
        String[] s = SLIDES[page];
        float ts = width(s[0], 2.6f) > width - 60 ? 2f : 2.6f;
        label(g, s[0], cx - width(s[0], ts) / 2, 232 + Math.round((1 - in) * 6), ts, alpha(TEXT, in));
        g.fill(cx - Math.round(40 * in), 262, cx + Math.round(40 * in), 263, alpha(RED, in));
        body(g, s[1], cx - minecraft.font.width(ClientEvents.mono(s[1])) / 2, 270, alpha(SOFT, easeOut((t - 0.3f) / 0.4f)));
        for (int i = 0; i < SLIDES.length; i++) g.fill(cx - 34 + i * 14, height - 25, cx - 34 + i * 14 + 10, height - 22, i == page ? RED : i < page ? TEXT : LINE);
        super.render(g, Math.round(rmx / k), Math.round(rmy / k), pt);
        g.pose().popPose();
    }

    /** The things everybody knows, dropping in one after another. */
    void minecraft(GuiGraphics g, int cx, int cy, float t) {
        Item[] items = {Items.GRASS_BLOCK, Items.IRON_PICKAXE, Items.IRON_SWORD, Items.CRAFTING_TABLE, Items.FURNACE, Items.RED_BED, Items.TORCH};
        for (int i = 0; i < items.length; i++) {
            float a = easeOut((t - i * 0.18f) / 0.35f);
            if (a <= 0) continue;
            int x = cx - items.length * 32 + i * 64 + 8, y = cy - 24 - Math.round((1 - a) * 30) + Math.round((float) Math.sin(t * 2 + i) * 3);
            ClientEvents.icon(g, items[i], x, y, 3f);
        }
        g.fill(cx - 230, cy + 42, cx + 230, cy + 43, alpha(LINE, easeOut(t / 0.6f)));
    }

    /** A wall of diamond ore; four out of five turn to plain stone. */
    void scarce(GuiGraphics g, int cx, int cy, float t) {
        int cols = 10, rows = 4, cell = 30, x0 = cx - cols * cell / 2, y0 = cy - 70;
        int gone = 0;
        for (int i = 0; i < cols * rows; i++) {
            boolean stays = i % 5 == 2;
            int order = CityPlan.hash(i, 4, 9) % 32;
            boolean stone = !stays && t > 0.9f + order * 0.06f;
            if (stone) gone++;
            float a = easeOut((t - i * 0.01f) / 0.3f);
            if (a > 0) ClientEvents.icon(g, stone ? Items.STONE : Items.DIAMOND_ORE, x0 + (i % cols) * cell + 3, y0 + (i / cols) * cell + 3, 1.5f);
        }
        String pct = "-" + gone * 100 / (cols * rows) + "%";
        label(g, pct, cx - width(pct, 3.4f) / 2, cy + 58, 3.4f, alpha(RED, easeOut((t - 0.9f) / 0.4f)));
    }

    /** Diamonds go in, the lot grows: 8×8, 12×12, the whole 16×16; and then another lot. */
    void money(GuiGraphics g, int cx, int cy, float t, long now) {
        int step = (int) (t / 1.4f) % 4;   // 0 the lot, 1 and 2 its sizes, 3 one more lot
        float f0 = (t / 1.4f) % 1f;
        for (int i = 0; i < 5; i++) {   // diamonds travelling into the house
            float f = (t * 0.9f + i * 0.2f) % 1f;
            ClientEvents.icon(g, Items.DIAMOND, cx - 210 + Math.round(f * 170), cy - 10 + Math.round((float) Math.sin(f * 6.28f) * 6), 1.5f);
        }
        int lvl = Math.min(3, step + 1), bx = cx + 10, by = cy - 44;
        float side = Plots.areaOf(lvl) * 4.5f, grow = step > 0 && step < 3 ? (Plots.areaOf(lvl - 1) + (Plots.areaOf(lvl) - Plots.areaOf(lvl - 1)) * Ui.back(Math.min(1, f0 * 2))) * 4.5f : side;
        g.renderOutline(bx, by, 72, 72, 0xFF3A3A3A);   // the lot, and the square you build in
        int q = Math.round(grow), qx = bx + (72 - q) / 2, qy = by + (72 - q) / 2;
        g.fill(qx, qy, qx + q, qy + q, 0x55FFD23F);
        g.renderOutline(qx, qy, q, q, YELLOW);
        if (step == 3) { g.fill(bx + 76, by, bx + 76 + 36, by + 36, 0x55FFD23F); g.renderOutline(bx + 76, by, 36, 36, alpha(YELLOW, 0.5f + 0.5f * (float) Math.sin(now / 200.0))); }
        String what = step == 3 ? "OTRO LOTE" : Plots.areaOf(lvl) + "×" + Plots.areaOf(lvl), cost = String.valueOf(step == 0 || step == 3 ? Plots.LOT_PRICE : Plots.upCost(lvl - 1));
        label(g, what, cx + 150, cy - 30, 1.6f, YELLOW);
        label(g, cost, cx + 150, cy - 8, 2.2f, TEXT);
        ClientEvents.icon(g, Items.DIAMOND, cx + 154 + width(cost, 2.2f), cy - 10, 1.5f);
        body(g, step == 3 ? "todos los lotes que quieras" : "cada lote crece por su cuenta", cx + 150, cy + 18, MUTED);
    }

    /** The city filling up: everybody's houses, yours in yellow getting bigger. */
    void city(GuiGraphics g, int cx, int cy, float t) {
        int cols = 13, rows = 6, cell = 26, x0 = cx - cols * cell / 2, y0 = cy - 82;
        for (int i = 0; i < cols * rows; i++) {
            int x = x0 + (i % cols) * cell, y = y0 + (i / cols) * cell, h = CityPlan.hash(i, 2, 5);
            boolean me = i == cols * 3 + 6;
            g.renderOutline(x, y, cell - 3, cell - 3, alpha(LINE, easeOut(t / 0.5f)));
            if (!me && h % 5 < 3) {
                float a = easeOut((t - 0.3f - (h % 40) * 0.05f) / 0.4f);
                int s = Math.round((6 + h % 4 * 4) * a);
                if (s > 0) g.fill(x + (cell - 3 - s) / 2, y + (cell - 3 - s) / 2, x + (cell - 3 + s) / 2, y + (cell - 3 + s) / 2, alpha(h % 7 == 0 ? BONE : MUTED, a));
            }
            if (me) {
                int s = Math.round(6 + Math.min(1, t / 3.5f) * 16);
                g.fill(x + (cell - 3 - s) / 2, y + (cell - 3 - s) / 2, x + (cell - 3 + s) / 2, y + (cell - 3 + s) / 2, YELLOW);
                label(g, "VOS", x + cell, y - 2, 1.2f, alpha(YELLOW, 0.7f + 0.3f * (float) Math.sin(t * 5)));
            }
        }
    }

    /** One round: lift down, gather, terminal back, save at home. A diamond makes the trip. */
    void round(GuiGraphics g, int cx, int cy, float t) {
        Item pc = NetworkMod.COMPUTER.get().asItem() == Items.AIR ? Items.OBSERVER : NetworkMod.COMPUTER.get().asItem();
        Object[][] st = {{Items.IRON_BARS, "ASCENSOR", "subís"}, {Items.DIAMOND_PICKAXE, "EL MUNDO", "juntás"}, {pc, "TERMINAL", "volvés"}, {Items.CHEST, "TU CASA", "guardás"}};
        float trip = (t * 0.45f) % 1f * 4;
        int w = 104, gap = 22, x0 = cx - (4 * w + 3 * gap) / 2, y0 = cy - 58;
        for (int i = 0; i < 4; i++) {
            float a = easeOut((t - i * 0.2f) / 0.35f);
            boolean on = (int) trip == i;
            int x = x0 + i * (w + gap);
            g.fill(x, y0, x + w, y0 + 96, alpha(PANEL, a));
            g.renderOutline(x, y0, w, 96, alpha(on ? RED : LINE, a));
            if (a > 0.5f) ClientEvents.icon(g, (Item) st[i][0], x + w / 2 - 20, y0 + 10, 2.5f);
            label(g, (String) st[i][1], x + w / 2 - width((String) st[i][1], 1.2f) / 2, y0 + 58, 1.2f, alpha(on ? TEXT : SOFT, a));
            body(g, (String) st[i][2], x + w / 2 - minecraft.font.width(ClientEvents.mono((String) st[i][2])) / 2, y0 + 76, alpha(on ? RED : MUTED, a));
            if (i < 3) label(g, ">", x + w + 7, y0 + 42, 1.4f, alpha(MUTED, a));
        }
        int dx = x0 + Math.round(trip / 4 * (4 * w + 3 * gap)) - 8;
        ClientEvents.icon(g, Items.DIAMOND, dx, y0 - 22, 1.25f);
        String warn = "Si morís abajo, lo que no guardaste queda tirado ahí.";
        body(g, warn, cx - minecraft.font.width(ClientEvents.mono(warn)) / 2, y0 + 108, alpha(RED, easeOut((t - 1.2f) / 0.4f)));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 262 || key == 257 || key == 32) { if (page == SLIDES.length - 1) onClose(); else go(page + 1); return true; }
        if (key == 263) { go(page - 1); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override public boolean mouseClicked(double rx, double ry, int b) { return super.mouseClicked(rx / k, ry / k, b); }
    @Override public boolean mouseReleased(double rx, double ry, int b) { return super.mouseReleased(rx / k, ry / k, b); }
    @Override public void mouseMoved(double rx, double ry) { super.mouseMoved(rx / k, ry / k); }

    @Override
    public void removed() {
        try { Files.writeString(file(kind), "ok"); Files.writeString(file(0), "ok"); } catch (Exception ignored) { }
    }

    @Override public boolean isPauseScreen() { return false; }
}
