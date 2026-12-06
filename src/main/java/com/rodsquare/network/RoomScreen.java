package com.rodsquare.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import static com.rodsquare.network.Ui.*;

/**
 * The computer in your room. It boots, then everything you need comes in with a little motion: the big button to
 * the city, your house (level, size, what the next one costs), your numbers counting up, and the shop, where for
 * now you buy pictures for your walls with any image or GIF from your PC.
 */
public class RoomScreen extends Screen {
    /** Images being uploaded for a picture: media key -> picture index. */
    static final Map<String, Integer> PENDING = new HashMap<>();
    static int target = -1;   // the picture a dropped file goes to

    final long openedAt = Util.getMillis();
    float k = 1;
    final List<AbstractWidget> anim = new ArrayList<>();
    final List<Long> animAt = new ArrayList<>();

    RoomScreen() { super(Component.literal("TU PC")); }

    static final int W = 600, H = 330, BOOT = 2400;

    JsonObject me() { return NetClient.me; }
    boolean owned() { return NetClient.i(me(), "house", -1) >= 0; }
    JsonArray frames() { return NetClient.arr(NetClient.roomState, "frames"); }

    <T extends AbstractWidget> T add(T w, int delay) { addRenderableWidget(w); anim.add(w); animAt.add((long) BOOT + delay); return w; }

    @Override
    protected void init() {
        anim.clear(); animAt.clear();
        int realW = minecraft.getWindow().getGuiScaledWidth(), realH = minecraft.getWindow().getGuiScaledHeight();
        k = Math.min(3f, Math.min(realW / (float) W, realH / (float) H));
        width = Math.round(realW / k); height = Math.round(realH / k);
        int ox = (width - W) / 2;
        add(new NButton(ox + 18, 58, 200, 34, ClientEvents.vt("ENTRAR A LA CIUDAD"), b -> { NetClient.send("roomGo", null); onClose(); }, false).primary(RED), 0);
        int lvl = NetClient.i(me(), "level", 0), next = NetClient.i(me(), "next", 0);
        if (owned() && next > 0)
            add(new NButton(ox + 30, 202, 176, 18, ClientEvents.vt("MEJORAR · " + next + " DIAMANTES"), b -> NetClient.send("houseUp", null), false).primary(YELLOW), 180);
        else if (!owned())
            add(new NButton(ox + 30, 202, 176, 18, ClientEvents.vt("ELEGIR DÓNDE EN EL MAPA"), b -> minecraft.setScreen(new CityMapScreen()), false).primary(YELLOW), 180);
        add(new NButton(ox + 18, 232, 200, 18, ClientEvents.vt("VER EL MAPA DE LA CIUDAD  [M]"), b -> minecraft.setScreen(new CityMapScreen()), false).accent(YELLOW), 220);
        int price = NetClient.i(NetClient.roomState, "price", Rooms.FRAME_PRICE), max = NetClient.i(NetClient.roomState, "max", Rooms.FRAMES.length);
        NButton buy = add(new NButton(ox + 414, 136, 160, 18, ClientEvents.vt("COMPRAR · " + price + " DIAMANTES"), b -> NetClient.send("shopBuy", Map.of("item", "foto")), false).primary(CYAN), 300);
        buy.active = frames().size() < max;
        if (!owned()) add(new NButton(ox + 414, 252, 160, 18, ClientEvents.vt("ELEGIR LUGAR · " + Plots.HOME_PRICE + " DIAMANTES"), b -> minecraft.setScreen(new CityMapScreen()), false).primary(YELLOW), 340);
        for (int i = 0; i < frames().size() && i < 6; i++) {
            int idx = i;
            add(new NButton(ox + 520, 196 + i * 17, 54, 15, ClientEvents.vt("CAMBIAR"), b -> pick(idx), false).accent(CYAN), 340 + i * 40);
        }
        add(new NButton(ox + 406, 296, 84, 18, ClientEvents.vt("TUTORIAL"), b -> minecraft.setScreen(new TutorialScreen()), false).accent(BONE), 420);
        add(new NButton(ox + 494, 296, 88, 18, ClientEvents.vt("MENÚ  [N]"), b -> minecraft.setScreen(new MenuScreen()), false).accent(RED), 440);
        NHud.pcOpened = true;
    }

