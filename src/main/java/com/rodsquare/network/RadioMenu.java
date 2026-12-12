package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** A portable radio's menu: its station (one of the server's), on or off; the one on the floor can be taken back. */
final class RadioMenu extends net.minecraft.client.gui.screens.Screen {
    final BlockPos pos;   // null: the one in your hand
    String station;
    boolean on;
    int vol = 100, sentVol = 100;

    RadioMenu(BlockPos pos, String station, boolean on) { super(Component.literal("RADIO")); this.pos = pos; this.station = station; this.on = on; }

    static void open(com.google.gson.JsonObject o) {
        BlockPos p = NetClient.b(o, "b") ? new BlockPos(NetClient.i(o, "x", 0), NetClient.i(o, "y", 0), NetClient.i(o, "z", 0)) : null;
        String s = NetClient.s(o, "s", "");
        if (s.isEmpty() && !RadioClient.stations.isEmpty()) s = RadioClient.stations.get(0).id;
        RadioMenu m = new RadioMenu(p, s, NetClient.b(o, "on"));
        m.vol = m.sentVol = NetClient.i(o, "v", 100);
        net.minecraft.client.Minecraft.getInstance().setScreen(m);
    }

    int px() { return width / 2 - 130; }
    int py() { return height / 2 - 80; }

    void send(boolean take) {
        Map<String, Object> m = new java.util.HashMap<>(Map.of("s", station, "on", on, "b", pos != null, "take", take, "v", vol));
        if (pos != null) { m.put("x", pos.getX()); m.put("y", pos.getY()); m.put("z", pos.getZ()); }
        NetClient.send("rdSet", m);
    }

    @Override
    protected void init() {
        int x = px(), y = py();
        var st = RadioClient.stations;
        for (int i = 0; i < Math.min(5, st.size()); i++) {
            String id = st.get(i).id;
            addRenderableWidget(new NButton(x + 12, y + 34 + i * 18, 236, 16, ClientEvents.vt(st.get(i).name.toUpperCase()), b -> { station = id; send(false); rebuildWidgets(); }, id.equals(station)));
        }
        addRenderableWidget(new Ui.Slider(x + 12, y + 122, 236, "VOLUMEN", 0, 100, vol, v -> Math.round(v) + "%", v -> { vol = (int) Math.round(v); if (Math.abs(vol - sentVol) >= 5 || vol == 0 || vol == 100) { sentVol = vol; send(false); } }));
        NButton pw = new NButton(x + 12, y + 146, pos != null ? 116 : 236, 18, ClientEvents.vt(on ? "PRENDIDA · APAGAR" : "APAGADA · PRENDER"), b -> { on = !on; send(false); rebuildWidgets(); }, false);
        if (!on) pw.primary(RED);
        addRenderableWidget(pw);
        if (pos != null) addRenderableWidget(new NButton(x + 132, y + 146, 116, 18, ClientEvents.vt("LEVANTARLA"), b -> { send(true); onClose(); }, false));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float dt) {
        g.fill(0, 0, width, height, 0xB0000000);
        int x = px(), y = py();
        g.fill(x, y, x + 260, y + 176, 0xF00B0B0B);
        g.renderOutline(x, y, 260, 176, LINE);
        g.fill(x, y, x + 260, y + 2, RED);
        label(g, pos != null ? "LA RADIO DEL PISO" : "TU RADIO", x + 12, y + 10, 1.4f, TEXT);
        if (RadioClient.stations.isEmpty()) body(g, "No hay estaciones en el server todavía.", x + 12, y + 40, MUTED);
        body(g, "Suena para todos los que estén cerca.", x + 12, y + 22, MUTED);
        super.render(g, mx, my, dt);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float dt) { }
    @Override
    public boolean isPauseScreen() { return false; }
}
