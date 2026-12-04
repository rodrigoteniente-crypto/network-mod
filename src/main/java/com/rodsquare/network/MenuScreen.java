package com.rodsquare.network;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

public class MenuScreen extends Screen {
    private static final String[] SECTIONS = {"INICIO", "PARCELAS", "CLAN", "MODOS", "RANKINGS", "TIENDA", "PERFIL", "AYUDA"};
    private int selected = 0;

    public MenuScreen() { super(Component.literal("NETWORK")); }

    @Override
    protected void init() {
        for (int i = 0; i < SECTIONS.length; i++) {
            int idx = i;
            addRenderableWidget(Button.builder(Component.literal(SECTIONS[i]), b -> { selected = idx; rebuildWidgets(); })
                .bounds(20, 50 + i * 24, 100, 20).build());
        }
        if (selected == 0) {
            addRenderableWidget(Button.builder(Component.literal("Depositar diamantes"), b -> send(NetworkMod.DEPOSIT)).bounds(140, 90, 140, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Retirar 16"), b -> send(NetworkMod.WITHDRAW)).bounds(140, 114, 140, 20).build());
        }
        if (selected == 1) {
            addRenderableWidget(Button.builder(Component.literal("Ir a mi parcela"), b -> send(NetworkMod.GO_PLOT)).bounds(140, 90, 140, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Volver al spawn"), b -> send(NetworkMod.GO_SPAWN)).bounds(140, 114, 140, 20).build());
        }
    }

    private void send(int id) {
        PacketDistributor.sendToServer(new NetworkMod.Action(id));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.fill(0, 0, width, 36, 0xF0070707);
        g.fill(20, 34, 120, 35, 0xFFFF1F3D);
        g.drawString(font, "RODSQUARE PRESENTA:", 20, 8, 0xFF9A9A96);
        g.drawString(font, "NETWORK", 20, 20, 0xFFF4F4F2);
        int x = 140;
        g.fill(x - 6, 44, width - 20, height - 20, 0xC0141414);
        g.drawString(font, SECTIONS[selected], x, 52, 0xFFF4F4F2);
        String body = selected == 0
            ? "Depositados: " + NetworkMod.clientBalance + "   En mano: " + (minecraft.player == null ? 0 : minecraft.player.getInventory().countItem(Items.DIAMOND))
            : selected == 1 ? "Tu primera parcela es gratis: 32x32 en el mundo de parcelas." : "En construcción.";
        g.drawString(font, body, x, 70, 0xFFC9C9C4);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
