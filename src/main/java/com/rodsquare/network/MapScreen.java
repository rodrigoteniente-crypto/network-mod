package com.rodsquare.network;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import static com.rodsquare.network.Ui.*;

/**
 * The map editor. MANO: pan, mark, select images (drag to move, corners to stretch, top knob to rotate, hold the
 * click and use the wheel to resize). LÁPIZ / GOMA: round pixel brush with size and pixel grain finer than the map.
 * IMAGEN: import PNG/JPG/WEBP/GIF from the PC (dialog, drag-and-drop or the images folder). Layers YO / CLAN.
 * A location sent by a friend opens it with the friend's marker popping in.
 */
public class MapScreen extends DeckScreen {
    /** The admin's view (OP · TERMINALES): every terminal found by anyone, with who. */
    static boolean opAll;
    static final int HAND = 0, PENCIL = 1, ERASER = 2;
    static int tool = HAND, cell = 2;
    static float brush = 2, hue = 350, sat = 0.88f, val = 1;
    static boolean clanLayer;
    static double camX = Double.NaN, camZ, camXT, camZT, velX, velZ;
    static String camDim = "";
    static float zoom = 1.5f, zoomT = 1.5f;
    static final int[] SWATCHES = {0xFFD8C8A8, 0xFFFF1F3D, 0xFFFFD23F, 0xFF00E5FF, 0xFF53FC18, 0xFFF4F4F2, 0xFF070707, 0xFF8A5A2B};

    // ping: a friend's location, animated
    static JsonObject ping;
    static long pingAt;

    enum Drag { NONE, PAN, MOVE, CORNER, ROTATE, PAINT, WHEEL }
    Drag drag = Drag.NONE;
    int corner;
    double lastWX, lastWZ, downX, downY;
    boolean moved, importPanel;
    Set<Long> touched = new HashSet<>();
    double mouseX, mouseY;
    String status = "";
    long statusAt;
    final long openedAt = Util.getMillis();

    /** At the side you only look at it (and keep walking); EDITAR brings it in front of you with all its tools. */
    static boolean editing;
    boolean follow = true, placed;

    MapScreen() { super(Component.literal("MAPA")); editing = false; NetClient.send("pcPeek", null); }

    @Override int mode() { return NetClient.entryOn ? FLAT : editing ? FRONT : SIDE; }

