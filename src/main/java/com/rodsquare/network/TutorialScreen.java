package com.rodsquare.network;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
 * The tutorials, one small thing to do per page that plays out the real rule. "Diamantes y tu casa" (kind 0): what
 * it's all about, the diamond, choosing your spot on the city map, saving what you bring (with the route on the
 * maps), your house growing (locked houses and the size chart), dying, and going back down. "Cómo volver"
 * (kind 1): terminals, their clock, the beep, what you're carrying. Opens by itself the first time in your room
 * (and in EL POZO); again from the PC, the menu or ESC.
 */
public class TutorialScreen extends Screen {
    static final String[] TOPICS_CASA = {"TODO ES ESTO", "EL DIAMANTE", "TU LUGAR", "GUARDAR", "TU CASA CRECE", "SI MORÍS", "VOLVER AL POZO"};
    static final String[] TOPICS_POZO = {"CÓMO VOLVER", "SE PRENDEN Y APAGAN", "SEGUÍ EL PITIDO", "SIN GUARDAR"};
    static final String[][] PAGES = {
        {"Diamantes y tu casa", "En EL POZO juntás diamantes. Con los diamantes agrandás tu casa en la ciudad. La casa más grande gana. Eso es todo.", "Tocá los cuatro pasos en orden."},
        {"La moneda", "Los diamantes salen en EL POZO (y son escasos). Son la moneda de NETWORK: tu casa cuesta 10 y cada mejora 10, 20, 40… Lo que recién juntaste está SIN GUARDAR.", "Picá la mena de diamante (3 clicks)."},
        {"Elegí dónde va tu casa", "En la ciudad apretá [M]: es el mapa de todas las casas. Doble click en un lote libre y tu casa (8×8) va justo donde apuntás. También la mejorás desde ahí.", "Doble click en un lote libre."},
        {"Guardar = volver a tu casa", "Lo que juntás en el pozo está SIN GUARDAR. Volvés por una terminal prendida, aparecés en tu casa y tocás GUARDAR (5 diamantes): pasa a ser GUARDADO, tuyo para siempre.", "Tocá la terminal prendida y después GUARDAR."},
        {"Cada mejora, más grande", "Cada nivel agranda tu casa (de 8×8 a 16×16, después lotes enteros) y cuesta el doble. Las que te faltan están bloqueadas. Mirá la tuya contra las de los demás.", "Tocá MEJORAR."},
        {"Si morís en el pozo", "Lo SIN GUARDAR queda tirado donde caíste. Lo GUARDADO vuelve con vos. Y vos volvés a tu habitación.", "Tocá MORIR EN EL POZO."},
        {"Volver a bajar", "En la ciudad, subite al ascensor del centro y elegí dónde salir: el inicio o una terminal que ya descubriste.", "Elegí una terminal en el mapa."}};
    static final String[][] PAGES_POZO = {
        {"Buscá una terminal", "Para volver a NETWORK buscá una computadora en el mapa (M) y usala: te chupa adentro y aparecés en tu casa.", "Tocá la terminal prendida en el mapa."},
        {"Tienen horario", "Cada terminal está prendida 3 minutos y apagada 5, cada una a su hora. Solo podés volver desde una prendida: en el mapa ves cuánto le falta.", "Tocala cuando se prenda."},
        {"El sonido te guía", "Cerca de una terminal prendida escuchás un pitido: más rápido y más agudo cuanto más cerca. En el HUD aparece la señal.", "Encontrá la terminal moviendo el mouse."},
        {"Lo que llevás", "Todo lo que juntás acá está SIN GUARDAR hasta que lo guardes en tu casa (5 diamantes). Si morís en el pozo, se cae donde caíste.", "Tocá ENTENDIDO."}};
    final int kind;
    String[] TOPICS;
    static Path file() { return file(0); }
    static Path file(int kind) { return Minecraft.getInstance().gameDirectory.toPath().resolve(kind == 1 ? "network-tutorial-pozo.txt" : "network-tutorial-casa2.txt"); }
    static boolean seen() { return seen(0); }
    static boolean seen(int kind) { return Files.exists(file(kind)); }

    int page;
    final boolean[] done;
    long pageAt = Util.getMillis(), actAt;
    // page state
    int hits, loopStep, picked = -1, bought = -1, boughtX, boughtZ, saveStep, demoLvl;
    long lastClickAt;
    int lastClickLot = -1;
    boolean died;

    TutorialScreen() { this(0); }

    TutorialScreen(int kind) {
        super(Component.literal("TUTORIAL"));
        this.kind = kind;
        TOPICS = kind == 1 ? TOPICS_POZO : TOPICS_CASA;
        done = new boolean[TOPICS.length];
    }

