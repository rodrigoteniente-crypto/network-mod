package com.rodsquare.network;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

public class MenuScreen extends Screen {
    private static final String[] SECTIONS = {"INICIO", "PARCELAS", "CLAN", "MODOS", "RANKINGS", "TIENDA", "PERFIL", "AYUDA"};
    private int selected = 0;

    public MenuScreen() { super(Component.literal("NETWORK")); }

    @Override
    protected void init() {
        for (int i = 0; i < SECTIONS.length; i++) {
            int idx = i;
            addRenderableWidget(Button.builder(Component.literal(SECTIONS[i]), b -> selected = idx)
                .bounds(20, 50 + i * 24, 100, 20).build());
        }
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
            ? "Diamantes en mano: " + (minecraft.player == null ? 0 : minecraft.player.getInventory().countItem(Items.DIAMOND))
            : "En construcción.";
        g.drawString(font, body, x, 70, 0xFFC9C9C4);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
