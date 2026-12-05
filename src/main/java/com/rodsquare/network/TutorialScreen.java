package com.rodsquare.network;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static com.rodsquare.network.Ui.*;

/**
 * The parcels tutorial: seven short interactive pages (claim, diamonds, securing, upgrading, progression, death,
 * going back to the pozo). Each page has a small thing to do with the mouse that plays out the real rule.
 * Opens once the first time you enter PARCELAS; again from N → PARCELAS or AYUDA.
 */
public class TutorialScreen extends Screen {
    static final String[] TOPICS_CASA = {"RECLAMAR", "DIAMANTES", "ASEGURAR", "MEJORAR", "PROGRESIÓN", "MUERTE", "VOLVER AL POZO"};
    static final String[] TOPICS_POZO = {"CÓMO VOLVER", "SE PRENDEN Y APAGAN", "SEGUÍ EL PITIDO", "EN RIESGO"};
    static final String[][] PAGES_POZO = {
        {"Buscá una terminal", "Para volver a NETWORK buscá una computadora en el mapa (M) y usala: te chupa adentro y aparecés en la ciudad.", "Tocá la terminal prendida en el mapa."},
        {"Tienen horario", "Cada terminal está prendida 3 minutos y apagada 5, cada una a su hora. Solo podés volver desde una prendida: en el mapa ves cuánto le falta.", "Tocala cuando se prenda."},
        {"El sonido te guía", "Cerca de una terminal prendida escuchás un pitido: más rápido y más agudo cuanto más cerca. En el HUD aparece la señal.", "Encontrá la terminal moviendo el mouse."},
        {"Lo que llevás", "Todo lo que juntás acá está EN RIESGO hasta asegurarlo en tu casa (5 diamantes). Si morís en el pozo, se cae donde caíste.", "Tocá ENTENDIDO."}};
    final int kind;
    String[] TOPICS;
    static final String[][] PAGES = {
        {"Tu casa en la ciudad", "Hay 30 casas listas con bandera amarilla. Entrá a una y MANTENÉ [E]: es tuya por 5 diamantes. Ahí asegurás el botín y mejorás.", "Mantené apretado el click en una casa en venta."},
        {"La moneda escasa", "Los diamantes salen en EL POZO y son un 80% más raros que antes. Todo lo que juntás allá abajo está EN RIESGO.", "Picá la mena de diamante (3 clicks)."},
        {"Asegurar el botín", "Parado dentro de tu casa, MANTENÉ [E]: pagás 5 diamantes y todo lo que estaba EN RIESGO pasa a estar ASEGURADO. Así se guarda tu progreso.", "Tocá ASEGURAR."},
        {"Casa más grande", "Cada nivel cuesta el doble (10, 20, 40, 80…) en diamantes ASEGURADOS y pide una expedición asegurada más. Suma lotes e invitados.", "Tocá MEJORAR."},
        {"El ciclo", "Explorar, lootear, conseguir diamantes, regresar, asegurar y mejorar la base. Cada vuelta te deja más fuerte.", "Tocá los seis pasos en orden."},
        {"Morir tiene precio", "Si morís en el pozo perdés lo que no aseguraste: queda tirado donde caíste. Lo ASEGURADO vuelve con vos.", "Tocá MORIR y mirá qué se salva."},
        {"Volver a bajar", "En el callejón, tirate al pozo y elegí dónde aparecer: el inicio o cualquier terminal que descubriste. Desde una terminal podés volver a NETWORK sin morir.", "Elegí una terminal en el radar."}};
    static Path file() { return file(0); }
    static Path file(int kind) { return Minecraft.getInstance().gameDirectory.toPath().resolve(kind == 1 ? "network-tutorial-pozo.txt" : "network-tutorial-casa.txt"); }
    static boolean seen() { return seen(0); }
    static boolean seen(int kind) { return Files.exists(file(kind)); }

    int page;
    final boolean[] done;
    long pageAt = Util.getMillis(), actAt;
    // page state
    int claimed = -1, holdHouse = -1, hits, loopStep, picked = -1;
    long holdAt;
    boolean secured, upgraded, died;

    TutorialScreen() { this(0); }

