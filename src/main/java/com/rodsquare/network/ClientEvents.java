package com.rodsquare.network;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

public final class ClientEvents {
    static final ResourceLocation VT323 = ResourceLocation.fromNamespaceAndPath("network", "vt323");
    static Component vt(String s) { return Component.literal(s).withStyle(st -> st.withFont(VT323)); }

    static final KeyMapping MENU = new KeyMapping("key.network.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, "key.categories.network");

    @EventBusSubscriber(modid = "network", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Mod {
        @SubscribeEvent
        static void keys(RegisterKeyMappingsEvent e) { e.register(MENU); }

        @SubscribeEvent
        static void hud(RegisterGuiLayersEvent e) {
            e.registerAboveAll(ResourceLocation.fromNamespaceAndPath("network", "hud"), (g, dt) -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player == null || mc.options.hideGui) return;
                int w = g.guiWidth(), x = w - 126, y = 8, h = 46;
                g.fill(x, y, w - 8, y + h, 0xD9141414);
                g.renderOutline(x, y, w - 8 - x, h, 0xFF2E2E2E);
                g.drawString(mc.font, vt("NETWORK"), x + 7, y + 6, 0xFFD8C8A8, false);
                g.drawString(mc.font, vt("◆ " + NetworkMod.clientBalance + " DEPOSITADOS"), x + 7, y + 19, 0xFF00E5FF, false);
                g.drawString(mc.font, vt("◆ " + mc.player.getInventory().countItem(Items.DIAMOND) + " EN MANO"), x + 7, y + 31, 0xFF00E5FF, false);
            });
        }
    }

    @EventBusSubscriber(modid = "network", value = Dist.CLIENT)
    public static final class Game {
        @SubscribeEvent
        static void tick(ClientTickEvent.Post e) {
            while (MENU.consumeClick()) Minecraft.getInstance().setScreen(new MenuScreen());
        }
    }
}