    /** Choose the image for picture i: from the system dialog, or drop a file on this screen. */
    static void pick(int i) {
        target = i;
        java.nio.file.Path p = Pick.file();
        if (p == null) { NetworkMod.toasts.add(new NetworkMod.Toast(0x00E5FF, "TU CUADRO", "ARRASTRÁ UNA IMAGEN|Soltá un PNG, JPG, WEBP o GIF sobre la pantalla de la PC.")); return; }
        use(p, i);
    }

    static void use(java.nio.file.Path p, int i) {
        try {
            String key = Images.importFile(p);
            PENDING.put(key, i);
            Images.upload(key);
        } catch (Exception e) {
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "TU CUADRO", e.getMessage() == null ? "No se pudo abrir la imagen." : e.getMessage()));
        }
    }

    /** The server has the image: hang it. */
    static void uploaded(String key) {
        Integer i = PENDING.remove(key);
        if (i != null) NetClient.send("frameSet", Map.of("i", i, "key", key));
    }

    @Override
    public void onFilesDrop(List<java.nio.file.Path> files) {
        if (files.isEmpty()) return;
        int i = target >= 0 ? target : frames().size() - 1;
        if (i < 0) { NetworkMod.toasts.add(new NetworkMod.Toast(0x00E5FF, "TIENDA", "PRIMERO UN CUADRO|Comprá un cuadro y después soltá la imagen.")); return; }
        use(files.get(0), i);
    }

    // ------------------------------------------------------------------ drawing

    float t(long now, int delay, int dur) { return easeOut((now - openedAt - BOOT - delay) / (float) dur); }

    int count(long now, int delay, int value) { return Math.round(value * easeOut((now - openedAt - BOOT - delay) / 1300f)); }

    @Override
    public void render(GuiGraphics g, int rmx, int rmy, float pt) {
        int mx = Math.round(rmx / k), my = Math.round(rmy / k);
        long now = Util.getMillis();
        for (int i = 0; i < anim.size(); i++) anim.get(i).setAlpha(easeOut((now - openedAt - animAt.get(i)) / 260f));
        g.pose().pushPose();
        g.pose().scale(k, k, 1);
        draw(g, now);
        super.render(g, mx, my, pt);
        g.pose().popPose();
    }

    void draw(GuiGraphics g, long now) {
        float in = easeOut((now - openedAt) / 300f);
        g.fill(0, 0, width, height, alpha(0xF6050505, in));
        Loading.grain(g, width, height, 0.45f * in);
        for (int y = 0; y < height; y += 3) g.fill(0, y, width, y + 1, alpha(0xFF000000, 0.22f * in));   // the screen's lines
        int ox = (width - W) / 2;
        long boot = now - openedAt;
        if (boot < BOOT + 300) {   // boot text
            String[] lines = {"> NETWORK OS 0.25", "> conectando con la ciudad…", "> hola, " + minecraft.player.getGameProfile().getName()};
            float fade = 1 - Math.max(0, (boot - BOOT) / 300f);
            for (int i = 0; i < lines.length; i++) {
                int chars = (int) Math.max(0, Math.min(lines[i].length(), (boot - i * 320) / 22));
                if (chars > 0) label(g, lines[i].substring(0, chars), ox + 18, 60 + i * 14, 1.2f, alpha(i == 2 ? YELLOW : SOFT, fade));
            }
            if (boot < BOOT) return;
        }
        float a = t(now, 0, 300);
        // header
        label(g, "TU PC", ox + 18, 16, 2.4f, alpha(TEXT, a));
        String clock = String.format("%02d:%02d", LocalTime.now().getHour(), LocalTime.now().getMinute());
        label(g, clock, ox + W - 18 - width(clock, 1.6f), 16, 1.6f, alpha(SOFT, a));
        int inCity = NetClient.i(NetClient.roomPc, "city", 0);
        String who = inCity + (inCity == 1 ? " PERSONA EN LA CIUDAD" : " PERSONAS EN LA CIUDAD");
        label(g, who, ox + W - 18 - width(who, 1f), 34, 1f, alpha(inCity > 0 ? GREEN : MUTED, a));
        g.fill(ox + 18, 46, ox + W - 18, 47, alpha(LINE, a));
        body(g, "la gente, las casas y el pozo", ox + 18, 96, alpha(MUTED, t(now, 60, 300)));
        house(g, ox + 18, 112, now);
        numbers(g, ox + 232, 58, now);
        shop(g, ox + 406, 58, now);
        loop(g, ox + 18, 268, now);
    }

    /** Your house: picture, level, size, and how close you are to the next level. */
    void house(GuiGraphics g, int x, int y, long now) {
        float a = t(now, 120, 300);
        int slide = Math.round((1 - a) * -10);
        x += slide;
        g.fill(x, y, x + 200, y + 112, alpha(PANEL, a));
        g.renderOutline(x, y, 200, 112, alpha(LINE, a));
        g.fill(x, y, x + 2, y + 112, alpha(YELLOW, a));
        int lvl = NetClient.i(me(), "level", 0), area = NetClient.i(me(), "area", 8), next = NetClient.i(me(), "next", 0), safe = NetClient.i(NetClient.roomPc, "safe", NetClient.i(me(), "safe", 0));
        label(g, "TU CASA", x + 10, y + 7, 1f, alpha(MUTED, a));
        if (owned()) {
            Houses.draw(g, x + 10, y + 20, 44, lvl, 0, a, now);
            label(g, "NIVEL " + lvl, x + 64, y + 22, 1.8f, alpha(YELLOW, a));
            label(g, Houses.NAMES[Math.min(lvl, Houses.NAMES.length - 1)], x + 64, y + 42, 1f, alpha(SOFT, a));
            body(g, area + "×" + area + " bloques · " + NetClient.i(me(), "lots", 1) + (NetClient.i(me(), "lots", 1) == 1 ? " lote" : " lotes"), x + 64, y + 54, alpha(MUTED, a));
            if (next > 0) {
                float f = Math.min(1, safe / (float) next) * t(now, 400, 900);
                g.fill(x + 10, y + 72, x + 190, y + 76, alpha(0xFF2A2A2A, a));
                g.fill(x + 10, y + 72, x + 10 + Math.round(180 * f), y + 76, alpha(safe >= next ? YELLOW : CYAN, a));
                body(g, Math.min(safe, next) + " / " + next + " DIAMANTES para el nivel " + (lvl + 1), x + 10, y + 79, alpha(safe >= next ? YELLOW : SOFT, a));
            } else label(g, "NIVEL MÁXIMO", x + 10, y + 74, 1.2f, alpha(YELLOW, a));
        } else {
            Houses.draw(g, x + 10, y + 20, 44, 0, 1, a, now);
            label(g, "SIN CASA", x + 64, y + 22, 1.8f, alpha(YELLOW, a));
            body(g, "Elegí un lugar en la ciudad.", x + 64, y + 44, alpha(SOFT, a));
            body(g, "La primera cuesta " + Plots.HOME_PRICE + " diamantes.", x + 64, y + 55, alpha(MUTED, a));
            body(g, "Los diamantes salen de EL POZO.", x + 10, y + 79, alpha(MUTED, a));
        }
    }

    /** Your numbers, counting up one after another. */
    void numbers(GuiGraphics g, int x, int y, long now) {
        float a = t(now, 160, 300);
        label(g, "TUS NÚMEROS", x, y, 1.2f, alpha(TEXT, a));
        Object[][] rows = {
            {Items.DIAMOND, NetClient.i(NetClient.roomPc, "safe", NetClient.i(me(), "safe", 0)), "diamantes para gastar", CYAN},
            {Items.CHEST, NetClient.i(me(), "exp", 0), "viajes completos", BONE},
            {Items.DIAMOND_ORE, NetClient.i(me(), "diamonds", 0), "diamantes traídos", CYAN},
            {Items.BARREL, NetClient.i(me(), "secured", 0), "objetos guardados", BONE},
            {Items.REDSTONE, NetClient.i(me(), "lost", 0), "objetos perdidos", RED},
            {Items.SKELETON_SKULL, NetClient.i(me(), "deaths", 0), "muertes", RED}};
        for (int i = 0; i < rows.length; i++) {
            float ra = t(now, 220 + i * 110, 280);
            int ry = y + 16 + i * 30, slide = Math.round((1 - ra) * 8);
            g.fill(x, ry, x + 160, ry + 27, alpha(PANEL, ra));
            g.fill(x, ry, x + 2, ry + 27, alpha((Integer) rows[i][3], ra));
            ClientEvents.icon(g, (Item) rows[i][0], x + 7 + slide, ry + 5, 1f);
            label(g, String.valueOf(count(now, 220 + i * 110, (Integer) rows[i][1])), x + 28 + slide, ry + 3, 1.5f, alpha((Integer) rows[i][3], ra));
            body(g, (String) rows[i][2], x + 28 + slide, ry + 17, alpha(MUTED, ra));
        }
    }

    /** The shop: for now, pictures. */
    void shop(GuiGraphics g, int x, int y, long now) {
        float a = t(now, 260, 300);
        label(g, "TIENDA", x, y, 1.2f, alpha(TEXT, a));
        g.fill(x, y + 16, x + 176, y + 102, alpha(PANEL, a));
        g.renderOutline(x, y + 16, 176, 86, alpha(LINE, a));
        // a picture frame with a little animated scene
        int fx = x + 8, fy = y + 24, fw = 46, fh = 34;
        g.fill(fx - 3, fy - 3, fx + fw + 3, fy + fh + 3, alpha(0xFF3B2A1A, a));
        g.fill(fx, fy, fx + fw, fy + fh, alpha(0xFF0B0B0B, a));
        float sun = (now % 4000) / 4000f;
        g.fill(fx + 4 + Math.round(sun * 30), fy + 6, fx + 12 + Math.round(sun * 30), fy + 14, alpha(YELLOW, a));
        g.fill(fx, fy + 24, fx + fw, fy + fh, alpha(0xFF3A0B12, a));
        g.fill(fx + 10, fy + 18, fx + 24, fy + fh, alpha(0xFF7A1222, a));
        label(g, "CUADRO", x + 62, y + 22, 1.4f, alpha(CYAN, a));
        body(g, "Un cuadro de verdad:", x + 62, y + 38, alpha(SOFT, a));
        body(g, "lo colgás en tu casa", x + 62, y + 48, alpha(SOFT, a));
        body(g, "con tu imagen.", x + 62, y + 58, alpha(SOFT, a));
        JsonArray f = frames();
        int max = NetClient.i(NetClient.roomState, "max", Rooms.FRAMES.length);
        if (!owned()) {   // the parcel, sold like the picture: its own card
            int py = y + 110;
            g.fill(x, py, x + 176, py + 86, alpha(PANEL, a));
            g.renderOutline(x, py, 176, 86, alpha(YELLOW, a * 0.6f));
            int grow = 14 + Math.round(8 * (0.5f + 0.5f * (float) Math.sin(now / 600.0)));
            g.renderOutline(x + 8, py + 8, 46, 34, alpha(LINE, a));
            g.fill(x + 31 - grow / 2, py + 25 - grow / 2, x + 31 + grow / 2, py + 25 + grow / 2, alpha(YELLOW, a * 0.8f));
            label(g, "PARCELA", x + 62, py + 6, 1.4f, alpha(YELLOW, a));
            body(g, "Tu lugar en la ciudad:", x + 62, py + 22, alpha(SOFT, a));
            body(g, "construís, guardás", x + 62, py + 32, alpha(SOFT, a));
            body(g, "y la agrandás.", x + 62, py + 42, alpha(SOFT, a));
            return;
        }
        label(g, "TUS CUADROS · " + f.size() + " DE " + max, x, y + 122, 1f, alpha(SOFT, a));
        if (f.isEmpty()) body(g, "Todavía ninguno.", x, y + 138, alpha(MUTED, a));
        for (int i = 0; i < f.size() && i < 6; i++) {
            int ry = y + 138 + i * 17;
            String key = f.get(i).getAsString();
            g.fill(x, ry, x + 110, ry + 15, alpha(PANEL, a));
            if (!key.isEmpty()) { g.pose().pushPose(); g.pose().translate(x + 2, ry + 2, 0); Images.draw(g, key, 16, 11, 0, 1, 1, a); g.pose().popPose(); }
            else g.renderOutline(x + 2, ry + 2, 16, 11, alpha(MUTED, a));
            body(g, key.isEmpty() ? "sin imagen" : "colgado", x + 24, ry + 4, alpha(key.isEmpty() ? YELLOW : MUTED, a));
        }
    }

    /** Everything comes down to this: the pozo gives diamonds, diamonds make your house bigger. */
    void loop(GuiGraphics g, int x, int y, long now) {
        float a = t(now, 380, 300);
        String[] steps = {"EL POZO", "DIAMANTES", "TU CASA", "MÁS GRANDE"};
        int[] cols = {BONE, CYAN, YELLOW, YELLOW};
        int w = 86, gap = 10;
        for (int i = 0; i < 4; i++) {
            int bx = x + i * (w + gap);
            g.fill(bx, y, bx + w, y + 22, alpha(PANEL, a));
            g.renderOutline(bx, y, w, 22, alpha(cols[i], a * 0.7f));
            label(g, steps[i], bx + (w - width(steps[i], 1f)) / 2, y + 7, 1f, alpha(cols[i], a));
            if (i < 3) label(g, ">", bx + w + 2, y + 7, 1f, alpha(MUTED, a));
        }
        float f = (now % 3200) / 3200f;
        int dx = x + Math.round(f * (4 * w + 3 * gap - 12));
        ClientEvents.icon(g, Items.DIAMOND, dx, y - 13, 0.75f);
        body(g, "todo se resume en esto: diamantes para agrandar tu casa", x, y + 28, alpha(MUTED, a));
    }

    @Override public boolean mouseClicked(double rx, double ry, int b) { return super.mouseClicked(rx / k, ry / k, b); }
    @Override public boolean mouseReleased(double rx, double ry, int b) { return super.mouseReleased(rx / k, ry / k, b); }
    @Override public boolean mouseDragged(double rx, double ry, int b, double dx, double dy) { return super.mouseDragged(rx / k, ry / k, b, dx / k, dy / k); }
    @Override public void mouseMoved(double rx, double ry) { super.mouseMoved(rx / k, ry / k); }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientEvents.MENU.matches(key, scan)) { minecraft.setScreen(new MenuScreen()); return true; }
        if (ClientEvents.MAP.matches(key, scan)) { minecraft.setScreen(new CityMapScreen()); return true; }
        return super.keyPressed(key, scan, mods);
    }

    /** The shop or the house changed while open: rebuild the buttons. */
    int lastState;

    @Override
    public void tick() {
        int h = NetClient.roomState.hashCode() * 31 + NetClient.i(me(), "level", 0) * 7 + (owned() ? 3 : 0) + 1;
        if (lastState != 0 && h != lastState) rebuildWidgets();
        lastState = h;
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
    @Override public boolean isPauseScreen() { return false; }
}