    String[] page() { return kind == 1 ? PAGES_POZO[page] : PAGES[page]; }

    float k = 1;

    @Override
    protected void init() {
        int realW = minecraft.getWindow().getGuiScaledWidth(), realH = minecraft.getWindow().getGuiScaledHeight();
        k = Math.min(3f, Math.min(realW / 600f, realH / 330f));
        width = Math.round(realW / k); height = Math.round(realH / k);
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
    public void render(GuiGraphics g, int rmx, int rmy, float pt) {
        g.pose().pushPose();
        g.pose().scale(k, k, 1);
        draw(g, Math.round(rmx / k), Math.round(rmy / k), pt);
        g.pose().popPose();
    }

    void draw(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float in = easeOut((now - pageAt) / 320f);
        g.fill(0, 0, width, height, 0xF4070707);
        Loading.grain(g, width, height, 0.45f);
        g.fill(0, 0, 112, height, SIDEBAR);
        label(g, kind == 1 ? "EL POZO" : "TU CASA", 10, 10, 2f, kind == 1 ? BONE : YELLOW);
        body(g, kind == 1 ? "cómo volver" : "diamantes y tu casa", 10, 28, MUTED);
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
        for (String l : wrap(font, page()[1], width - x - 20)) { g.drawString(font, ClientEvents.mono(l), x + slide, ty, alpha(SOFT, in), false); ty += 10; }
        panel(g, sx(), sy(), sw(), sh(), in);
        String task = done[page] ? "¡BIEN! SEGUÍ CUANDO QUIERAS." : "PROBALO: " + page()[2].toUpperCase();
        label(g, task, sx() + 8, sy() + sh() - 14, 1f, done[page] ? GREEN : alpha(TEXT, 0.6f + 0.4f * (float) Math.sin(now / 300.0)));
        if (kind == 1) { pozo(g, mx, my, now); super.render(g, mx, my, pt); return; }
        switch (page) {
            case 0 -> flow(g, mx, my, now);
            case 1 -> mine(g, mx, my, now);
            case 2 -> spot(g, mx, my, now);
            case 3 -> save(g, mx, my, now);
            case 4 -> grow(g, mx, my, now);
            case 5 -> death(g, mx, my, now);
            default -> back(g, mx, my, now);
        }
        super.render(g, mx, my, pt);
    }

    /** A labelled item slot: red tag SIN GUARDAR or bone tag GUARDADO. */
    void slot(GuiGraphics g, Item it, int x, int y, boolean saved, float a) {
        g.fill(x - 2, y - 2, x + 18, y + 18, alpha(0xFF0E0E0E, a));
        g.renderOutline(x - 2, y - 2, 20, 20, alpha(saved ? BONE : RED, a));
        g.renderItem(new ItemStack(it), x, y);
        g.fill(x - 2, y + 19, x + 18, y + 22, alpha(saved ? BONE : RED, a));
    }

    // ---------------------------------------------------------------- 1. it's all this: a straight line, not a circle

    static final String[] FLOW = {"EL POZO", "DIAMANTES", "TU CASA", "MÁS GRANDE"};
    static final Item[] FLOW_ICONS = {Items.DIAMOND_PICKAXE, Items.DIAMOND, Items.OAK_DOOR, Items.GOLD_BLOCK};

    int[] flowBox(int i) { int gap = 16, w = Math.min(96, (sw() - 40 - 3 * gap) / 4), h = 70; int x0 = sx() + (sw() - (4 * w + 3 * gap)) / 2; return new int[]{x0 + i * (w + gap), sy() + (sh() - 20) / 2 - h / 2, w, h}; }

    void flow(GuiGraphics g, int mx, int my, long now) {
        String[] subs = {"bajás y juntás", "es la moneda", "la comprás", "la que gana"};
        int[] cols = {BONE, CYAN, YELLOW, YELLOW};
        for (int i = 0; i < 4; i++) {
            int[] r = flowBox(i);
            boolean lit = i < loopStep, next = i == loopStep, hot = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], lit ? 0xFF1E1A10 : hot ? ACTIVE : PANEL);
            g.renderOutline(r[0], r[1], r[2], r[3], lit ? cols[i] : next ? alpha(TEXT, 0.5f + 0.5f * (float) Math.sin(now / 200.0)) : LINE);
            g.pose().pushPose(); g.pose().translate(r[0] + r[2] / 2f - 16, r[1] + 8, 0); g.pose().scale(2, 2, 1); g.renderItem(new ItemStack(FLOW_ICONS[i]), 0, 0); g.pose().popPose();
            label(g, FLOW[i], r[0] + (r[2] - width(FLOW[i], 1f)) / 2, r[1] + 44, 1f, lit ? cols[i] : SOFT);
            float sc = Math.min(1f, (r[2] - 6) / (float) font.width(ClientEvents.mono(subs[i])));
            g.pose().pushPose();
            g.pose().translate(r[0] + r[2] / 2f - font.width(ClientEvents.mono(subs[i])) * sc / 2, r[1] + 57, 0);
            g.pose().scale(sc, sc, 1);
            g.drawString(font, ClientEvents.mono(subs[i]), 0, 0, MUTED, false);
            g.pose().popPose();
            if (i < 3) {   // the arrow fills when you pass it
                int ax = r[0] + r[2] + 2, ay = r[1] + r[3] / 2;
                g.fill(ax, ay, ax + 12, ay + 1, i < loopStep - 1 ? cols[i + 1] : LINE);
                g.fill(ax + 9, ay - 2, ax + 10, ay + 3, i < loopStep - 1 ? cols[i + 1] : LINE);
            }
        }
        if (loopStep > 0 && loopStep < 4) {   // a diamond hops to the next box
            int[] p = flowBox(loopStep - 1), q = flowBox(Math.min(3, loopStep));
            float f = Math.min(1, (now - actAt) / 400f);
            int dx = Math.round(p[0] + p[2] / 2f + (q[0] - p[0]) * f) - 8, dy = p[1] - 14 - Math.round((float) Math.sin(f * Math.PI) * 10);
            ClientEvents.icon(g, Items.DIAMOND, dx, dy, 1f);
        }
        if (loopStep >= 4) label(g, "Y DESPUÉS VOLVÉS A BAJAR POR MÁS.", sx() + (sw() - width("Y DESPUÉS VOLVÉS A BAJAR POR MÁS.", 1.2f)) / 2, flowBox(0)[1] + 84, 1.2f, YELLOW);
    }

    // ---------------------------------------------------------------- 2. the diamond

    void mine(GuiGraphics g, int mx, int my, long now) {
        int ox = sx() + sw() / 2 - 100, oy = sy() + 16;
        for (int y = 0; y < 4; y++) for (int x = 0; x < 8; x++) {
            boolean ore = x == 4 && y == 2;
            ItemStack st = new ItemStack(ore ? (hits >= 3 ? Items.AIR : Items.DEEPSLATE_DIAMOND_ORE) : Items.DEEPSLATE);
            if (!st.isEmpty()) {
                float shake = ore && now - actAt < 120 ? (float) Math.sin(now) * 1.5f : 0;
                g.pose().pushPose(); g.pose().translate(ox + x * 16 + shake, oy + y * 16, 0); g.renderItem(st, 0, 0); g.pose().popPose();
            }
        }
        if (hits >= 3) {   // the diamond pops out into a slot tagged SIN GUARDAR
            float f = Math.min(1, (now - actAt) / 700f);
            int slotX = ox + 160, slotY = oy + 22;
            int dx = Math.round(ox + 64 + (slotX - ox - 64) * f), dy = oy + 32 - Math.round((float) Math.sin(f * Math.PI) * 30) + Math.round((slotY - oy - 32) * f);
            if (f < 1) ClientEvents.icon(g, Items.DIAMOND, dx, dy, 1f);
            else slot(g, Items.DIAMOND, slotX, slotY, false, 1);
            label(g, "SIN GUARDAR", slotX - 10, slotY + 26, 1f, RED);
            body(g, "todavía no es tuyo del todo:", slotX - 10, slotY + 38, MUTED);
            body(g, "lo guardás en tu casa.", slotX - 10, slotY + 48, MUTED);
            String[] uses = {"CASA: 10 DIAMANTES", "MEJORA: 10, 20, 40… DIAMANTES", "CUADROS: 5 DIAMANTES"};
            for (int i = 0; i < uses.length; i++) label(g, uses[i], ox, oy + 74 + i * 12, 1f, CYAN);
        } else label(g, "CLICK: " + hits + "/3", ox, oy + 70, 1f, MUTED);
    }

    // ---------------------------------------------------------------- 3. your spot, on the new map

    static final String[] NEIGHBOURS = {"LUCHO", "", "MAIA", "", "", "ROD", "", "", "", "NICO", "", ""};
    static final int[] NB_AREA = {10, 0, 12, 0, 0, 16, 0, 0, 0, 8, 0, 0};

    int[] lotRect(int i) {
        int cols = 4, gap = 10, s = Math.min(46, Math.min((sw() - 40 - gap * 3) / cols, (sh() - 40 - gap * 2) / 3));
        int x0 = sx() + (sw() - (cols * s + gap * 3)) / 2, y0 = sy() + 12;
        return new int[]{x0 + (i % cols) * (s + gap), y0 + (i / cols) * (s + gap), s};
    }

    int lotUnder(double mx, double my) {
        for (int i = 0; i < 12; i++) { int[] r = lotRect(i); if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[2]) return i; }
        return -1;
    }

    /** Where the 8x8 square goes for the mouse inside lot r (top-left, in lot blocks). */
    int[] corner(int[] r, double mx, double my) {
        float u = r[2] / 16f;
        int lx = (int) ((mx - r[0]) / u), lz = (int) ((my - r[1]) / u);
        return new int[]{Math.max(0, Math.min(8, lx - 4)), Math.max(0, Math.min(8, lz - 4))};
    }

    void spot(GuiGraphics g, int mx, int my, long now) {
        int hot = lotUnder(mx, my);
        for (int i = 0; i < 12; i++) {
            int[] r = lotRect(i);
            float u = r[2] / 16f;
            boolean taken = NB_AREA[i] > 0;
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[2], taken ? 0xFF151515 : i == bought ? 0xFF16140C : 0xFF0B0B0B);
            g.renderOutline(r[0], r[1], r[2], r[2], i == hot && !taken && bought < 0 ? 0xFF6A5A20 : 0xFF2A2A2A);
            if (taken) {
                int a = NB_AREA[i], q = Math.round(a * u), o = (r[2] - q) / 2;
                g.fill(r[0] + o, r[1] + o, r[0] + o + q, r[1] + o + q, 0x478A8A86);
                g.renderOutline(r[0] + o, r[1] + o, q, q, 0xFF8A8A86);
                label(g, NEIGHBOURS[i], r[0] + 2, r[1] + r[2] - 9, 0.75f, SOFT);
                if (a == 16) label(g, "★", r[0] + r[2] - 9, r[1] + 1, 1f, YELLOW);
            } else if (i == bought) {
                float pop = Ui.back((now - actAt) / 500f);
                float q = 8 * u * pop, qx = r[0] + (boughtX + 4) * u - q / 2, qz = r[1] + (boughtZ + 4) * u - q / 2;
                g.fill(Math.round(qx), Math.round(qz), Math.round(qx + q), Math.round(qz + q), 0x55FFD23F);
                g.renderOutline(Math.round(qx), Math.round(qz), Math.max(1, Math.round(q)), Math.max(1, Math.round(q)), YELLOW);
                label(g, "TUYA", r[0] + 2, r[1] + r[2] - 9, 0.75f, YELLOW);
                float f = Math.min(1, (now - actAt) / 900f);
                int rr = Math.round(r[2] / 2f + f * 30);
                g.renderOutline(r[0] + r[2] / 2 - rr, r[1] + r[2] / 2 - rr, rr * 2, rr * 2, alpha(YELLOW, 1 - f));
            } else if (i == hot && bought < 0) {   // the square follows the mouse
                int[] c = corner(r, mx, my);
                int qx = Math.round(r[0] + c[0] * u), qz = Math.round(r[1] + c[1] * u), q = Math.round(8 * u);
                g.fill(qx, qz, qx + q, qz + q, alpha(YELLOW, 0.2f + 0.1f * (float) Math.sin(now / 160.0)));
                CityMapScreen.dashed(g, qx, qz, q, YELLOW, now);
            }
        }
        int[] last = lotRect(11);
        label(g, bought >= 0 ? "TU CASA VA AHÍ: 8×8 Y CRECE" : "DOBLE CLICK: TU CASA ACÁ · 10 DIAMANTES", lotRect(0)[0], last[1] + last[2] + 8, 1f, bought >= 0 ? YELLOW : SOFT);
    }

    // ---------------------------------------------------------------- 4. saving = going back home (with the maps)

    static final Item[] HAUL = {Items.DIAMOND, Items.IRON_INGOT, Items.GOLDEN_APPLE, Items.DIAMOND};

    int[] pozoMap() { int w = Math.min(150, (sw() - 60) / 2), h = Math.min(100, sh() - 84); return new int[]{sx() + 14, sy() + 12, w, h}; }
    int[] cityMap() { int[] p = pozoMap(); return new int[]{sx() + sw() - 14 - p[2], p[1], p[2], p[3]}; }

    void save(GuiGraphics g, int mx, int my, long now) {
        int[] pm = pozoMap(), cm = cityMap();
        // EL POZO: the generic black-and-red map, you, a terminal that's on and one that's off
        GenericMap.draw(g, pm[0], pm[1], pm[2], pm[3], 40, 60, 0.9f, 1);
        g.renderOutline(pm[0], pm[1], pm[2], pm[3], LINE);
        label(g, "EL POZO", pm[0] + 4, pm[1] + 4, 1f, BONE);
        int youX = pm[0] + pm[2] / 3, youY = pm[1] + pm[3] * 2 / 3, onX = pm[0] + pm[2] * 3 / 4, onY = pm[1] + pm[3] / 3;
        if (saveStep == 0) { g.fill(youX - 2, youY - 2, youX + 3, youY + 3, TEXT); label(g, "VOS", youX + 5, youY - 4, 0.75f, TEXT); }
        SpawnScreen.monitor(g, pm[0] + 18, pm[1] + pm[3] - 26, 0xFF444444);
        boolean hotTerm = saveStep == 0 && Math.abs(mx - onX) < 10 && Math.abs(my - onY) < 10;
        SpawnScreen.monitor(g, onX - 7, onY - 6, alpha(RED, 0.6f + 0.4f * (float) Math.sin(now / 150.0)));
        if (hotTerm) g.renderOutline(onX - 10, onY - 9, 20, 18, TEXT);
        label(g, "PRENDIDA", onX - 14, onY + 7, 0.75f, RED);
        // LA CIUDAD: blueprint lots and your house
        g.fill(cm[0], cm[1], cm[0] + cm[2], cm[1] + cm[3], 0xFF0A0A0A);
        int cell = Math.max(10, cm[2] / 6);
        for (int lx = 0; lx < cm[2] / cell; lx++) for (int lz = 0; lz < cm[3] / cell; lz++) g.renderOutline(cm[0] + 3 + lx * cell, cm[1] + 14 + lz * cell, cell - 3, cell - 3, 0xFF222222);
        int hx = cm[0] + 3 + 2 * cell, hz = cm[1] + 14 + cell;
        g.fill(hx + 2, hz + 2, hx + cell - 5, hz + cell - 5, 0x66FFD23F);
        g.renderOutline(hx + 2, hz + 2, cell - 7, cell - 7, YELLOW);
        g.renderOutline(cm[0], cm[1], cm[2], cm[3], LINE);
        label(g, "LA CIUDAD", cm[0] + 4, cm[1] + 4, 1f, YELLOW);
        label(g, "TU CASA", hx - 2, hz + cell - 2, 0.75f, YELLOW);
        // the trip: from the terminal to your house
        if (saveStep >= 1) {
            float f = Math.min(1, (now - actAt) / 1100f);
            int n = 26;
            for (int k = 0; k < n; k++) {
                float s = k / (float) n;
                if (s > f) break;
                int px = Math.round(onX + (hx + cell / 2f - onX) * s), py = Math.round(onY + (hz - onY) * s - (float) Math.sin(s * Math.PI) * 26);
                if (k % 2 == 0) g.fill(px, py, px + 2, py + 2, BONE);
            }
            if (f >= 1) { g.fill(hx + cell / 2 - 2, hz + cell / 2 - 2, hx + cell / 2 + 3, hz + cell / 2 + 3, TEXT); label(g, "VOS", hx + cell / 2 + 4, hz + cell / 2 - 4, 0.75f, TEXT); }
        }
        // what you carry: red until saved, bone after
        int iy = pm[1] + pm[3] + 12, ix = sx() + 14;
        for (int i = 0; i < HAUL.length; i++) {
            boolean saved = saveStep >= 2 && now - actAt > i * 140L;
            slot(g, HAUL[i], ix + i * 26, iy, saved, 1);
        }
        label(g, saveStep >= 2 ? "GUARDADO: SI MORÍS, VUELVE CON VOS" : "SIN GUARDAR: SI MORÍS EN EL POZO, SE PIERDE", ix, iy + 28, 1f, saveStep >= 2 ? BONE : RED);
        if (saveStep == 1 && now - actAt > 1100) {   // at home: the button
            int bx = cm[0], by = cm[1] + cm[3] + 10, bw = 110;
            boolean hot = mx >= bx && mx < bx + bw && my >= by && my < by + 20;
            g.fill(bx, by, bx + bw, by + 20, hot ? BONE : alpha(BONE, 0.85f));
            label(g, "GUARDAR", bx + 8, by + 6, 1f, INK);
            ClientEvents.icon(g, Items.DIAMOND, bx + bw - 30, by + 2, 0.75f);
            label(g, "5", bx + bw - 16, by + 6, 1f, INK);
        }
        if (saveStep == 0) label(g, "1. TOCÁ LA TERMINAL PRENDIDA", pm[0], pm[1] - 10, 1f, alpha(TEXT, 0.6f + 0.4f * (float) Math.sin(now / 300.0)));
        if (saveStep == 1 && now - actAt > 1100) label(g, "2. EN TU CASA: GUARDAR", cm[0], cm[1] - 10, 1f, alpha(TEXT, 0.6f + 0.4f * (float) Math.sin(now / 300.0)));
    }

    // ---------------------------------------------------------------- 5. the house grows: locked houses and the size chart

    void grow(GuiGraphics g, int mx, int my, long now) {
        int x = sx() + 10, w = sw() - 20;
        Houses.row(g, x, sy() + 14, w, demoLvl, true, 1, now);
        int cy = sy() + 70;
        label(g, "VOS CONTRA LA CIUDAD", x, cy, 1f, TEXT);
        List<Integer> others = List.of(1601, 1201, 1001, 1001, 801, 801, 801, 801);
        int area = Math.min(16, 8 + 2 * demoLvl);
        java.util.List<Integer> all = new java.util.ArrayList<>(others);
        all.add(area * 100 + 1);
        all.sort((p, q) -> Float.compare(Houses.side(q / 100, q % 100), Houses.side(p / 100, p % 100)));
        int chartW = Math.min(w - 130, 260);
        Houses.chart(g, x, cy + 10, chartW, Math.max(40, sh() - 110), area, 1, true, all, 1, 1);
        int bx = x + chartW + 16, by = cy + 18, bw = 110;
        int cost = 10 << demoLvl;
        boolean max = demoLvl >= 4, hot = !max && mx >= bx && mx < bx + bw && my >= by && my < by + 20;
        g.fill(bx, by, bx + bw, by + 20, max ? LINE : hot ? YELLOW : alpha(YELLOW, 0.85f));
        label(g, max ? "¡ENORME!" : "MEJORAR · " + cost + " DIAMANTES", bx + 8, by + 6, 1f, INK);
        label(g, "NIVEL " + demoLvl + " · " + area + "×" + area, bx, by + 28, 1.2f, YELLOW);
        body(g, "cada nivel cuesta el doble", bx, by + 44, MUTED);
        body(g, "y pide un viaje guardado más", bx, by + 54, MUTED);
    }

    // ---------------------------------------------------------------- 6. death

    void death(GuiGraphics g, int mx, int my, long now) {
        Item[] row = {Items.DIAMOND, Items.IRON_SWORD, Items.BREAD, Items.DIAMOND, Items.GOLD_INGOT, Items.TORCH};
        boolean[] saved = {true, true, false, false, false, true};
        int x0 = sx() + 20, y0 = sy() + 24;
        float f = died ? Math.min(1, (now - actAt) / 1100f) : 0;
        // where they end up: the pozo map (lost) and your room (kept)
        int mapX = x0, mapY = y0 + 70, mapW = Math.min(150, sw() / 2 - 30), mapH = Math.max(40, sh() - 120);
        int roomX = sx() + sw() - 20 - mapW;
        if (died) {
            GenericMap.draw(g, mapX, mapY, mapW, mapH, 90, 30, 0.8f, 1);
            g.renderOutline(mapX, mapY, mapW, mapH, RED);
            label(g, "EL POZO · QUEDA TIRADO ACÁ", mapX, mapY - 10, 1f, RED);
            int xx = mapX + mapW / 2, xy = mapY + mapH / 2;
            for (int k = -3; k <= 3; k++) { g.fill(xx + k, xy + k, xx + k + 1, xy + k + 1, TEXT); g.fill(xx + k, xy - k, xx + k + 1, xy - k + 1, TEXT); }
            g.fill(roomX, mapY, roomX + mapW, mapY + mapH, 0xFF101010);
            g.renderOutline(roomX, mapY, mapW, mapH, BONE);
            label(g, "TU HABITACIÓN · VOLVÉS CON ESTO", roomX, mapY - 10, 1f, BONE);
            SpawnScreen.monitor(g, roomX + mapW / 2 - 7, mapY + 8, RED);
        }
        int lost = 0, kept = 0;
        for (int i = 0; i < row.length; i++) {
            int x = x0 + i * 26, y = y0;
            if (died) {
                int tx, ty;
                if (saved[i]) { tx = roomX + 10 + kept * 24; ty = mapY + mapH - 26; kept++; }
                else { tx = mapX + mapW / 2 - 30 + lost * 22; ty = mapY + mapH / 2 + 6; lost++; }
                x = Math.round(x + (tx - x) * Ui.smooth(f));
                y = Math.round(y + (ty - y) * Ui.smooth(f));
            }
            slot(g, row[i], x, y, saved[i], 1);
        }
        if (!died) label(g, "HUESO = GUARDADO   ROJO = SIN GUARDAR", x0, y0 + 30, 1f, MUTED);
        if (died && f < 0.35f) g.fill(sx() + 1, sy() + 1, sx() + sw() - 1, sy() + sh() - 1, alpha(0xFFFF1F3D, (0.35f - f) * 0.9f));
        int bx = x0, by = y0 + 44, bw = 130;
        if (!died) {
            boolean hot = mx >= bx && mx < bx + bw && my >= by && my < by + 20;
            g.fill(bx, by, bx + bw, by + 20, hot ? RED : alpha(RED, 0.85f));
            label(g, "MORIR EN EL POZO", bx + 8, by + 6, 1f, INK);
        } else label(g, "PERDISTE 3 · TE QUEDAN 3", x0 + 170, y0 + 4, 1.2f, TEXT);
    }

    // ---------------------------------------------------------------- 7. back to the pozo, on the map

    int[][] PCS = {{-50, -20}, {40, -30}, {20, 35}, {-30, 30}};

    void back(GuiGraphics g, int mx, int my, long now) {
        int size = Math.min(sw() - 40, sh() - 30), cx = sx() + sw() / 2, cy = sy() + (sh() - 20) / 2;
        GenericMap.draw(g, cx - size / 2, cy - size / 2, size, size, 20, 20, 0.8f, 0.9f);
        g.renderOutline(cx - size / 2, cy - size / 2, size, size, LINE);
        for (int r = 1; r <= 2; r++) { int rr = size / 2 * r / 3; g.renderOutline(cx - rr, cy - rr, rr * 2, rr * 2, 0x33F4F4F2); }
        Loading.pozo(g, cx, cy, 14, TEXT, RED, 0.5f);
        label(g, "INICIO", cx + 10, cy - 4, 1f, RED);
        for (int i = 0; i < PCS.length; i++) {
            int px = cx + PCS[i][0] * size / 140, py = cy + PCS[i][1] * size / 140;
            boolean hot = Math.abs(mx - px) < 10 && Math.abs(my - py) < 10;
            g.fill(px - 9, py - 8, px + 9, py + 8, 0xC0070707);
            SpawnScreen.monitor(g, px - 7, py - 6, i == picked ? YELLOW : hot ? TEXT : BONE);
            label(g, "#" + (1200 + i * 317), px + 9, py - 4, 1f, i == picked ? YELLOW : TEXT);
        }
        if (picked >= 0) {
            float f = Math.min(1, (now - actAt) / 800f);
            int px = cx + PCS[picked][0] * size / 140, py = cy + PCS[picked][1] * size / 140;
            int r = Math.round(f * 30);
            g.renderOutline(px - r, py - r, r * 2, r * 2, alpha(YELLOW, 1 - f));
            label(g, "APARECÉS EN LA TERMINAL", sx() + 8, sy() + 6, 1f, YELLOW);
        }
    }

    // ---------------------------------------------------------------- EL POZO pages

    long cycleAt = Util.getMillis();
    int[][] MAP_PCS = {{-46, -18, 0}, {38, -26, 1}, {12, 34, 0}};
    double seekX = 0.73, seekY = 0.31;

    /** Accelerated terminal clock for the demo: 3 s on, 5 s off. */
    boolean demoOn(long now) { return (now - cycleAt) % 8000 < 3000; }

    void pozo(GuiGraphics g, int mx, int my, long now) {
        int cx = sx() + sw() / 2, cy = sy() + (sh() - 20) / 2;
        switch (page) {
            case 0 -> {   // the map with terminals: only one is on
                int size = Math.min(sw() - 40, sh() - 34);
                GenericMap.draw(g, cx - size / 2, cy - size / 2, size, size, 60, 40, 0.8f, 1);
                g.renderOutline(cx - size / 2, cy - size / 2, size, size, LINE);
                g.fill(cx - 2, cy - 2, cx + 3, cy + 3, TEXT);
                label(g, "VOS", cx + 5, cy - 4, 0.75f, TEXT);
                for (int[] p : MAP_PCS) {
                    int px = cx + p[0] * size / 120, py = cy + p[1] * size / 120;
                    boolean on = p[2] == 1;
                    int c = on ? alpha(RED, 0.6f + 0.4f * (float) Math.sin(now / 150.0)) : 0xFF666666;
                    g.fill(px - 9, py - 8, px + 9, py + 8, 0xC0070707);
                    SpawnScreen.monitor(g, px - 7, py - 6, c);
                    label(g, on ? "PRENDIDA" : "APAGADA · 3:12", px + 9, py - 4, 1f, on ? RED : SOFT);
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
                GenericMap.draw(g, x0, y0, size, size, 120, 80, 0.7f, 0.55f);
                g.renderOutline(x0, y0, size, size, LINE);
                double tx = x0 + seekX * size, ty = y0 + seekY * size;
                double d = Math.hypot(mx - tx, my - ty) / size;
                float sig = (float) Math.max(0, 1 - d * 2.2);
                for (int k = 0; k < 5; k++) { int bh = 6 + k * 4, bx = x0 + size + 8 + k * 7; g.fill(bx, y0 + 30 - bh, bx + 5, y0 + 30, sig > k / 5f ? RED : LINE); }
                if (sig > 0.1f && (now / Math.max(60, (long) (600 * (1 - sig)))) % 2 == 0) g.renderOutline(mx - 6, my - 6, 12, 12, alpha(RED, sig));
                if (done[page]) SpawnScreen.monitor(g, (int) tx - 7, (int) ty - 6, RED);
            }
            default -> {
                int bx = cx - 50, by = cy + 16;
                g.fill(bx, by, bx + 100, by + 20, done[page] ? LINE : alpha(BONE, 0.9f));
                label(g, "ENTENDIDO", bx + 22, by + 6, 1f, INK);
                for (int k = 0; k < 6; k++) slot(g, k % 3 == 0 ? Items.DIAMOND : k % 3 == 1 ? Items.IRON_INGOT : Items.GOLD_INGOT, cx - 72 + k * 24, cy - 26, false, 1);
                label(g, "ROJO = SIN GUARDAR", cx - 72, cy - 4, 1f, RED);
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
            default -> { if (Math.abs(mx - cx) < 50 && my >= cy + 16 && my < cy + 36) complete(); }
        }
        return true;
    }

    // ---------------------------------------------------------------- input

    @Override public boolean mouseReleased(double rx, double ry, int b) { return super.mouseReleased(rx / k, ry / k, b); }
    @Override public boolean mouseDragged(double rx, double ry, int b, double dx, double dy) { return super.mouseDragged(rx / k, ry / k, b, dx / k, dy / k); }
    @Override public void mouseMoved(double rx, double ry) { super.mouseMoved(rx / k, ry / k); }

    @Override
    public boolean mouseClicked(double rx, double ry, int button) {
        double mx = rx / k, my = ry / k;
        if (super.mouseClicked(mx, my, button)) return true;
        if (kind == 1) return pozoClick(mx, my);
        long now = Util.getMillis();
        switch (page) {
            case 0 -> {
                for (int i = 0; i < 4; i++) {
                    int[] r = flowBox(i);
                    if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                        if (i == loopStep) { loopStep++; actAt = now; click(); if (loopStep == 4) complete(); }
                        else if (i > loopStep) loopStep = 0;
                    }
                }
            }
            case 1 -> {
                int ox = sx() + sw() / 2 - 100, oy = sy() + 16;
                if (hits < 3 && mx >= ox + 64 && mx < ox + 80 && my >= oy + 32 && my < oy + 48) {
                    hits++; actAt = now; click();
                    if (hits == 3) complete();
                }
            }
            case 2 -> {
                int l = lotUnder(mx, my);
                if (bought < 0 && l >= 0 && NB_AREA[l] == 0) {
                    if (l == lastClickLot && now - lastClickAt < 380) {
                        int[] c = corner(lotRect(l), mx, my);
                        bought = l; boughtX = c[0]; boughtZ = c[1]; actAt = now; complete();
                    } else { lastClickLot = l; lastClickAt = now; click(); }
                }
            }
            case 3 -> {
                int[] pm = pozoMap(), cm = cityMap();
                int onX = pm[0] + pm[2] * 3 / 4, onY = pm[1] + pm[3] / 3;
                if (saveStep == 0 && Math.abs(mx - onX) < 10 && Math.abs(my - onY) < 10) { saveStep = 1; actAt = now; click(); }
                else if (saveStep == 1 && now - actAt > 1100 && mx >= cm[0] && mx < cm[0] + 110 && my >= cm[1] + cm[3] + 10 && my < cm[1] + cm[3] + 30) { saveStep = 2; actAt = now; complete(); }
            }
            case 4 -> {
                int x = sx() + 10, w = sw() - 20, chartW = Math.min(w - 130, 260), bx = x + chartW + 16, by = sy() + 70 + 18;
                if (demoLvl < 4 && mx >= bx && mx < bx + 110 && my >= by && my < by + 20) { demoLvl++; actAt = now; click(); complete(); }
            }
            case 5 -> { int bx = sx() + 20, by = sy() + 24 + 44; if (!died && mx >= bx && mx < bx + 130 && my >= by && my < by + 20) { died = true; complete(); actAt = now; } }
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

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    /** Words wrapped to a pixel width with the body font. */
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