    /** A friend sent where they are: open the map on them (or tell, if a screen is open). */
    static void ping(JsonObject o) {
        ping = o; pingAt = Util.getMillis();
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null || mc.screen instanceof MapScreen) mc.setScreen(new MapScreen());
        else NetworkMod.toasts.add(new NetworkMod.Toast(0x00E5FF, "UBICACIÓN", NetClient.s(o, "name", "?").toUpperCase() + "|Te mandó dónde está. Apretá [M] para verlo."));
        mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.AMETHYST_CLUSTER_BREAK, 1.6f, 0.8f));
    }

    // ------------------------------------------------------------------ layout

    int bx() { return editing ? 128 : 0; }
    int by() { return 40; }   // (under the notebook's header and tabs, which stay)
    int bw() { return width - bx() - (editing ? 8 : 0); }
    int bh() { return height - by() - (editing ? 8 : 0); }

    boolean inMap(double mx, double my) { return mx >= bx() && my >= by() && mx < bx() + bw() && my < by() + bh(); }
    double wx(double mx) { return camX + (mx - bx() - bw() / 2.0) / zoom; }
    double wz(double my) { return camZ + (my - by() - bh() / 2.0) / zoom; }
    float sx(double wx) { return (float) (bx() + bw() / 2.0 + (wx - camX) * zoom); }
    float sy(double wz) { return (float) (by() + bh() / 2.0 + (wz - camZ) * zoom); }
    String dim() { return WorldMap.dim; }
    boolean hasClan() { return NetClient.obj(NetClient.social, "clan") != null; }

    @Override
    void build() {
        MapData.load();
        NHud.menuOpened(MenuScreen.MAPA);
        if (MapData.selected != null && !MapData.selected.dim.equals(dim())) MapData.selected = null;
        if (!placed || !dim().equals(camDim)) {   // every time it opens, the map is on you
            placed = true; camDim = dim();
            camX = camXT = minecraft.player.getX(); camZ = camZT = minecraft.player.getZ();
            if (minecraft.level.dimension() == Plots.WORLD && CityMapScreen.shared()) { camX = camXT = CityMapScreen.shX; camZ = camZT = CityMapScreen.shZ; follow = CityMapScreen.shFollow; }   // (0.73) from CIUDAD: the same place, centred or not as it was there
            if (ping != null && Util.getMillis() - pingAt < 60000 && NetClient.s(ping, "dim", "").equals(dim())) {   // ...unless a friend has just sent where they are
                camXT = NetClient.d(ping, "x", camX); camZT = NetClient.d(ping, "z", camZ); zoomT = Math.max(zoomT, 2.5f); follow = false;
            }
        }
        if (!hasClan()) clanLayer = false;
        if (!editing) {   // at the side: the map alone and two big words
            tabs(tabIndex());   // the notebook's tabs stay up: from the map straight to any of them
            addRenderableWidget(new Tab(8, VH - 32, "CENTRAR", 2f, false, b -> { follow = true; camXT = minecraft.player.getX(); camZT = minecraft.player.getZ(); }).hover().color(TEXT));
            addRenderableWidget(new Tab(VW - 8 - (width("EDITAR", 2f) + 10), VH - 32, "EDITAR", 2f, false, b -> { editing = true; follow = false; rebuildWidgets(); }).hover().color(TEXT));
            if (minecraft.player != null && minecraft.player.hasPermissions(2) && !NetClient.asUser)   // the admin only: every terminal anyone found
                addRenderableWidget(new Tab(VW - 8 - (width("OP · TERMINALES", 1.5f) + 10), 44, "OP · TERMINALES", 1.5f, opAll, b -> { opAll = !opAll; if (opAll) NetClient.send("pcsAll", null); rebuildWidgets(); }).hover().color(RED));
            return;
        }
        tabs(RoomScreen.MAPA);
        int x = 8, w = 112;
        String[] tools = {"MANO", "LÁPIZ", "GOMA", "IMAGEN"};
        net.minecraft.world.item.Item[] icons = {net.minecraft.world.item.Items.LEAD, net.minecraft.world.item.Items.FEATHER, net.minecraft.world.item.Items.SPONGE, net.minecraft.world.item.Items.PAINTING};
        for (int i = 0; i < 4; i++) {
            int idx = i;
            addRenderableWidget(new NButton(x + (i % 2) * 57, 50 + (i / 2) * 20, 55, 18, ClientEvents.vt(tools[i]), b -> {
                click();
                if (idx == 3) { importImage(); return; }
                tool = idx; importPanel = false; if (tool != HAND) MapData.selected = null; rebuildWidgets();
            }, idx == 3 ? importPanel : i == tool && !importPanel).icon(icons[i]).accent(i == 3 ? CYAN : i == 2 ? RED : BONE));
        }
        addRenderableWidget(new NButton(x, 104, 55, 16, ClientEvents.vt("SOLO YO"), b -> { clanLayer = false; rebuildWidgets(); }, !clanLayer));
        NButton cb = new NButton(x + 57, 104, 55, 16, ClientEvents.vt("CLAN"), b -> { clanLayer = true; rebuildWidgets(); }, clanLayer).accent(YELLOW);
        cb.active = hasClan();
        addRenderableWidget(cb);
        int y = 136;
        MapData.El sel = MapData.selected;
        if (importPanel) {
            y = importList(x, y, w);
        } else if (tool == PENCIL || tool == ERASER) {
            addRenderableWidget(new Slider(x, y, w, "PINCEL", 0.5, 12, brush, v -> String.valueOf(Math.round(v * 2) / 2f), v -> brush = (float) v));
            y += 26;
            String[] grain = {"1 BLOQUE", "½", "¼"};
            int[] cells = {4, 2, 1};
            for (int i = 0; i < 3; i++) {
                int c = cells[i];
                addRenderableWidget(new NButton(x + i * 38, y, 36, 15, ClientEvents.vt(grain[i]), b -> { cell = c; rebuildWidgets(); }, cell == c));
            }
            y += 20;
            if (tool == PENCIL) addRenderableWidget(new Slider(x, y + 72, w, "BRILLO", 0, 1, val, v -> Math.round(v * 100) + "%", v -> val = (float) v));
        } else if (tool == HAND && sel != null) {
            addRenderableWidget(new Slider(x, y, w, "TONO", -180, 180, sel.hue, v -> Math.round(v) + "°", v -> { sel.hue = (float) v; MapData.changed(sel); }));
            addRenderableWidget(new Slider(x, y + 21, w, "SATURACIÓN", 0, 2, sel.sat, v -> Math.round(v * 100) + "%", v -> { sel.sat = (float) v; MapData.changed(sel); }));
            addRenderableWidget(new Slider(x, y + 42, w, "CONTRASTE", 0, 2, sel.con, v -> Math.round(v * 100) + "%", v -> { sel.con = (float) v; MapData.changed(sel); }));
            y += 64;
            addRenderableWidget(new NButton(x, y, 55, 16, ClientEvents.vt("GIRAR 90°"), b -> { sel.rot = (sel.rot + 90) % 360; MapData.changed(sel); }, false));
            addRenderableWidget(new NButton(x + 57, y, 55, 16, ClientEvents.vt("ORIGINAL"), b -> { sel.hue = 0; sel.sat = 1; sel.con = 1; sel.rot = 0; sel.h = sel.w / Images.aspect(sel.media); MapData.changed(sel); rebuildWidgets(); }, false));
            addRenderableWidget(new NButton(x, y + 17, 55, 16, ClientEvents.vt("AL FRENTE"), b -> { var l = MapData.layer(sel.layer.equals("clan")); l.remove(sel); l.add(sel); MapData.changed(sel); }, false));
            addRenderableWidget(new NButton(x + 57, y + 17, 55, 16, ClientEvents.vt("BORRAR"), b -> { MapData.remove(sel); MapData.selected = null; rebuildWidgets(); }, false).accent(RED));
        }
        int fy = height - 26;
        addRenderableWidget(new NButton(x, fy - 36, w, 16, ClientEvents.vt("CENTRAR EN MÍ"), b -> { camXT = minecraft.player.getX(); camZT = minecraft.player.getZ(); }, false));
        addRenderableWidget(new NButton(x, fy - 18, 55, 16, ClientEvents.vt("SIN MARCAS"), b -> WorldMap.clearMarks(), false));
        addRenderableWidget(new NButton(x + 57, fy - 18, 55, 16, ClientEvents.vt("SIN TINTA"), b -> MapData.clearInk(clanLayer, dim()), false));
        addRenderableWidget(new NButton(x, fy, w, 18, ClientEvents.vt("LISTO: AL COSTADO"), b -> side(), false).primary(RED));
    }

    /** Back to the small map at the side, following you. */
    void side() { editing = false; importPanel = false; MapData.selected = null; follow = true; rebuildWidgets(); }

    // ------------------------------------------------------------------ import

    static Path folder() { return Minecraft.getInstance().gameDirectory.toPath().resolve("network-imagenes"); }

    static List<Path> folderFiles() {
        List<Path> out = new ArrayList<>();
        try {
            Files.createDirectories(folder());
            try (var s = Files.list(folder())) {
                s.filter(p -> p.getFileName().toString().toLowerCase().matches(".*\\.(png|jpe?g|gif|webp|bmp)")).sorted().limit(40).forEach(out::add);
            }
        } catch (Exception ignored) { }
        return out;
    }

    int importList(int x, int y, int w) {
        addRenderableWidget(new NButton(x, y, w, 16, ClientEvents.vt("ABRIR CARPETA"), b -> Util.getPlatform().openFile(folder().toFile()), false));
        y += 20;
        int i = 0;
        for (Path p : folderFiles()) {
            if (y + i * 17 > height - 70) break;
            String n = p.getFileName().toString();
            addRenderableWidget(new NButton(x, y + i * 17, w, 15, ClientEvents.mono(n.length() > 20 ? n.substring(0, 19) + "…" : n), b -> place(p, Double.NaN, Double.NaN), false));
            i++;
        }
        return y + i * 17;
    }

    /** The system file dialog when this PC has one; otherwise the images folder list. */
    void importImage() {
        Path picked = Pick.file();
        if (picked != null) place(picked, Double.NaN, Double.NaN);
        else { importPanel = true; tool = HAND; rebuildWidgets(); }
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        double wx = inMap(mouseX, mouseY) ? wx(mouseX) : Double.NaN, wz = inMap(mouseX, mouseY) ? wz(mouseY) : Double.NaN;
        int n = 0;
        for (Path p : files) { place(p, Double.isNaN(wx) ? Double.NaN : wx + n * 8, wz); n++; }
    }

    void place(Path p, double wx, double wz) {
        try {
            String key = Images.importFile(p);
            MapData.El e = new MapData.El();
            e.id = Long.toHexString(Util.getNanos()) + Integer.toHexString(p.hashCode());
            e.media = key; e.dim = dim(); e.layer = clanLayer && hasClan() ? "clan" : "me";
            e.author = minecraft.player.getGameProfile().getName();
            double size = Math.max(8, bw() / zoom / 4);
            float asp = Images.aspect(key);
            e.w = asp >= 1 ? size : size * asp; e.h = asp >= 1 ? size / asp : size;
            e.x = Double.isNaN(wx) ? camX : wx; e.z = Double.isNaN(wz) ? camZ : wz;
            MapData.add(e);
            MapData.selected = e;
            tool = HAND; importPanel = false; editing = true; follow = false;   // an image has just landed: it is placed with the tools in front of you
            say(e.layer.equals("clan") ? "Imagen compartida con tu clan." : "Imagen agregada: solo la ves vos.");
            rebuildWidgets();
        } catch (Exception ex) {
            say(ex.getMessage() == null ? "No se pudo abrir la imagen." : ex.getMessage());
        }
    }

    void say(String s) { status = s; statusAt = Util.getMillis(); }

    /** Clan marks are shared: click on one to remove it, elsewhere to add one in the clan colour. */
    void clanMark(int wx, int wz) {
        for (MapData.El e : MapData.CLAN) if (e.type.equals("mark") && e.dim.equals(dim()) && Math.hypot(e.x - wx, e.z - wz) <= 6 / zoom + 1) { MapData.remove(e); return; }
        MapData.El e = new MapData.El();
        e.id = Long.toHexString(Util.getNanos());
        e.type = "mark"; e.layer = "clan"; e.dim = dim(); e.x = wx + 0.5; e.z = wz + 0.5; e.w = 1; e.h = 1;
        JsonObject c = NetClient.obj(NetClient.social, "clan");
        e.color = 0xFF000000 | NetClient.i(c, "color", 0xFFD23F);
        e.author = minecraft.player.getGameProfile().getName();
        e.name = "CLAN " + (int) (MapData.CLAN.stream().filter(x -> x.type.equals("mark")).count() + 1);
        MapData.add(e);
        say("Marca compartida con tu clan.");
    }

    // ------------------------------------------------------------------ render

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float in = easeOut((now - openedAt) / 300f);
        boolean gps = follow && !editing;
        if (gps && drag == Drag.NONE && minecraft.player != null) { camXT = minecraft.player.getX(); camZT = minecraft.player.getZ(); }   // at the side it goes with you
        if (drag != Drag.PAN && (Math.abs(velX) + Math.abs(velZ)) * zoom > 0.05) {   // let go while moving it: it keeps sliding, slower and slower
            camXT += velX; camZT += velZ; velX *= 0.9; velZ *= 0.9;
        } else if (drag != Drag.PAN) { velX = velZ = 0; }
        camX += (camXT - camX) * 0.35; camZ += (camZT - camZ) * 0.35;
        if (Math.abs(zoomT - zoom) > 0.001f) {   // zoom glides around the point under the mouse (around you while it follows you)
            double wx = wx(mx), wz = wz(my);
            zoom += (zoomT - zoom) * 0.3f;
            if (inMap(mx, my) && drag == Drag.NONE && !gps) { camX = wx - (mx - bx() - bw() / 2.0) / zoom; camZ = wz - (my - by() - bh() / 2.0) / zoom; camXT = camX; camZT = camZ; }
        }
        g.fill(0, 0, width, height, 0xFF070707);
        String place = dim().contains("overworld") ? "EL EXTERIOR" : dim().contains("ciudad") ? "LA CIUDAD" : dim().contains("nether") ? "NETHER" : dim().isEmpty() ? "—" : "OTRO";
        header(g, in);
        if (editing) {
            g.fill(0, 36, 124, height, SIDEBAR);
            g.fill(124, 36, 125, height, LINE);
            label(g, "HERRAMIENTA", 8, 40, 0.75f, MUTED);
            label(g, "QUIÉN LO VE", 8, 94, 0.75f, MUTED);
            String opts = importPanel ? "IMÁGENES DE LA CARPETA" : tool == PENCIL ? "PINCEL Y COLOR" : tool == ERASER ? "GOMA" : MapData.selected != null ? "IMAGEN ELEGIDA" : "";
            if (!opts.isEmpty()) label(g, opts, 8, 126, 0.75f, MUTED);
            if (tool == PENCIL) wheel(g, 8, 182, mx, my);
            if (importPanel) label(g, "O SOLTÁ ARCHIVOS EN EL MAPA", 8, height - 80, 0.75f, MUTED);
        }
        // the map
        int bx = bx(), by = by(), bw = bw(), bh = bh();
        boolean usable = WorldMap.usable(minecraft);
        if (!usable) {
            g.fill(bx, by, bx + bw, by + bh, 0xFF0B0B0B);
            label(g, "EL MAPA NO EXISTE EN LA AZOTEA", bx + bw / 2 - width("EL MAPA NO EXISTE EN LA AZOTEA", 1.4f) / 2, by + bh / 2 - 6, 1.4f, MUTED);
        } else {
            WorldMap.draw(g, bx, by, bw, bh, camX, camZ, zoom, true);
            scissor(g, bx, by, bx + bw, by + bh);
            float step = 16 * zoom;
            if (step >= 8) {   // a faint grid every 16 blocks
                double gx0 = Math.floor(wx(bx) / 16) * 16, gz0 = Math.floor(wz(by) / 16) * 16;
                for (double gx = gx0; sx(gx) < bx + bw; gx += 16) g.fill(Math.round(sx(gx)), by, Math.round(sx(gx)) + 1, by + bh, 0x14FFFFFF);
                for (double gz = gz0; sy(gz) < by + bh; gz += 16) g.fill(bx, Math.round(sy(gz)), bx + bw, Math.round(sy(gz)) + 1, 0x14FFFFFF);
            }
            pingFx(g, now);
            if (editing) cursor(g, mx, my);
            unscissor(g);
        }
        if (editing) {
            g.renderOutline(bx - 1, by - 1, bw + 2, bh + 2, LINE);
            if (inMap(mx, my) && usable) {
                String c = (int) Math.floor(wx(mx)) + ", " + (int) Math.floor(wz(my));
                g.drawString(font, ClientEvents.mono(c), bx + 6, by + bh - 12, TEXT, true);
            }
            if (usable) {   // one quiet line for the tool in hand instead of a manual
                String hint = MapData.selected != null ? "ARRASTRÁ: MOVER  ·  ESQUINAS: ESTIRAR  ·  CLICK + RUEDA: TAMAÑO  ·  R: GIRAR  ·  SUPR: BORRAR"
                    : tool == PENCIL ? "CLICK: PINTAR  ·  CLICK DERECHO: BORRAR  ·  RUEDA: ZOOM"
                    : tool == ERASER ? "ARRASTRÁ PARA BORRAR LA TINTA  ·  RUEDA: ZOOM"
                    : "CLICK: PONER O SACAR UNA MARCA  ·  ARRASTRÁ: MOVER EL MAPA  ·  RUEDA: ZOOM";
                g.fill(bx + 4, by + 4, bx + 10 + width(hint, 1), by + 15, 0xC0070707);
                label(g, hint, bx + 7, by + 6, 1f, MUTED);
                dropZone(g, now, bx, by, bw, bh);
            }
            String z = place + "  ·  ZOOM " + Math.round(zoom * 100) + "%";
            label(g, z, bx + bw - 6 - width(z, 1), by + bh - 12, 1f, MUTED);
        } else {
            // at the side it is read from further away: few words, twice the size
            int pw = width(place, 1.5f);
            g.fill(0, 40, pw + 20, 62, 0xE6070707);
            g.fill(0, 40, 4, 62, RED);
            label(g, place, 12, 45, 1.5f, TEXT);
            if (minecraft.player != null) {
                String c = (int) Math.floor(minecraft.player.getX()) + ", " + (int) Math.floor(minecraft.player.getZ());
                int cw = width(c, 2f);
                g.fill(VW - cw - 20, VH - 66, VW, VH - 40, 0xE6070707);
                label(g, c, VW - cw - 10, VH - 61, 2f, gps ? TEXT : MUTED);
            }
            g.fill(0, VH - 38, VW, VH, 0xD0070707);   // the two words stand on a dark strip
            g.fill(0, VH - 39, VW, VH - 38, LINE);
            float fade = 1 - Ui.smooth((now - openedAt - 9000) / 1500f);
            if (fade > 0) {
                String how = "WASD: CAMINAR · ARRASTRÁ AFUERA: MIRAR";
                label(g, how, VW / 2 - width(how, 1.5f) / 2, VH - 27, 1.5f, alpha(SOFT, fade));
            }
        }
        if (!status.isEmpty() && now - statusAt < 4000) {
            float a = now - statusAt > 3500 ? 1 - (now - statusAt - 3500) / 500f : 1;
            int sw = font.width(ClientEvents.mono(status)) + 16;
            g.fill(bx + bw / 2 - sw / 2, by + 8, bx + bw / 2 + sw / 2, by + 24, alpha(INK, 0.9f * a));
            g.fill(bx + bw / 2 - sw / 2, by + 8, bx + bw / 2 - sw / 2 + 3, by + 24, alpha(YELLOW, a));
            g.drawString(font, ClientEvents.mono(status), bx + bw / 2 - sw / 2 + 9, by + 12, alpha(TEXT, a), false);
        }
    }

    /**
     * Where images go: with the image tool a big dashed box in the middle of the map, otherwise a small one in the
     * corner. Files dragged from the PC can be dropped anywhere on the map.
     */
    void dropZone(GuiGraphics g, long now, int bx, int by, int bw, int bh) {
        boolean big = importPanel;
        String t1 = "ARRASTRÁ ACÁ TU IMAGEN", t2 = "PNG · JPG · GIF · WEBP";
        int w = big ? Math.min(bw - 40, 240) : width(t1, 1f) + 34, h = big ? 90 : 22;
        int x = big ? bx + (bw - w) / 2 : bx + bw - w - 6, y = big ? by + (bh - h) / 2 : by + bh - h - 20;
        g.fill(x, y, x + w, y + h, big ? 0xC0070707 : 0x90070707);
        int off = (int) (now / 90 % 8);
        for (int i = -off; i < w; i += 8) { int a = Math.max(0, i), b2 = Math.min(w, i + 4); if (b2 > a) { g.fill(x + a, y, x + b2, y + 1, CYAN); g.fill(x + w - b2, y + h - 1, x + w - a, y + h, CYAN); } }
        for (int i = -off; i < h; i += 8) { int a = Math.max(0, i), b2 = Math.min(h, i + 4); if (b2 > a) { g.fill(x + w - 1, y + a, x + w, y + b2, CYAN); g.fill(x, y + h - b2, x + 1, y + h - a, CYAN); } }
        if (big) {
            float bob = (float) Math.sin(now / 250.0) * 3;
            ClientEvents.icon(g, net.minecraft.world.item.Items.PAINTING, x + w / 2 - 12, Math.round(y + 12 + bob), 1.5f);
            label(g, t1, x + (w - width(t1, 1.3f)) / 2, y + 44, 1.3f, CYAN);
            label(g, t2, x + (w - width(t2, 1f)) / 2, y + 62, 1f, MUTED);
        } else {
            label(g, "+", x + 8, y + 7, 1f, CYAN);
            label(g, t1, x + 20, y + 7, 1f, SOFT);
        }
    }

    /** Brush outline under the mouse, the size it will paint. */
    void cursor(GuiGraphics g, int mx, int my) {
        if (!inMap(mx, my) || tool == HAND) return;
        float r = brush * cell / (float) MapData.RES * zoom;
        int c = tool == ERASER ? RED : 0xFF000000 | color();
        for (int i = 0; i < 32; i++) {
            double a = i / 32.0 * Math.PI * 2;
            int px = Math.round(mx + (float) Math.cos(a) * r), py = Math.round(my + (float) Math.sin(a) * r);
            g.fill(px, py, px + 1, py + 1, c);
        }
    }

    int color() { return java.awt.Color.HSBtoRGB(hue / 360f, sat, val) & 0xFFFFFF; }

    // ------------------------------------------------------------------ color wheel

    static ResourceLocation wheelTex;

    void wheel(GuiGraphics g, int x, int y, int mx, int my) {
        int d = 64;
        if (wheelTex == null) {
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, 128, 128, false);
            for (int py = 0; py < 128; py++) for (int px = 0; px < 128; px++) {
                double dx = px - 63.5, dy = py - 63.5, r = Math.hypot(dx, dy) / 63.5;
                if (r > 1) { img.setPixelRGBA(px, py, 0); continue; }
                float h = (float) ((Math.atan2(dy, dx) / (Math.PI * 2) + 1) % 1);
                int rgb = java.awt.Color.HSBtoRGB(h, (float) r, 1);
                img.setPixelRGBA(px, py, 0xFF000000 | (rgb & 0xFF) << 16 | (rgb & 0xFF00) | (rgb >> 16 & 0xFF));
            }
            wheelTex = ResourceLocation.fromNamespaceAndPath("network", "colorwheel");
            Minecraft.getInstance().getTextureManager().register(wheelTex, new DynamicTexture(img));
        }
        RenderSystem.enableBlend();
        g.blit(wheelTex, x, y, d, d, 0, 0, 128, 128, 128, 128);
        RenderSystem.disableBlend();
        // brightness: darken the whole wheel
        if (val < 1) for (int i = 0; i < d; i++) {
            int half = (int) Math.sqrt(Math.max(0, (d / 2.0) * (d / 2.0) - (i - d / 2.0 + 0.5) * (i - d / 2.0 + 0.5)));
            g.fill(x + d / 2 - half, y + i, x + d / 2 + half, y + i + 1, alpha(0xFF000000, 1 - val));
        }
        double a = Math.toRadians(hue);
        int kx = x + d / 2 + (int) Math.round(Math.cos(a) * sat * d / 2), ky = y + d / 2 + (int) Math.round(Math.sin(a) * sat * d / 2);
        g.renderOutline(kx - 3, ky - 3, 7, 7, TEXT);
        g.fill(x + d + 6, y, x + d + 6 + 36, y + 20, 0xFF000000 | color());
        g.renderOutline(x + d + 6, y, 36, 20, LINE);
        for (int i = 0; i < SWATCHES.length; i++) {
            int sx = x + d + 6 + (i % 4) * 9, sy = y + 26 + (i / 4) * 9;
            g.fill(sx, sy, sx + 8, sy + 8, SWATCHES[i]);
            if (mx >= sx && mx < sx + 8 && my >= sy && my < sy + 8) g.renderOutline(sx - 1, sy - 1, 10, 10, TEXT);
        }
    }

    boolean wheelClick(double mx, double my) {
        if (tool != PENCIL) return false;
        int x = 8, y = 182, d = 64;
        double dx = mx - x - d / 2.0, dy = my - y - d / 2.0;
        if (Math.hypot(dx, dy) <= d / 2.0 + 2) {
            hue = (float) ((Math.toDegrees(Math.atan2(dy, dx)) + 360) % 360);
            sat = (float) Math.min(1, Math.hypot(dx, dy) / (d / 2.0));
            return true;
        }
        for (int i = 0; i < SWATCHES.length; i++) {
            int sx = x + d + 6 + (i % 4) * 9, sy = y + 26 + (i / 4) * 9;
            if (mx >= sx && mx < sx + 8 && my >= sy && my < sy + 8) {
                float[] hsb = java.awt.Color.RGBtoHSB(SWATCHES[i] >> 16 & 255, SWATCHES[i] >> 8 & 255, SWATCHES[i] & 255, null);
                hue = hsb[0] * 360; sat = hsb[1]; val = hsb[2];
                rebuildWidgets();
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ ping animation

    /** UBICACIÓN DE … blinks and turns white; the friend's face pops in over their name; their path follows. */
    void pingFx(GuiGraphics g, long now) {
        if (ping == null) return;
        long t = now - pingAt;
        if (t > 60000) { ping = null; return; }
        String name = NetClient.s(ping, "name", "?").toUpperCase();
        boolean here = NetClient.s(ping, "dim", "").equals(dim());
        // the banner: starts cyan, fades to white, blinks three times
        float w = Math.min(1, t / 1400f);
        int col = mix(CYAN, TEXT, w);
        boolean blink = t < 1500 && (t / 250) % 2 == 1;
        String title = "UBICACIÓN DE " + name;
        int tw = width(title, 1.6f) + 24, cx = bx() + bw() / 2;
        float slide = easeOut(t / 400f);
        int ty = by() + 10 + Math.round((1 - slide) * -20);
        g.fill(cx - tw / 2, ty, cx + tw / 2, ty + 20, alpha(INK, 0.9f));
        g.fill(cx - tw / 2, ty, cx - tw / 2 + 3, ty + 20, col);
        if (!blink) label(g, title, cx - tw / 2 + 14, ty + 4, 1.6f, col);
        if (!here) { body(g, "Está en otro lugar: " + NetClient.s(ping, "dim", "?").replace("minecraft:", "").replace("network:", ""), cx - tw / 2 + 4, ty + 24, MUTED); return; }
        MapData.Track tr = MapData.TRACKS.get(NetClient.s(ping, "uuid", ""));
        double px = NetClient.d(ping, "x", 0), pz = NetClient.d(ping, "z", 0);
        if (tr != null && NetClient.s(ping, "dim", "").equals(tr.dim)) { double[] p = tr.pos(now); px = p[0]; pz = p[1]; }
        float sx = sx(px), sy = sy(pz);
        float pop = back((t - 500) / 450f);
        if (t < 500) return;
        // pulsing rings
        for (int i = 0; i < 3; i++) {
            float ph = ((now + i * 400) % 1200) / 1200f;
            int r = Math.round(6 + ph * 26);
            g.renderOutline(Math.round(sx) - r, Math.round(sy) - r, r * 2, r * 2, alpha(TEXT, (1 - ph) * 0.8f));
        }
        // avatar above the name, bobbing
        int size = Math.round(22 * pop);
        if (size > 1) {
            float bob = (float) Math.sin(now / 260.0) * 2;
            int ax = Math.round(sx) - size / 2, ay = Math.round(sy - 14 - size + bob);
            g.fill(ax - 2, ay - 2, ax + size + 2, ay + size + 2, TEXT);
            net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, MapData.skin(NetClient.s(ping, "uuid", minecraft.player.getUUID().toString())), ax, ay, size);
            g.fill(Math.round(sx) - 1, ay + size + 2, Math.round(sx) + 1, Math.round(sy) - 2, TEXT);
        }
        int nw = width(name, 1);
        g.fill(Math.round(sx) - nw / 2 - 4, Math.round(sy) + 4, Math.round(sx) + nw / 2 + 4, Math.round(sy) + 15, alpha(INK, 0.85f * Math.min(1, pop)));
        label(g, name, Math.round(sx) - nw / 2, Math.round(sy) + 6, 1f, alpha(TEXT, Math.min(1, pop)));
        g.fill(Math.round(sx) - 2, Math.round(sy) - 2, Math.round(sx) + 3, Math.round(sy) + 3, CYAN);
    }

    static int mix(int a, int b, float f) {
        int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * f), gg = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * f), bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * f);
        return 0xFF000000 | r << 16 | gg << 8 | bl;
    }

    // ------------------------------------------------------------------ hit tests on images

    /** Local (unrotated) coordinates of a world point relative to an element's centre. */
    static double[] local(MapData.El e, double wx, double wz) {
        double r = Math.toRadians(-e.rot), dx = wx - e.x, dz = wz - e.z;
        return new double[]{dx * Math.cos(r) - dz * Math.sin(r), dx * Math.sin(r) + dz * Math.cos(r)};
    }

    static double[] world(MapData.El e, double lx, double lz) {
        double r = Math.toRadians(e.rot);
        return new double[]{e.x + lx * Math.cos(r) - lz * Math.sin(r), e.z + lx * Math.sin(r) + lz * Math.cos(r)};
    }

    MapData.El hit(double mx, double my) {
        double wx = wx(mx), wz = wz(my);
        for (boolean clan : new boolean[]{false, true}) {
            List<MapData.El> l = MapData.layer(clan);
            for (int i = l.size() - 1; i >= 0; i--) {
                MapData.El e = l.get(i);
                if (!e.dim.equals(dim()) || e.type.equals("mark")) continue;
                double[] p = local(e, wx, wz);
                if (Math.abs(p[0]) <= e.w / 2 && Math.abs(p[1]) <= e.h / 2) return e;
            }
        }
        return null;
    }

    /** 0..3 for a corner handle under the mouse, 4 for the rotation knob, -1 for none. */
    int handle(MapData.El e, double mx, double my) {
        int[][] s = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
        for (int i = 0; i < 4; i++) {
            double[] w = world(e, s[i][0] * e.w / 2, s[i][1] * e.h / 2);
            if (Math.abs(sx(w[0]) - mx) <= 5 && Math.abs(sy(w[1]) - my) <= 5) return i;
        }
        double[] knob = world(e, 0, -e.h / 2 - 14 / zoom);
        if (Math.abs(sx(knob[0]) - mx) <= 6 && Math.abs(sy(knob[1]) - my) <= 6) return 4;
        return -1;
    }

    // ------------------------------------------------------------------ input

    @Override
    boolean down(double mx, double my, int button) {
        velX = velZ = 0;
        mouseX = mx; mouseY = my;
        if (super.down(mx, my, button)) return true;
        if (button == 0 && !editing && minecraft.player != null && Math.abs(mx - sx(minecraft.player.getX())) < 8 && Math.abs(my - sy(minecraft.player.getZ())) < 8) {   // (0.73.2) twice on your own square: as CENTRAR
            if (Util.getMillis() - CityMapScreen.meAt < 400) { follow = true; camXT = minecraft.player.getX(); camZT = minecraft.player.getZ(); CityMapScreen.meAt = 0; return true; }
            CityMapScreen.meAt = Util.getMillis();
        }
        if (editing && wheelClick(mx, my)) return true;
        if (!inMap(mx, my) || !WorldMap.usable(minecraft)) return false;
        downX = mx; downY = my; moved = false;
        lastWX = wx(mx); lastWZ = wz(my);
        if (!editing) { drag = Drag.PAN; return true; }   // at the side the map is only moved and marked
        if (tool == PENCIL || tool == ERASER) {
            drag = Drag.PAINT;
            touched = new HashSet<>();
            MapData.stamp(clanLayer, dim(), lastWX, lastWZ, cell, brush, tool == ERASER || button == 1 ? 0 : 0xFF000000 | color(), touched);
            return true;
        }
        MapData.El sel = MapData.selected;
        if (sel != null && sel.dim.equals(dim()) && button == 0) {
            int h = handle(sel, mx, my);
            if (h >= 0 && h < 4) { drag = Drag.CORNER; corner = h; return true; }
            if (h == 4) { drag = Drag.ROTATE; return true; }
        }
        MapData.El e = hit(mx, my);
        if (e != null && button == 0) {
            if (e != MapData.selected) { MapData.selected = e; rebuildWidgets(); }
            drag = Drag.MOVE;
            return true;
        }
        drag = Drag.PAN;
        return true;
    }

    @Override
    boolean dragged(double mx, double my, int button, double dx, double dy) {
        mouseX = mx; mouseY = my;
        if (Math.abs(mx - downX) + Math.abs(my - downY) > 3) moved = true;
        double wx = wx(mx), wz = wz(my);
        MapData.El e = MapData.selected;
        switch (drag) {
            case PAN -> { if (moved) { camXT -= dx / zoom; camZT -= dy / zoom; camX += (camXT - camX) * 0.6; camZ += (camZT - camZ) * 0.6; velX = velX * 0.5 - dx / zoom * 0.5; velZ = velZ * 0.5 - dy / zoom * 0.5; follow = false; } }
            case PAINT -> MapData.line(clanLayer, dim(), lastWX, lastWZ, wx, wz, cell, brush, tool == ERASER || button == 1 ? 0 : 0xFF000000 | color(), touched);
            case MOVE, WHEEL -> { if (e != null && moved) { e.x += wx - lastWX; e.z += wz - lastWZ; } }   // resizing with the wheel doesn't stop the drag
            case CORNER -> {
                if (e == null) break;
                int[][] s = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
                double[] opp = world(e, -s[corner][0] * e.w / 2, -s[corner][1] * e.h / 2);
                double r = Math.toRadians(-e.rot), ddx = wx - opp[0], ddz = wz - opp[1];
                double lx = ddx * Math.cos(r) - ddz * Math.sin(r), lz = ddx * Math.sin(r) + ddz * Math.cos(r);
                double nw = Math.max(1, Math.abs(lx)), nh = Math.max(1, Math.abs(lz));
                if (hasShiftDown()) { double f = Math.max(nw / e.w, nh / e.h); nw = e.w * f; nh = e.h * f; }
                double sxn = Math.signum(lx) == 0 ? 1 : Math.signum(lx), szn = Math.signum(lz) == 0 ? 1 : Math.signum(lz);
                double rr = Math.toRadians(e.rot), cx = sxn * nw / 2, cz = szn * nh / 2;
                e.x = opp[0] + cx * Math.cos(rr) - cz * Math.sin(rr);
                e.z = opp[1] + cx * Math.sin(rr) + cz * Math.cos(rr);
                e.w = nw; e.h = nh;
                corner = (sxn > 0 ? 1 : 0) + (szn > 0 ? 2 : 0);
            }
            case ROTATE -> {
                if (e == null) break;
                double a = Math.toDegrees(Math.atan2(wz - e.z, wx - e.x)) + 90;
                if (hasShiftDown()) a = Math.round(a / 15) * 15;
                e.rot = (a + 360) % 360;
            }
            default -> { return super.dragged(mx, my, button, dx, dy); }
        }
        lastWX = wx; lastWZ = wz;
        return true;
    }

    @Override
    boolean up(double mx, double my, int button) {
        Drag d = drag;
        drag = Drag.NONE;
        switch (d) {
            case PAINT -> { MapData.commit(clanLayer, dim(), touched); return true; }
            case MOVE, CORNER, ROTATE, WHEEL -> { if (MapData.selected != null) MapData.changed(MapData.selected); return true; }
            case PAN -> {
                if (!moved && button == 0) {
                    if (MapData.selected != null) { MapData.selected = null; rebuildWidgets(); return true; }
                    int wx = (int) Math.floor(wx(mx)), wz = (int) Math.floor(wz(my));
                    if (clanLayer && hasClan()) clanMark(wx, wz);
                    else if (!WorldMap.removeNear(wx, wz, 6 / zoom + 1)) WorldMap.addMark(wx, wz);
                    click();
                }
                return true;
            }
            default -> { return super.up(mx, my, button); }
        }
    }

    @Override
    boolean wheeled(double mx, double my, double sx, double sy) {
        if (super.wheeled(mx, my, sx, sy)) return true;
        MapData.El e = MapData.selected;
        if ((drag == Drag.MOVE || drag == Drag.WHEEL) && e != null) {   // holding the click on an image: the wheel resizes it
            double f = sy > 0 ? 1.1 : 1 / 1.1;
            e.w = Math.max(1, Math.min(4096, e.w * f)); e.h = Math.max(1, Math.min(4096, e.h * f));
            drag = Drag.WHEEL;
            return true;
        }
        if (inMap(mx, my)) { zoomT = Math.max(0.25f, Math.min(12f, zoomT * (sy > 0 ? 1.25f : 0.8f))); return true; }
        return false;
    }

    @Override
    void pointed(double mx, double my) { mouseX = mx; mouseY = my; super.pointed(mx, my); }

    @Override int tabIndex() { return editing ? -1 : RoomScreen.MAPA; }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        MapData.El e = MapData.selected;
        if (e != null && (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE)) { MapData.remove(e); MapData.selected = null; rebuildWidgets(); return true; }
        if (e != null && key == GLFW.GLFW_KEY_R) { e.rot = (e.rot + 90) % 360; MapData.changed(e); return true; }
        if (key == GLFW.GLFW_KEY_ESCAPE && (e != null || importPanel)) { MapData.selected = null; importPanel = false; rebuildWidgets(); return true; }
        if (key == GLFW.GLFW_KEY_ESCAPE && editing) { side(); return true; }   // from the tools back to the map at the side; ESC again shuts it
        if (ClientEvents.MAP.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() { if (minecraft != null && minecraft.level != null && minecraft.level.dimension() == Plots.WORLD) CityMapScreen.share(camXT, camZT, follow && !editing); MapData.save(); MapData.selected = null; super.removed(); }   // nothing stays chosen once the map is shut
}
