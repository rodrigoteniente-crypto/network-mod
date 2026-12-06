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

    static int tab;
    static final String[] TABS = {"INICIO", "TIENDA", "MAPAS", "INVENTARIO"};

    @Override
    protected void init() {
        anim.clear(); animAt.clear();
        int realW = minecraft.getWindow().getGuiScaledWidth(), realH = minecraft.getWindow().getGuiScaledHeight();
        k = Math.min(3f, Math.min(realW / (float) W, realH / (float) H));
        width = Math.round(realW / k); height = Math.round(realH / k);
        int ox = (width - W) / 2;
        for (int i = 0; i < TABS.length; i++) {
            int idx = i;
            add(new NButton(ox + 168 + i * 86, 14, 82, 18, ClientEvents.vt(TABS[i]), b -> { tab = idx; rebuildWidgets(); }, i == tab).accent(RED), 0);
        }
        int next = NetClient.i(me(), "next", 0);
        boolean inRoom = NetClient.b(NetClient.roomPc, "inRoom");
        switch (tab) {
            case 0 -> {
                NButton go = add(new NButton(ox + 196, 60, 200, 34, ClientEvents.vt(inRoom ? "ENTRAR A LA CIUDAD" : "SOLO DESDE TU HABITACIÓN"), b -> { NetClient.send("roomGo", null); onClose(); }, false).primary(RED), 0);
                go.active = inRoom;   // the notebook is not a way out: you leave from your room
                if (owned() && next > 0) add(new NButton(ox + 196, 224, 200, 18, ClientEvents.vt("MEJORAR · " + next), b -> NetClient.send("houseUp", null), false).primary(RED).icon(Items.DIAMOND), 180);
                else if (!owned() && paid()) add(new NButton(ox + 196, 224, 200, 18, ClientEvents.vt("ELEGIR EL LUGAR DE TU CASA"), b -> minecraft.setScreen(new CityMapScreen()), false).primary(RED), 180);
                else if (!owned()) add(new NButton(ox + 196, 224, 200, 18, ClientEvents.vt("COMPRARLA EN LA TIENDA"), b -> { tab = 1; rebuildWidgets(); }, false).accent(RED), 180);
            }
            case 1 -> {
                String[] ids = {"notebook", "parcela", "foto"};
                int[] prices = {Rooms.NOTEBOOK_PRICE, Plots.HOME_PRICE, NetClient.i(NetClient.roomState, "price", Rooms.FRAME_PRICE)};
                boolean[] got = {hasNotebook(), owned() || paid(), false};
                for (int i = 0; i < 3; i++) {
                    String id = ids[i];
                    NButton b = add(new NButton(ox + 440, 88 + i * 62, 90, 22, ClientEvents.vt(got[i] ? "YA LO TENÉS" : String.valueOf(prices[i])), x -> NetClient.send("shopBuy", Map.of("item", id)), false).primary(RED), 200 + i * 80);
                    if (!got[i]) b.icon(Items.DIAMOND);
                    b.active = !got[i];
                }
                for (int i = 0; i < frames().size() && i < 6; i++) {   // the pictures bought for the room before: their image can still change
                    int idx = i;
                    add(new NButton(ox + 60 + i * 80, 272, 76, 16, ClientEvents.vt("CUADRO " + (i + 1)), b -> pick(idx), false).accent(BONE), 340 + i * 40);
                }
            }
            case 2 -> {
                for (int i = 0; i < Math.min(8, NetClient.pcs.size()); i++) {
                    var pc = NetClient.pcs.get(i).getAsJsonObject();
                    long key = pc.get("key").getAsLong();
                    add(new NButton(ox + 150, 74 + i * 20, 46, 16, ClientEvents.vt(NetClient.b(pc, "fav") ? "FAVORITA" : "ELEGIR"), b -> NetClient.send("pcFav", Map.of("key", key)), NetClient.b(pc, "fav")).accent(RED), 160 + i * 40);
                }
                add(new NButton(ox + 20, 276, 176, 18, ClientEvents.vt("MAPA DE LA CIUDAD"), b -> minecraft.setScreen(new CityMapScreen()), false).accent(RED), 300);
            }
            default -> { }
        }
        add(new NButton(ox + 406, 306, 84, 18, ClientEvents.vt("TUTORIAL"), b -> minecraft.setScreen(new TutorialScreen()), false).accent(BONE), 420);
        add(new NButton(ox + 494, 306, 88, 18, ClientEvents.vt("AMIGOS Y CLAN"), b -> minecraft.setScreen(MenuScreen.open(MenuScreen.AMIGOS)), false).accent(BONE), 440);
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
        // header: the name, the tabs (buttons), the clock
        label(g, notebook ? "NOTEBOOK" : "TU PC", ox + 18, 13, 2.2f, alpha(TEXT, a));
        String clock = String.format("%02d:%02d", LocalTime.now().getHour(), LocalTime.now().getMinute());
        label(g, clock, ox + W - 18 - width(clock, 1.4f), 16, 1.4f, alpha(SOFT, a));
        g.fill(ox + 18, 42, ox + W - 18, 43, alpha(LINE, a));
        // the house's mark, bottom left
        label(g, "RODSQUARE", ox + 18, 310, 1f, alpha(TEXT, a));
        int lw0 = width("RODSQUARE", 1f), lw1 = width(".ONLINE", 1f);
        g.fill(ox + 18 + lw0 + 3, 308, ox + 18 + lw0 + 3 + lw1 + 6, 320, alpha(TEXT, a));
        label(g, ".ONLINE", ox + 18 + lw0 + 6, 310, 1f, alpha(0xFF070707, a));
        int inCity = NetClient.i(NetClient.roomPc, "city", 0);
        body(g, inCity + (inCity == 1 ? " persona en la ciudad" : " personas en la ciudad"), ox + 150, 311, alpha(inCity > 0 ? GREEN : MUTED, a));
        switch (tab) {
            case 0 -> home(g, ox, now);
            case 1 -> shop(g, ox, now);
            case 2 -> maps(g, ox, now);
            default -> inventory(g, ox, now);
        }
    }

    /** INICIO: you, big and turning; the way into the city; your house; your numbers. */
    void home(GuiGraphics g, int ox, long now) {
        float a = t(now, 60, 300);
        if (minecraft.player != null && a > 0.5f) {
            float ang = (now % 7000) / 7000f * 6.2832f;
            net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g, ox + 100, 246, 76, new org.joml.Vector3f(), new org.joml.Quaternionf().rotateZ(3.14159f).rotateY(ang), null, minecraft.player);
        }
        String name = minecraft.player == null ? "" : minecraft.player.getGameProfile().getName().toUpperCase();
        label(g, name, ox + 100 - width(name, 1.6f) / 2, 256, 1.6f, alpha(TEXT, a));
        String sub = "casa nivel " + NetClient.i(me(), "level", 0) + " · " + NetClient.i(me(), "exp", 0) + " viajes";
        body(g, sub, ox + 100 - minecraft.font.width(ClientEvents.mono(sub)) / 2, 274, alpha(SOFT, a));
        house(g, ox + 196, 104, now);
        numbers(g, ox + 420, 54, now);
    }

    /** MAPAS: the terminals you found (pick your favourite: it comes first in the lift), the network under the world, and your house turning. */
    void maps(GuiGraphics g, int ox, long now) {
        float a = t(now, 60, 300);
        label(g, "TUS PUNTOS", ox + 20, 54, 1.2f, alpha(TEXT, a));
        JsonArray pcs = NetClient.pcs;
        if (pcs.isEmpty()) { body(g, "Todavía no descubriste terminales.", ox + 20, 78, alpha(MUTED, a)); body(g, "Bajá a EL POZO y encontrá una.", ox + 20, 90, alpha(MUTED, a)); }
        for (int i = 0; i < Math.min(8, pcs.size()); i++) {
            JsonObject pc = pcs.get(i).getAsJsonObject();
            int ry = 74 + i * 20;
            g.fill(ox + 20, ry, ox + 146, ry + 16, alpha(PANEL, a));
            g.fill(ox + 20, ry, ox + 22, ry + 16, alpha(NetClient.b(pc, "fav") ? RED : LINE, a));
            label(g, "#" + NetClient.i(pc, "num", 0), ox + 28, ry + 4, 1f, alpha(TEXT, a));
            body(g, NetClient.i(pc, "x", 0) + ", " + NetClient.i(pc, "z", 0), ox + 72, ry + 4, alpha(MUTED, a));
        }
        // the network under the world: every point joined to the start
        int rx = ox + 212, ry = 60, rs = 176, cx = rx + rs / 2, cy = ry + rs / 2;
        label(g, "LA RED BAJO EL MUNDO", rx, 48, 1f, alpha(SOFT, a));
        g.fill(rx, ry, rx + rs, ry + rs, alpha(0xFF0B0B0B, a));
        GenericMap.tint = new float[]{1f, 0.16f, 0.2f};
        GenericMap.draw(g, rx, ry, rs, rs, 30, 40, 180f / rs, 0.85f * a);
        GenericMap.tint = new float[]{1, 1, 1};
        g.fill(rx, ry, rx + rs, ry + rs, alpha(0x88070707, a));
        g.renderOutline(rx, ry, rs, rs, alpha(LINE, a));
        double far = 64;
        for (int i = 0; i < pcs.size(); i++) { JsonObject pc = pcs.get(i).getAsJsonObject(); far = Math.max(far, Math.max(Math.abs(NetClient.i(pc, "x", 0)), Math.abs(NetClient.i(pc, "z", 0))) * 1.15); }
        for (int i = 0; i < pcs.size(); i++) {
            JsonObject pc = pcs.get(i).getAsJsonObject();
            int px = cx + (int) Math.round(NetClient.i(pc, "x", 0) / far * (rs / 2 - 8)), py = cy + (int) Math.round(NetClient.i(pc, "z", 0) / far * (rs / 2 - 8));
            float grow = easeOut((now - openedAt - BOOT - 300 - i * 150) / 700f), run = ((now + i * 400) % 1600) / 1600f;
            int n = Math.max(2, Math.abs(px - cx) + Math.abs(py - cy));
            for (int q = 0; q < n * grow; q++) {
                float f = q / (float) n, turn = Math.abs(px - cx) / (float) n;
                int lx = f < turn ? cx + Math.round((px - cx) * f / Math.max(0.001f, turn)) : px, ly = f < turn ? cy : cy + Math.round((py - cy) * (f - turn) / Math.max(0.001f, 1 - turn));
                float glow = Math.max(0, 1 - Math.abs(f - run) * 8);
                g.fill(lx, ly, lx + 1, ly + 1, alpha(glow > 0 ? TEXT : RED, a * (0.55f + 0.45f * glow)));
            }
            boolean fav = NetClient.b(pc, "fav");
            g.fill(px - 3, py - 3, px + 4, py + 4, alpha(0xFF000000, a));
            g.fill(px - 2, py - 2, px + 3, py + 3, alpha(fav ? RED : BONE, a));
            label(g, "#" + NetClient.i(pc, "num", 0), px + 6, py - 4, 0.75f, alpha(fav ? RED : BONE, a));
        }
        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, alpha(TEXT, a));
        label(g, "INICIO", cx + 6, cy - 4, 0.75f, alpha(TEXT, a));
        // your house, turning
        int hx = ox + 404, hy = 60;
        label(g, "TU CASA", hx, 48, 1f, alpha(SOFT, a));
        g.fill(hx, hy, hx + 176, hy + 150, alpha(0xFF0B0B0B, a));
        g.renderOutline(hx, hy, 176, 150, alpha(LINE, a));
        if (owned()) {
            if (a > 0.6f) iso(g, hx + 88, hy + 96, 150, now);
            int lvl = NetClient.i(me(), "level", 0), area = NetClient.i(me(), "area", 8), lots = NetClient.i(me(), "lots", 1);
            label(g, "NIVEL " + lvl + "  ·  " + area + "×" + area, hx, hy + 158, 1.2f, alpha(TEXT, a));
            body(g, lots + (lots == 1 ? " lote" : " lotes") + " · " + NetClient.i(NetClient.roomPc, "stored", 0) + " objetos en tus cofres", hx, hy + 176, alpha(SOFT, a));
        } else {
            label(g, "BLOQUEADO", hx + 88 - width("BLOQUEADO", 1.6f) / 2, hy + 60, 1.6f, alpha(RED, a));
            body(g, "Comprá PARCELA en la tienda.", hx + 14, hy + 84, alpha(MUTED, a));
        }
    }

    static String modelOf = "";
    static int[] model = new int[0];
    static net.minecraft.world.level.block.state.BlockState[] palette = new net.minecraft.world.level.block.state.BlockState[0];
    static int modelTop;

    /** Your home lot, block by block, as the server sent it. */
    static void model() {
        JsonObject h = NetClient.roomPc != null && NetClient.roomPc.has("house") && NetClient.roomPc.get("house").isJsonObject() ? NetClient.roomPc.getAsJsonObject("house") : new JsonObject();
        String blocks = NetClient.s(h, "blocks", "");
        if (blocks.equals(modelOf)) return;
        modelOf = blocks;
        JsonArray pa = NetClient.arr(h, "palette");
        palette = new net.minecraft.world.level.block.state.BlockState[pa.size()];
        for (int i = 0; i < pa.size(); i++) palette[i] = net.minecraft.world.level.block.Block.stateById(pa.get(i).getAsInt());
        model = new int[blocks.length() / 5 * 2];
        for (int i = 0; i + 5 <= blocks.length(); i += 5) { model[i / 5 * 2] = Integer.parseInt(blocks.substring(i, i + 3), 36); model[i / 5 * 2 + 1] = Math.min(Math.max(0, palette.length - 1), Integer.parseInt(blocks.substring(i + 3, i + 5), 36)); }
        modelTop = NetClient.i(h, "top", 0);
    }

    /** The house as a little model seen from above at an angle, turning slowly. */
    void iso(GuiGraphics g, int cx, int cy, float size, long now) {
        model();
        if (model.length == 0 || palette.length == 0) return;
        float s = size / (24f + modelTop * 0.5f);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 250);
        pose.scale(s, -s, s);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(28));
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees((now % 18000) / 18000f * 360));
        pose.translate(-8, -modelTop / 2f, -8);
        var blocks = minecraft.getBlockRenderer();
        for (int i = 0; i < model.length; i += 2) {
            int pos = model[i];
            pose.pushPose();
            pose.translate(pos & 15, pos >> 8, pos >> 4 & 15);
            blocks.renderSingleBlock(palette[model[i + 1]], pose, g.bufferSource(), 0xF000F0, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        g.flush();
        pose.popPose();
    }

    /** INVENTARIO: what you carry and what is in your chests at home. To look at, not to use. */
    void inventory(GuiGraphics g, int ox, long now) {
        float a = t(now, 60, 300);
        label(g, "LO QUE LLEVÁS", ox + 20, 54, 1.2f, alpha(TEXT, a));
        if (minecraft.player != null) {
            var inv = minecraft.player.getInventory();
            for (int i = 0; i < 36; i++) slot(g, inv.getItem(i < 27 ? i + 9 : i - 27), null, ox + 20 + (i % 9) * 22, 74 + (i / 9) * 22 + (i >= 27 ? 6 : 0), a);
            for (int i = 0; i < 4; i++) slot(g, inv.getArmor(3 - i), null, ox + 20 + 9 * 22 + 10, 74 + i * 22, a);
            slot(g, inv.offhand.get(0), null, ox + 20 + 9 * 22 + 10, 74 + 4 * 22 + 6, a);
        }
        body(g, "abajo, lo que tenés a mano", ox + 20, 176, alpha(MUTED, a));
        JsonArray ch = NetClient.arr(NetClient.roomPc, "chest");
        label(g, "EN TUS COFRES  ·  " + NetClient.i(NetClient.roomPc, "stored", 0), ox + 280, 54, 1.2f, alpha(TEXT, a));
        if (!owned()) body(g, "Todavía no tenés casa.", ox + 280, 78, alpha(MUTED, a));
        else if (ch.isEmpty()) body(g, "Tus cofres están vacíos.", ox + 280, 78, alpha(MUTED, a));
        for (int i = 0; i < Math.min(52, ch.size()); i++) {
            JsonArray e = ch.get(i).getAsJsonArray();
            net.minecraft.world.item.Item it = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(e.get(0).getAsString()));
            int n = e.get(1).getAsInt();
            slot(g, new net.minecraft.world.item.ItemStack(it), n >= 1000 ? n / 1000 + "k" : String.valueOf(n), ox + 280 + (i % 13) * 23, 74 + (i / 13) * 23, a);
        }
        body(g, "Solo para mirar: las cosas se usan en tu casa.", ox + 280, 176, alpha(MUTED, a));
    }

    void slot(GuiGraphics g, net.minecraft.world.item.ItemStack st, String count, int x, int y, float a) {
        g.fill(x, y, x + 20, y + 20, alpha(PANEL, a));
        g.renderOutline(x, y, 20, 20, alpha(LINE, a));
        if (st.isEmpty() || a < 0.5f) return;
        g.renderItem(st, x + 2, y + 2);
        if (count == null) g.renderItemDecorations(minecraft.font, st, x + 2, y + 2); else g.renderItemDecorations(minecraft.font, st, x + 2, y + 2, count);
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

    /** TIENDA: the notebook, the parcel and the picture, one row each, all in the same colour; the price is a number and a diamond. */
    void shop(GuiGraphics g, int ox, long now) {
        float a = t(now, 60, 300);
        label(g, "TIENDA", ox + 60, 54, 1.4f, alpha(TEXT, a));
        String have = String.valueOf(NetClient.i(NetClient.roomPc, "have", 0));
        label(g, "TENÉS " + have, ox + 520 - width("TENÉS " + have, 1.2f), 56, 1.2f, alpha(SOFT, a));
        ClientEvents.icon(g, Items.DIAMOND, ox + 524, 52, 1f);
        String[][] rows = {{"NOTEBOOK", "Mejora permanente: tu PC en todos lados con [N]."}, {"PARCELA", "Desbloquea TU CASA: tu lugar para construir."}, {"CUADRO", "Para colgar en tu casa, con la imagen que quieras."}};
        Item[] icons = {Items.WRITABLE_BOOK, Items.GRASS_BLOCK, Items.PAINTING};
        boolean[] got = {hasNotebook(), owned() || paid(), false};
        for (int i = 0; i < 3; i++) {
            float ra = t(now, 120 + i * 90, 280);
            int ry = 76 + i * 62;
            g.fill(ox + 60, ry, ox + 540, ry + 54, alpha(PANEL, ra));
            g.fill(ox + 60, ry, ox + 62, ry + 54, alpha(RED, ra));
            if (ra > 0.5f) ClientEvents.icon(g, icons[i], ox + 74, ry + 13, 1.75f);
            label(g, rows[i][0], ox + 116, ry + 10, 1.6f, alpha(got[i] ? MUTED : TEXT, ra));
            body(g, rows[i][1], ox + 116, ry + 33, alpha(SOFT, ra));
        }
        if (!frames().isEmpty()) body(g, "Los cuadros de tu habitación: tocá uno para cambiarle la imagen.", ox + 60, 260, alpha(MUTED, a));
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
        if (ClientEvents.MENU.matches(key, scan)) { onClose(); return true; }   // N opens and closes the PC; the menu is on ESC
        if (ClientEvents.MAP.matches(key, scan)) { minecraft.setScreen(new CityMapScreen()); return true; }
        return super.keyPressed(key, scan, mods);
    }

    /** The shop or the house changed while open: rebuild the buttons. */
    int lastState;

    @Override
    public void tick() {
        if (hum++ % 70 == 0) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.BEACON_AMBIENT, 0.55f, 0.22f));   // the machine is on
        int h = NetClient.roomState.hashCode() * 31 + NetClient.i(me(), "level", 0) * 7 + (owned() ? 3 : 0) + 1 + NetClient.pcs.hashCode();
        if (lastState != 0 && h != lastState) rebuildWidgets();
        lastState = h;
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
    @Override public boolean isPauseScreen() { return false; }
}
