package com.rodsquare.network;

import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

public class MenuScreen extends Screen {
    private static final String[] SECTIONS = {"INICIO", "PARCELAS", "CLAN", "MODOS", "RANKINGS", "TIENDA", "PERFIL", "AYUDA"};
    private static int selected = 0;

    public MenuScreen() { super(Component.literal("NETWORK")); }

    private final long openedAt = net.minecraft.Util.getMillis();

    private Button btn(String label, int x, int y, int w, Button.OnPress press) { return btn(label, x, y, w, press, false); }

    private Button btn(String label, int x, int y, int w, Button.OnPress press, boolean active) {
        return addRenderableWidget(new Ui.NButton(x, y, w, 18, ClientEvents.vt(label), press, active));
    }

    @Override
    protected void init() {
        for (int i = 0; i < SECTIONS.length; i++) { int idx = i; btn(SECTIONS[i], 20, 50 + i * 22, 100, b -> { selected = idx; rebuildWidgets(); }, i == selected); }
        int x = 140, y = 92;
        switch (selected) {
            case 0 -> { btn("DEPOSITAR DIAMANTES", x, y, 150, b -> send(NetworkMod.DEPOSIT, "")); btn("RETIRAR 16", x, y + 22, 150, b -> send(NetworkMod.WITHDRAW, "")); }
            case 1 -> {
                NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
                btn("IR A MI PARCELA", x, y, 150, b -> send(NetworkMod.GO_PLOT, ""));
                btn("VOLVER AL SUBTE", x, y + 22, 150, b -> send(NetworkMod.GO_SPAWN, ""));
                btn("AMPLIAR +5 (◆ 16)", x, y + 44, 150, b -> send(NetworkMod.UPGRADE, ""));
                List<String> mine = split(pi.myGuests());
                int i = 0;
                for (var info : minecraft.getConnection().getOnlinePlayers()) {
                    String n = info.getProfile().getName();
                    if (n.equals(minecraft.player.getGameProfile().getName()) || i >= 8) continue;
                    boolean in = mine.stream().anyMatch(n::equalsIgnoreCase);
                    btn((in ? "QUITAR " : "INVITAR ") + n, x + 160, y + 22 * i++, 150, b -> send(in ? NetworkMod.UNINVITE : NetworkMod.INVITE, n));
                }
                int j = 0;
                for (String host : split(pi.invitedTo())) if (j < 4) btn("VISITAR A " + host, x, y + 76 + 22 * j++, 150, b -> send(NetworkMod.VISIT, host));
            }
            default -> { }
        }
    }

    static List<String> split(String csv) { return csv.isEmpty() ? List.of() : Arrays.asList(csv.split(",")); }

    private void send(int id, String arg) {
        PacketDistributor.sendToServer(new NetworkMod.Action(id, arg));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        float in = Ui.easeOut((net.minecraft.Util.getMillis() - openedAt) / 220f);
        g.fill(0, 0, width, height, Ui.alpha(0xE6070707, in));
        g.pose().pushPose();
        g.pose().translate(0, (1 - in) * 6, 0);
        g.fill(0, 0, width, 38, 0xFF070707);
        g.fill(0, 38, width, 39, 0xFF2E2E2E);
        g.drawString(font, ClientEvents.vt("RODSQUARE PRESENTA:"), 20, 8, 0xFF9A9A96, false);
        g.drawString(font, ClientEvents.vt("NETWORK"), 20, 21, 0xFFF4F4F2, false);
        int x = 140;
        g.fill(x - 8, 46, width - 20, height - 20, 0xFF141414);
        g.renderOutline(x - 8, 46, width - 12 - x, height - 66, 0xFF2E2E2E);
        g.drawString(font, ClientEvents.vt(SECTIONS[selected]), x, 54, 0xFFD8C8A8, false);
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        String body = switch (selected) {
            case 0 -> "◆ " + NetworkMod.clientBalance + " depositados   ◆ " + (minecraft.player == null ? 0 : minecraft.player.getInventory().countItem(Items.DIAMOND)) + " en mano";
            case 1 -> "Tu sala de estar. Invitados: " + split(pi.myGuests()).size() + " / " + pi.limit();
            case 4 -> "Ranking de diamantes depositados";
            case 5 -> "Tienda de skins: muy pronto.";
            default -> "En construcción.";
        };
        g.drawString(font, ClientEvents.mono(body), x, 70, selected == 0 ? 0xFF00E5FF : 0xFFC9C9C4, false);
        if (selected == 4) {
            int i = 0;
            for (String row : split(NetworkMod.clientRanking)) {
                String[] kv = row.split(":");
                if (kv.length < 2) continue;
                int ry = 92 + i * 16;
                g.drawString(font, ClientEvents.vt((i + 1) + ".  " + kv[0].toUpperCase()), x, ry, i == 0 ? 0xFFFFD23F : 0xFFD8C8A8, false);
                g.drawString(font, ClientEvents.mono("◆ " + kv[1]), x + 160, ry, 0xFF00E5FF, false);
                i++;
            }
            if (i == 0) g.drawString(font, ClientEvents.mono("Todavía nadie depositó diamantes."), x, 92, 0xFF9A9A96, false);
        }
        super.render(g, mx, my, pt);
        g.pose().popPose();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override
    public boolean isPauseScreen() { return false; }
}
