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

    RoomScreen() { super(Component.literal("TU PC")); notebook = viaNotebook; viaNotebook = false; }
    /** Opened with N away from the room: the notebook's lid opens first. */
    static boolean viaNotebook;
    final boolean notebook;
    int hum;
    boolean paid() { return NetClient.b(NetClient.roomPc, "parcel"); }
    boolean hasNotebook() { return NetClient.b(NetClient.roomPc, "notebook"); }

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
        NButton go = add(new NButton(ox + 18, 58, 200, 34, ClientEvents.vt("ENTRAR A LA CIUDAD"), b -> { NetClient.send("roomGo", null); onClose(); }, false).primary(RED), 0);
        go.active = NetClient.b(NetClient.roomPc, "inRoom");
        int lvl = NetClient.i(me(), "level", 0), next = NetClient.i(me(), "next", 0);
        if (owned() && next > 0)
            add(new NButton(ox + 30, 202, 176, 18, ClientEvents.vt("MEJORAR · " + next + " DIAMANTES"), b -> NetClient.send("houseUp", null), false).primary(YELLOW), 180);
        else if (!owned() && paid())
            add(new NButton(ox + 30, 202, 176, 18, ClientEvents.vt("ELEGIR EL LUGAR DE TU CASA"), b -> minecraft.setScreen(new CityMapScreen()), false).primary(YELLOW), 180);
        add(new NButton(ox + 18, 232, 200, 18, ClientEvents.vt("VER EL MAPA DE LA CIUDAD  [M]"), b -> minecraft.setScreen(new CityMapScreen()), false).accent(YELLOW), 220);
        // the shop: three rows, each with its button
        String[] ids = {"notebook", "parcela", "foto"};
        int[] prices = {Rooms.NOTEBOOK_PRICE, Plots.HOME_PRICE, NetClient.i(NetClient.roomState, "price", Rooms.FRAME_PRICE)};
        boolean[] got = {hasNotebook(), owned() || paid(), false};
        for (int i = 0; i < 3; i++) {
            String id = ids[i];
            NButton b = add(new NButton(ox + 406 + 96, 58 + 16 + i * 46 + 22, 76, 16, ClientEvents.vt(got[i] ? "YA LO TENÉS" : prices[i] + " DIAMANTES"), x -> NetClient.send("shopBuy", Map.of("item", id)), false).primary(i == 0 ? RED : i == 1 ? YELLOW : CYAN), 300 + i * 60);
            b.active = !got[i];
        }
        for (int i = 0; i < frames().size() && i < 4; i++) {
            int idx = i;
            add(new NButton(ox + 520, 228 + i * 17, 54, 15, ClientEvents.vt("CAMBIAR"), b -> pick(idx), false).accent(CYAN), 340 + i * 40);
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
        float lid = notebook ? easeOut((now - openedAt) / 650f) : 1;
        if (lid < 1) {   // the notebook opens: the screen swings up from its hinge at the bottom
            g.fill(0, 0, width, height, 0xFF050505);
            g.pose().translate(width * 0.5f * (1 - (0.6f + 0.4f * lid)), height * (1 - lid), 0);
            g.pose().scale(0.6f + 0.4f * lid, lid, 1);
        }
        draw(g, now);
        super.render(g, mx, my, pt);
        if (lid < 1) g.fill(0, height - 3, width, height, alpha(BONE, 0.8f));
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
        label(g, notebook ? "NOTEBOOK" : "TU PC", ox + 18, 16, 2.4f, alpha(TEXT, a));
        // you, turning, with your numbers
        if (minecraft.player != null && a > 0.6f) {
            float ang = (now % 6000) / 6000f * 6.2832f;
            net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g, ox + 250, 43, 17, new org.joml.Vector3f(), new org.joml.Quaternionf().rotateZ(3.14159f).rotateY(ang), null, minecraft.player);
        }
        label(g, minecraft.player == null ? "" : minecraft.player.getGameProfile().getName().toUpperCase(), ox + 270, 12, 1.2f, alpha(TEXT, a));
        body(g, "casa nv " + NetClient.i(me(), "level", 0) + " · " + NetClient.i(me(), "exp", 0) + " viajes · " + NetClient.i(NetClient.roomPc, "safe", 0) + " guardados", ox + 270, 28, alpha(SOFT, a));
        // the house's mark, bottom left
        label(g, "RODSQUARE", ox + 18, H - 16, 1f, alpha(TEXT, a));
        int lw0 = width("RODSQUARE", 1f), lw1 = width(".ONLINE", 1f);
        g.fill(ox + 18 + lw0 + 3, H - 18, ox + 18 + lw0 + 3 + lw1 + 6, H - 6, alpha(TEXT, a));
        label(g, ".ONLINE", ox + 18 + lw0 + 6, H - 16, 1f, alpha(0xFF070707, a));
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
            body(g, NetClient.i(NetClient.roomPc, "stored", 0) + " objetos guardados en tus cofres", x + 10, y + 96, alpha(CYAN, a));
        } else {
            Houses.draw(g, x + 10, y + 20, 44, 0, 1, a, now);
            if (paid()) {
                label(g, "LISTA", x + 64, y + 22, 1.8f, alpha(YELLOW, a));
                body(g, "Ya compraste tu parcela.", x + 64, y + 44, alpha(SOFT, a));
                body(g, "Falta elegir dónde va.", x + 64, y + 55, alpha(MUTED, a));
            } else {
                label(g, "BLOQUEADO", x + 64, y + 22, 1.8f, alpha(RED, a));
                body(g, "Comprá PARCELA en la tienda:", x + 64, y + 44, alpha(SOFT, a));
                body(g, Plots.HOME_PRICE + " diamantes.", x + 64, y + 55, alpha(MUTED, a));
                body(g, "Los diamantes salen de EL POZO.", x + 10, y + 79, alpha(MUTED, a));
            }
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

    /** The shop: the notebook, the parcel and pictures, one row each. */
    void shop(GuiGraphics g, int x, int y, long now) {
        float a = t(now, 260, 300);
        label(g, "TIENDA", x, y, 1.2f, alpha(TEXT, a));
        String[][] rows = {{"NOTEBOOK", "mejora permanente:", "tu PC con [N]"}, {"PARCELA", "desbloquea", "TU CASA"}, {"CUADRO", "para tu casa,", "con tu imagen"}};
        int[] cols = {RED, YELLOW, CYAN};
        boolean[] got = {hasNotebook(), owned() || paid(), false};
        for (int i = 0; i < 3; i++) {
            int ry = y + 16 + i * 46;
            g.fill(x, ry, x + 176, ry + 42, alpha(PANEL, a));
            g.fill(x, ry, x + 2, ry + 42, alpha(cols[i], a));
            label(g, rows[i][0], x + 8, ry + 5, 1.3f, alpha(got[i] ? MUTED : cols[i], a));
            body(g, rows[i][1], x + 8, ry + 20, alpha(SOFT, a));
            body(g, rows[i][2], x + 8, ry + 30, alpha(MUTED, a));
        }
        JsonArray f = frames();
        if (f.isEmpty()) return;
        label(g, "CUADROS DE TU HABITACIÓN", x, y + 158, 1f, alpha(SOFT, a));
        for (int i = 0; i < f.size() && i < 4; i++) {
            int ry = y + 170 + i * 17;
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
        if (hum++ % 70 == 0) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.BEACON_AMBIENT, 0.55f, 0.22f));   // the machine is on
        int h = NetClient.roomState.hashCode() * 31 + NetClient.i(me(), "level", 0) * 7 + (owned() ? 3 : 0) + 1;
        if (lastState != 0 && h != lastState) rebuildWidgets();
        lastState = h;
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
    @Override public boolean isPauseScreen() { return false; }
}