    TutorialScreen(int kind) {
        super(Component.literal("TUTORIAL"));
        this.kind = kind;
        TOPICS = kind == 1 ? TOPICS_POZO : TOPICS_CASA;
        done = new boolean[TOPICS.length];
    }

    String[] page() { return kind == 1 ? PAGES_POZO[page] : PAGES[page]; }

    @Override
    protected void init() {
        int bx = width - 214, by = height - 30;
        addRenderableWidget(new NButton(bx, by, 64, 20, ClientEvents.vt("ATRÁS"), b -> go(page - 1), false)).active = page > 0;
        NButton next = new NButton(bx + 68, by, 140, 20, ClientEvents.vt(page == TOPICS.length - 1 ? "LISTO" : "SIGUIENTE"), b -> {
            if (page == TOPICS.length - 1) finish(); else go(page + 1);
        }, false).primary(YELLOW);
        next.active = done[page];
        addRenderableWidget(next);
        addRenderableWidget(new NButton(10, height - 26, 98, 16, ClientEvents.vt("SALTAR"), b -> finish(), false));
    }

    void go(int p) {
        page = Math.max(0, Math.min(TOPICS.length - 1, p));
        pageAt = Util.getMillis();
        rebuildWidgets();
    }

    void complete() {
        if (done[page]) return;
        done[page] = true; actAt = Util.getMillis();
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 1.6f, 0.45f));
        rebuildWidgets();
    }

    void finish() {
        try { Files.writeString(file(kind), "ok"); } catch (Exception ignored) { }
        onClose();
    }

    // stage: the area where the interaction happens
    int sx() { return 124; }
    int sy() { return 86; }
    int sw() { return width - 124 - 14; }
    int sh() { return height - 86 - 40; }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float in = easeOut((now - pageAt) / 320f);
        g.fill(0, 0, width, height, 0xF4070707);
        Loading.grain(g, width, height, 0.45f);
        g.fill(0, 0, 112, height, SIDEBAR);
        label(g, kind == 1 ? "EL POZO" : "TU CASA", 10, 10, 2f, kind == 1 ? BONE : YELLOW);
        body(g, kind == 1 ? "cómo volver" : "tutorial de parcelas", 10, 28, MUTED);
        for (int i = 0; i < TOPICS.length; i++) {
            int y = 46 + i * 18;
            if (i == page) g.fill(4, y - 3, 108, y + 12, ACTIVE);
            g.fill(10, y, 16, y + 6, done[i] ? GREEN : i == page ? YELLOW : LINE);
            label(g, (i + 1) + ". " + TOPICS[i], 22, y - 1, 1f, i == page ? TEXT : done[i] ? SOFT : MUTED);
        }
        int x = 124, slide = Math.round((1 - in) * 12);
        label(g, TOPICS[page], x + slide, 12, 2.2f, alpha(kind == 1 ? BONE : YELLOW, in));
        label(g, page()[0].toUpperCase(), x + slide, 36, 1.2f, alpha(TEXT, in));
        int ty = 50;
        for (String l : NHudWrap.wrap(font, page()[1], width - x - 20)) { g.drawString(font, ClientEvents.mono(l), x + slide, ty, alpha(SOFT, in), false); ty += 10; }
        panel(g, sx(), sy(), sw(), sh(), in);
        String task = done[page] ? "¡BIEN! SEGUÍ CUANDO QUIERAS." : "PROBALO: " + page()[2].toUpperCase();
        label(g, task, sx() + 8, sy() + sh() - 14, 1f, done[page] ? GREEN : alpha(TEXT, 0.6f + 0.4f * (float) Math.sin(now / 300.0)));
        if (kind == 1) { pozo(g, mx, my, now); super.render(g, mx, my, pt); return; }
        switch (page) {
            case 0 -> claim(g, mx, my, now);
            case 1 -> mine(g, mx, my, now);
            case 2 -> secure(g, mx, my, now);
            case 3 -> upgrade(g, mx, my, now);
            case 4 -> loop(g, mx, my, now);
            case 5 -> death(g, mx, my, now);
            default -> back(g, mx, my, now);
        }
        super.render(g, mx, my, pt);
    }

    // ---------------------------------------------------------------- 1. claim: hold on a house

    int[] house(int i) { int cols = 3, w = Math.min(70, (sw() - 40) / cols), h = Math.min(46, (sh() - 44) / 2); return new int[]{sx() + 20 + (i % cols) * (w + 10), sy() + 10 + (i / cols) * (h + 6), w, h}; }

    void claim(GuiGraphics g, int mx, int my, long now) {
        for (int i = 0; i < 6; i++) {
            int[] r = house(i);
            boolean sale = i % 2 == 0, mine = i == claimed, hot = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], 0xFF1E2A1A);   // garden
            int hx = r[0] + r[2] / 2 - 14, hy = r[1] + Math.max(2, r[3] - 36);
            g.fill(hx, hy + 8, hx + 28, hy + 30, mine ? 0xFF6B4A2B : 0xFF3A3A3A);
            for (int k = 0; k < 8; k++) g.fill(hx - 2 + k * 2, hy + 8 - k, hx + 30 - k * 2, hy + 9 - k, 0xFF7A2E22);   // roof
            g.fill(hx + 12, hy + 20, hx + 17, hy + 30, 0xFF201510);
            if (sale && !mine) { g.fill(r[0] + 4, r[1] + 4, r[0] + 5, r[1] + 16, TEXT); g.fill(r[0] + 5, r[1] + 4, r[0] + 12, r[1] + 9, YELLOW); }
            g.renderOutline(r[0], r[1], r[2], r[3], mine ? YELLOW : hot && sale ? TEXT : LINE);
            label(g, mine ? "TUYA" : sale ? "EN VENTA" : "VECINO", r[0] + 4, r[1] + r[3] - 10, 1f, mine ? YELLOW : sale ? SOFT : MUTED);
            if (i == holdHouse && claimed < 0) {
                float f = Math.min(1, (now - holdAt) / 900f);
                g.fill(r[0], r[1] + r[3] - 2, r[0] + Math.round(r[2] * f), r[1] + r[3], YELLOW);
                if (f >= 1) { claimed = i; holdHouse = -1; complete(); }
            }
            if (mine && now - actAt < 700) { float f = (now - actAt) / 700f; int rr = Math.round(f * 40); g.renderOutline(r[0] + r[2] / 2 - rr, r[1] + r[3] / 2 - rr, rr * 2, rr * 2, alpha(YELLOW, 1 - f)); }
        }
        ClientEvents.icon(g, Items.DIAMOND, sx() + sw() - 60, sy() + 14, 1f);
        label(g, claimed >= 0 ? "0" : "5", sx() + sw() - 42, sy() + 16, 1.6f, CYAN);
    }

    // ---------------------------------------------------------------- 2. mine the ore

    void mine(GuiGraphics g, int mx, int my, long now) {
        int ox = sx() + sw() / 2 - 60, oy = sy() + 16;
        for (int y = 0; y < 4; y++) for (int x = 0; x < 8; x++) {
            boolean ore = x == 4 && y == 2;
            ItemStack st = new ItemStack(ore ? (hits >= 3 ? Items.AIR : Items.DEEPSLATE_DIAMOND_ORE) : Items.DEEPSLATE);
            if (!st.isEmpty()) {
                float shake = ore && now - actAt < 120 ? (float) Math.sin(now) * 1.5f : 0;
                g.pose().pushPose(); g.pose().translate(ox + x * 16 + shake, oy + y * 16, 0); g.renderItem(st, 0, 0); g.pose().popPose();
            }
        }
        if (hits >= 3) {   // the diamond pops out and drops into an at-risk slot
            float f = Math.min(1, (now - actAt) / 700f);
            int dx = ox + 64 + Math.round(f * 90), dy = oy + 32 - Math.round((float) Math.sin(f * Math.PI) * 30) + Math.round(f * 30);
            ClientEvents.icon(g, Items.DIAMOND, dx, dy, 1f);
            int slot = ox + 150;
            g.renderOutline(slot - 2, oy + 60, 20, 20, RED);
            label(g, "EN RIESGO", slot - 6, oy + 84, 1f, RED);
        } else label(g, "CLICK: " + hits + "/3", ox, oy + 70, 1f, MUTED);
    }

    // ---------------------------------------------------------------- 3. secure

    void secure(GuiGraphics g, int mx, int my, long now) {
        Item[] row = {Items.DIAMOND, Items.IRON_INGOT, Items.GOLDEN_APPLE, Items.DIAMOND_PICKAXE, Items.EMERALD, Items.DIAMOND};
        int x0 = sx() + 20, y0 = sy() + 24;
        for (int i = 0; i < row.length; i++) {
            int x = x0 + i * 24;
            float f = secured ? Math.min(1, Math.max(0, (now - actAt - i * 90) / 300f)) : 0;
            g.fill(x - 2, y0 - 2, x + 18, y0 + 18, 0xFF0E0E0E);
            g.renderOutline(x - 2, y0 - 2, 20, 20, f >= 1 ? BONE : RED);
            g.renderItem(new ItemStack(row[i]), x, y0 - Math.round((float) Math.sin(f * Math.PI) * 6));
        }
        label(g, secured ? "TODO ASEGURADO" : "6 OBJETOS EN RIESGO", x0, y0 + 26, 1.2f, secured ? BONE : RED);
        int bx = x0, by = y0 + 46, bw = 110;
        boolean hot = !secured && mx >= bx && mx < bx + bw && my >= by && my < by + 20;
        g.fill(bx, by, bx + bw, by + 20, secured ? LINE : hot ? BONE : alpha(BONE, 0.85f));
        label(g, "ASEGURAR", bx + 8, by + 6, 1f, INK);
        ClientEvents.icon(g, Items.DIAMOND, bx + bw - 30, by + 2, 0.75f);
        label(g, "5", bx + bw - 16, by + 6, 1f, INK);
    }

    // ---------------------------------------------------------------- 4. upgrade

    void upgrade(GuiGraphics g, int mx, int my, long now) {
        int lvl = upgraded ? 1 : 0, x0 = sx() + 24, base = sy() + sh() - 34;
        float grow = upgraded ? Ui.back((now - actAt) / 500f) : 0;
        int w = 40 + Math.round(24 * grow), h = 30 + Math.round(22 * grow);
        g.fill(x0, base - h, x0 + w, base, 0xFF6B4A2B);
        for (int k = 0; k < 10; k++) g.fill(x0 - 3 + k * 2, base - h - k, x0 + w + 3 - k * 2, base - h - k + 1, 0xFF7A2E22);
        label(g, "NIVEL " + lvl, x0, base + 4, 1.2f, YELLOW);
        // exponential costs
        int cx = x0 + 110, maxH = sh() - 60;
        for (int i = 0; i < 6; i++) {
            int cost = 10 << i, bh = Math.max(2, Math.round(maxH * cost / 320f));
            g.fill(cx + i * 22, base - bh, cx + i * 22 + 16, base, i == lvl ? YELLOW : i < lvl ? LINE : 0xFF2A2A2A);
            label(g, String.valueOf(cost), cx + i * 22, base + 4, 1f, i == lvl ? YELLOW : MUTED);
        }
        int bx = cx + 6 * 22 + 12, by = base - 22, bw = 80;
        boolean hot = !upgraded && mx >= bx && mx < bx + bw && my >= by && my < by + 20;
        g.fill(bx, by, bx + bw, by + 20, upgraded ? LINE : hot ? YELLOW : alpha(YELLOW, 0.85f));
        label(g, "MEJORAR", bx + 8, by + 6, 1f, INK);
    }

    // ---------------------------------------------------------------- 5. the loop

    static final String[] LOOP = {"EXPLORAR", "LOOTEAR", "DIAMANTES", "REGRESAR", "ASEGURAR", "MEJORAR BASE"};

    int[] node(int i) {
        int cx = sx() + sw() / 2, cy = sy() + (sh() - 20) / 2, r = Math.min(sw() / 3, (sh() - 40) / 2);
        double a = -Math.PI / 2 + i * Math.PI * 2 / 6;
        return new int[]{cx + (int) (Math.cos(a) * r), cy + (int) (Math.sin(a) * r)};
    }

    void loop(GuiGraphics g, int mx, int my, long now) {
        for (int i = 0; i < 6; i++) {
            int[] p = node(i), q = node((i + 1) % 6);
            int n = 24;
            for (int k = 0; k < n; k++) if (k % 2 == 0) { int x = p[0] + (q[0] - p[0]) * k / n, y = p[1] + (q[1] - p[1]) * k / n; g.fill(x, y, x + 1, y + 1, i < loopStep ? YELLOW : LINE); }
        }
        for (int i = 0; i < 6; i++) {
            int[] p = node(i);
            boolean lit = i < loopStep, next = i == loopStep, hot = Math.abs(mx - p[0]) < 34 && Math.abs(my - p[1]) < 9;
            int w = width(LOOP[i], 1) + 12;
            g.fill(p[0] - w / 2, p[1] - 8, p[0] + w / 2, p[1] + 8, lit ? YELLOW : hot ? ACTIVE : PANEL);
            g.renderOutline(p[0] - w / 2, p[1] - 8, w, 16, next ? alpha(TEXT, 0.5f + 0.5f * (float) Math.sin(now / 200.0)) : LINE);
            label(g, LOOP[i], p[0] - w / 2 + 6, p[1] - 4, 1f, lit ? INK : SOFT);
        }
    }

    // ---------------------------------------------------------------- 6. death

    void death(GuiGraphics g, int mx, int my, long now) {
        Item[] row = {Items.DIAMOND, Items.IRON_SWORD, Items.BREAD, Items.DIAMOND, Items.GOLD_INGOT, Items.TORCH};
        boolean[] safe = {true, true, false, false, false, true};
        int x0 = sx() + 20, y0 = sy() + 24;
        for (int i = 0; i < row.length; i++) {
            int x = x0 + i * 24;
            float f = died && !safe[i] ? Math.min(1, (now - actAt) / 700f) : 0;
            g.renderOutline(x - 2, y0 - 2, 20, 20, safe[i] ? BONE : RED);
            g.renderItem(new ItemStack(row[i]), x + Math.round(f * 10 * (i % 2 == 0 ? 1 : -1)), y0 + Math.round(f * f * 60));
        }
        label(g, "BLANCO = ASEGURADO   ROJO = EN RIESGO", x0, y0 + 26, 1f, MUTED);
        if (died) {
            float f = Math.min(1, (now - actAt) / 1200f);
            if (f < 0.6f) g.fill(sx() + 1, sy() + 1, sx() + sw() - 1, sy() + sh() - 1, alpha(0xFFF4F4F2, (0.6f - f) * 0.8f));
            label(g, "PERDISTE 3 · TE QUEDAN 3", x0, y0 + 40, 1.2f, TEXT);
        }
        int bx = x0, by = y0 + 60, bw = 80;
        boolean hot = !died && mx >= bx && mx < bx + bw && my >= by && my < by + 20;
        g.fill(bx, by, bx + bw, by + 20, died ? LINE : hot ? RED : alpha(RED, 0.85f));
        label(g, "MORIR", bx + 8, by + 6, 1f, INK);
    }

    // ---------------------------------------------------------------- 7. back to the pozo

    int[][] PCS = {{-50, -20}, {40, -30}, {20, 35}, {-30, 30}};

    void back(GuiGraphics g, int mx, int my, long now) {
        int size = Math.min(sw() - 40, sh() - 30), cx = sx() + sw() / 2, cy = sy() + (sh() - 20) / 2;
        g.renderOutline(cx - size / 2, cy - size / 2, size, size, LINE);
        for (int r = 1; r <= 2; r++) { int rr = size / 2 * r / 3; g.renderOutline(cx - rr, cy - rr, rr * 2, rr * 2, 0x22F4F4F2); }
        Loading.pozo(g, cx, cy, 14, TEXT, RED, 0.5f);
        for (int i = 0; i < PCS.length; i++) {
            int px = cx + PCS[i][0] * size / 140, py = cy + PCS[i][1] * size / 140;
            boolean hot = Math.abs(mx - px) < 10 && Math.abs(my - py) < 10;
            SpawnScreen.monitor(g, px - 7, py - 6, i == picked ? YELLOW : hot ? TEXT : BONE);
            label(g, "#" + (1200 + i * 317), px + 9, py - 4, 1f, i == picked ? YELLOW : MUTED);
        }
        if (picked >= 0) {
            float f = Math.min(1, (now - actAt) / 800f);
            int px = cx + PCS[picked][0] * size / 140, py = cy + PCS[picked][1] * size / 140;
            int r = Math.round(f * 30);
            g.renderOutline(px - r, py - r, r * 2, r * 2, alpha(YELLOW, 1 - f));
            label(g, "APARECÉS EN LA TERMINAL", sx() + 8, sy() + 6, 1f, YELLOW);
        }
    }

    // ---------------------------------------------------------------- input

    // ---------------------------------------------------------------- EL POZO pages

    long cycleAt = Util.getMillis();
    int[][] MAP_PCS = {{-46, -18, 0}, {38, -26, 1}, {12, 34, 0}};
    double seekX = 0.73, seekY = 0.31;

    /** Accelerated terminal clock for the demo: 3 s on, 5 s off. */
    boolean demoOn(long now) { return (now - cycleAt) % 8000 < 3000; }

    void pozo(GuiGraphics g, int mx, int my, long now) {
        int cx = sx() + sw() / 2, cy = sy() + (sh() - 20) / 2;
        switch (page) {
            case 0 -> {   // a little map with terminals: only one is on
                int size = Math.min(sw() - 40, sh() - 34);
                g.fill(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2, 0xFF0A0A0A);
                for (int k = 0; k < 40; k++) { int px = cx - size / 2 + (k * 37) % size, py = cy - size / 2 + (k * 53) % size; g.fill(px, py, px + 3, py + 2, 0xFF2A0A0E); }
                g.renderOutline(cx - size / 2, cy - size / 2, size, size, LINE);
                g.fill(cx - 2, cy - 2, cx + 3, cy + 3, TEXT);
                for (int[] p : MAP_PCS) {
                    int px = cx + p[0] * size / 120, py = cy + p[1] * size / 120;
                    boolean on = p[2] == 1;
                    int c = on ? alpha(RED, 0.6f + 0.4f * (float) Math.sin(now / 150.0)) : 0xFF444444;
                    SpawnScreen.monitor(g, px - 7, py - 6, c);
                    label(g, on ? "PRENDIDA" : "APAGADA · 3:12", px + 9, py - 4, 1f, on ? RED : MUTED);
                }
            }
            case 1 -> {   // one terminal cycling fast
                boolean on = demoOn(now);
                long ph = (now - cycleAt) % 8000;
                int left = (int) Math.ceil((on ? 3000 - ph : 8000 - ph) / 1000.0);
                g.pose().pushPose(); g.pose().translate(cx - 21, cy - 24, 0); g.pose().scale(3, 3, 1);
                SpawnScreen.monitor(g, 0, 0, on ? RED : 0xFF444444);
                g.pose().popPose();
                label(g, on ? "PRENDIDA · SE APAGA EN " + left : "APAGADA · SE PRENDE EN " + left, cx - width(on ? "PRENDIDA · SE APAGA EN 0" : "APAGADA · SE PRENDE EN 0", 1.2f) / 2, cy + 22, 1.2f, on ? RED : MUTED);
            }
            case 2 -> {   // move the mouse: the signal grows, find the spot
                int size = Math.min(sw() - 40, sh() - 34), x0 = cx - size / 2, y0 = cy - size / 2;
                g.fill(x0, y0, x0 + size, y0 + size, 0xFF070707);
                g.renderOutline(x0, y0, size, size, LINE);
                double tx = x0 + seekX * size, ty = y0 + seekY * size;
                double d = Math.hypot(mx - tx, my - ty) / size;
                float sig = (float) Math.max(0, 1 - d * 2.2);
                for (int k = 0; k < 5; k++) { int bh = 6 + k * 4, bx = x0 + size + 8 + k * 7; g.fill(bx, y0 + 30 - bh, bx + 5, y0 + 30, sig > k / 5f ? RED : LINE); }
                if (sig > 0.1f && (now / Math.max(60, (long) (600 * (1 - sig)))) % 2 == 0) g.renderOutline(mx - 6, my - 6, 12, 12, alpha(RED, sig));
                if (done[page]) SpawnScreen.monitor(g, (int) tx - 7, (int) ty - 6, RED);
            }
            default -> {
                int bx = cx - 50, by = cy + 10;
                g.fill(bx, by, bx + 100, by + 20, done[page] ? LINE : alpha(BONE, 0.9f));
                label(g, "ENTENDIDO", bx + 22, by + 6, 1f, INK);
                for (int k = 0; k < 6; k++) { int x = cx - 72 + k * 24; g.renderOutline(x - 2, cy - 28, 20, 20, RED); g.renderItem(new ItemStack(k % 3 == 0 ? Items.DIAMOND : k % 3 == 1 ? Items.IRON_INGOT : Items.GOLD_INGOT), x, cy - 26); }
            }
        }
    }

    boolean pozoClick(double mx, double my) {
        int cx = sx() + sw() / 2, cy = sy() + (sh() - 20) / 2;
        switch (page) {
            case 0 -> {
                int size = Math.min(sw() - 40, sh() - 34);
                for (int[] p : MAP_PCS) { int px = cx + p[0] * size / 120, py = cy + p[1] * size / 120; if (p[2] == 1 && Math.abs(mx - px) < 10 && Math.abs(my - py) < 10) complete(); }
            }
            case 1 -> { if (Math.abs(mx - cx) < 30 && Math.abs(my - cy) < 30 && demoOn(Util.getMillis())) complete(); }
            case 2 -> {
                int size = Math.min(sw() - 40, sh() - 34), x0 = cx - size / 2, y0 = cy - size / 2;
                if (Math.hypot(mx - (x0 + seekX * size), my - (y0 + seekY * size)) < 14) complete();
            }
            default -> { if (Math.abs(mx - cx) < 50 && my >= cy + 10 && my < cy + 30) complete(); }
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (kind == 1) return pozoClick(mx, my);
        long now = Util.getMillis();
        switch (page) {
            case 0 -> { for (int i = 0; i < 6; i += 2) { int[] r = house(i); if (claimed < 0 && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) { holdHouse = i; holdAt = now; } } }
            case 1 -> {
                int ox = sx() + sw() / 2 - 60, oy = sy() + 16;
                if (hits < 3 && mx >= ox + 64 && mx < ox + 80 && my >= oy + 32 && my < oy + 48) {
                    hits++; actAt = now; click();
                    if (hits == 3) complete();
                }
            }
            case 2 -> { int bx = sx() + 20, by = sy() + 24 + 46; if (!secured && mx >= bx && mx < bx + 110 && my >= by && my < by + 20) { secured = true; complete(); actAt = now; } }
            case 3 -> {
                int cx = sx() + 24 + 110, bx = cx + 6 * 22 + 12, by = sy() + sh() - 34 - 22;
                if (!upgraded && mx >= bx && mx < bx + 80 && my >= by && my < by + 20) { upgraded = true; complete(); actAt = now; }
            }
            case 4 -> {
                for (int i = 0; i < 6; i++) {
                    int[] p = node(i);
                    if (Math.abs(mx - p[0]) < 34 && Math.abs(my - p[1]) < 9) {
                        if (i == loopStep) { loopStep++; click(); if (loopStep == 6) complete(); }
                        else loopStep = 0;
                    }
                }
            }
            case 5 -> { int bx = sx() + 20, by = sy() + 24 + 60; if (!died && mx >= bx && mx < bx + 80 && my >= by && my < by + 20) { died = true; complete(); actAt = now; } }
            default -> {
                int size = Math.min(sw() - 40, sh() - 30), cx = sx() + sw() / 2, cy = sy() + (sh() - 20) / 2;
                for (int i = 0; i < PCS.length; i++) {
                    int px = cx + PCS[i][0] * size / 140, py = cy + PCS[i][1] * size / 140;
                    if (Math.abs(mx - px) < 10 && Math.abs(my - py) < 10) { picked = i; complete(); actAt = now; }
                }
            }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        holdHouse = -1;
        return super.mouseReleased(mx, my, button);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    /** Words wrapped to a pixel width with the body font. */
    static final class NHudWrap {
        static java.util.List<String> wrap(net.minecraft.client.gui.Font f, String s, int width) {
            java.util.List<String> out = new java.util.ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String w : s.split(" ")) {
                String next = line.length() == 0 ? w : line + " " + w;
                if (f.width(ClientEvents.mono(next)) > width && line.length() > 0) { out.add(line.toString()); line = new StringBuilder(w); }
                else line = new StringBuilder(next);
            }
            if (line.length() > 0) out.add(line.toString());
            return out;
        }
    }

}
