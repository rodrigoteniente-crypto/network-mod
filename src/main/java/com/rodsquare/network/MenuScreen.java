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
        for (int i = 0; i < SECTIONS.length; i++) { int idx = i; btn(String.format("%02d  %s", i, SECTIONS[i]), 24, 58 + i * 22, 110, b -> { selected = idx; rebuildWidgets(); }, i == selected); }
        int x = 156, y = 104;
        switch (selected) {
            case 0 -> { btn("DEPOSITAR DIAMANTES", x, y, 150, b -> send(NetworkMod.DEPOSIT, "")); btn("RETIRAR 16", x, y + 22, 150, b -> send(NetworkMod.WITHDRAW, "")); }
            case 1 -> {
                NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
                btn("IR A MI PARCELA", x, y, 150, b -> send(NetworkMod.GO_PLOT, ""));
                btn("VOLVER A LA AZOTEA", x, y + 22, 150, b -> send(NetworkMod.GO_SPAWN, ""));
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
        float in = Ui.easeOut((net.minecraft.Util.getMillis() - openedAt) / 260f);
        // paper wash over the world, darker toward the floor like the shafts
        g.fillGradient(0, 0, width, height, Ui.alpha(0xF2E8DFCC, in), Ui.alpha(0xF2BFB39A, in));
        g.pose().pushPose();
        g.pose().translate(0, (1 - in) * 6, 0);
        g.drawString(font, ClientEvents.vt("RODSQUARE PRESENTA:"), 24, 12, Ui.DIM, false);
        g.pose().pushPose();
        g.pose().translate(24, 22, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(font, ClientEvents.vt("NETWORK"), 0, 0, Ui.INK, false);
        g.pose().popPose();
        String floor = String.format("PISO %02d", selected);
        g.drawString(font, ClientEvents.vt(floor), width - 24 - font.width(ClientEvents.vt(floor)), 14, Ui.INK, false);
        g.fill(24, 44, width - 24, 45, Ui.RULE);
        int x = 156;
        g.fill(x - 12, 58, x - 11, height - 30, Ui.RULE);
        g.pose().pushPose();
        g.pose().translate(x, 58, 0);
        g.pose().scale(1.6f, 1.6f, 1);
        g.drawString(font, ClientEvents.vt(SECTIONS[selected]), 0, 0, Ui.INK, false);
        g.pose().popPose();
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        String body = switch (selected) {
            case 0 -> "◆ " + NetworkMod.clientBalance + " depositados   ◆ " + (minecraft.player == null ? 0 : minecraft.player.getInventory().countItem(Items.DIAMOND)) + " en mano";
            case 1 -> "Tu sala de estar. Invitados: " + split(pi.myGuests()).size() + " / " + pi.limit();
            case 4 -> "Diamantes depositados, top 10.";
            case 5 -> "Tienda de skins: muy pronto.";
            default -> "Esta sala todavía está vacía.";
        };
        g.drawString(font, ClientEvents.mono(body), x, 82, selected == 0 ? Ui.INK_CYAN : Ui.DIM, false);
        if (selected == 4) {
            int i = 0;
            for (String row : split(NetworkMod.clientRanking)) {
                String[] kv = row.split(":");
                if (kv.length < 2) continue;
                int ry = 104 + i * 16;
                g.drawString(font, ClientEvents.vt(String.format("%02d  ", i + 1) + kv[0].toUpperCase()), x, ry, i == 0 ? Ui.INK_YELLOW : Ui.INK, false);
                g.drawString(font, ClientEvents.mono("◆ " + kv[1]), x + 170, ry, Ui.INK_CYAN, false);
                g.fill(x, ry + 12, x + 230, ry + 13, Ui.RULE);
                i++;
            }
            if (i == 0) g.drawString(font, ClientEvents.mono("Todavía nadie depositó diamantes."), x, 104, Ui.DIM, false);
        }
        String foot = "N  CERRAR";
        g.drawString(font, ClientEvents.vt(foot), width - 24 - font.width(ClientEvents.vt(foot)), height - 20, Ui.DIM, false);
        super.render(g, mx, my, pt);
        g.pose().popPose();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientEvents.MENU.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
