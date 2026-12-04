package com.rodsquare.network;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import org.lwjgl.glfw.GLFW;

public final class ClientEvents {
    static final ResourceLocation VT323 = ResourceLocation.fromNamespaceAndPath("network", "vt323"), MONO = ResourceLocation.fromNamespaceAndPath("network", "mono");
    static final int BG = 0xE6070707, LINE = 0xFF2E2E2E, BONE = 0xFFD8C8A8, CYAN = 0xFF00E5FF, YELLOW = 0xFFFFD23F, GREEN = 0xFF53FC18, MUTED = 0xFF9A9A96;
    static final KeyMapping MENU = new KeyMapping("key.network.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, "key.categories.network");

    static Component vt(String s) { return Component.literal(s).withStyle(st -> st.withFont(VT323)); }
    static Component mono(String s) { return Component.literal(s).withStyle(st -> st.withFont(MONO)); }

    static String route(Minecraft mc) {
        var d = mc.level.dimension();
        return d == Lobby.WORLD ? "LOBBY // SUBTE" : d == Plots.WORLD ? "PARCELAS" : "MUNDO";
    }

    static void panel(GuiGraphics g, Minecraft mc) {
        int w = 132, x = g.guiWidth() - w - 8, y = 8, h = 74;
        g.fill(x, y, x + w, y + h, BG);
        g.renderOutline(x, y, w, h, LINE);
        g.drawString(mc.font, vt("NETWORK // SISTEMA"), x + 8, y + 6, BONE, false);
        g.fill(x + 8, y + 17, x + w - 8, y + 18, LINE);
        g.drawString(mc.font, vt("RUTA"), x + 8, y + 22, MUTED, false);
        g.drawString(mc.font, vt(route(mc)), x + 40, y + 22, YELLOW, false);
        g.drawString(mc.font, mono("◆ " + NetworkMod.clientBalance + " depositados"), x + 8, y + 35, CYAN, false);
        g.drawString(mc.font, mono("◆ " + mc.player.getInventory().countItem(Items.DIAMOND) + " en mano"), x + 8, y + 46, CYAN, false);
        g.drawString(mc.font, vt("KICK // SIN VINCULAR"), x + 8, y + 59, MUTED, false);
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        if (!pi.host().isEmpty()) {
            int py = y + h + 6, ph = 40;
            g.fill(x, py, x + w, py + ph, BG);
            g.renderOutline(x, py, w, ph, LINE);
            g.drawString(mc.font, vt("PARCELA // SOCIAL"), x + 8, py + 6, YELLOW, false);
            g.drawString(mc.font, vt("ANFITRIÓN: " + pi.host().toUpperCase()), x + 8, py + 18, BONE, false);
            g.drawString(mc.font, vt("INVITADOS: " + pi.guests() + " / " + pi.limit()), x + 8, py + 29, BONE, false);
        }
        String prompt = prompt(mc);
        if (prompt != null) {
            Component c = vt("[E] " + prompt);
            int tw = mc.font.width(c), cx = g.guiWidth() / 2 - tw / 2, cy = g.guiHeight() / 2 + 14;
            g.fill(cx - 6, cy - 4, cx + tw + 6, cy + 11, BG);
            g.renderOutline(cx - 6, cy - 4, tw + 12, 15, YELLOW);
            g.drawString(mc.font, c, cx, cy, YELLOW, false);
        }
    }

    /** What [E] does at the crosshair, or null to keep the normal inventory key. */
    static String prompt(Minecraft mc) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || mc.level == null) return null;
        var st = mc.level.getBlockState(hit.getBlockPos());
        if (st.is(Blocks.LODESTONE) && mc.level.dimension() == Lobby.WORLD) return "VIAJAR";
        if (st.getBlock() instanceof net.minecraft.world.level.block.StairBlock && !mc.player.isPassenger()) return "SENTARSE";
        return null;
    }

    @EventBusSubscriber(modid = "network", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Mod {
        @SubscribeEvent
        static void keys(RegisterKeyMappingsEvent e) { e.register(MENU); }

        @SubscribeEvent
        static void hud(RegisterGuiLayersEvent e) {
            e.registerAboveAll(ResourceLocation.fromNamespaceAndPath("network", "hud"), (g, dt) -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null && mc.level != null && !mc.options.hideGui) panel(g, mc);
            });
        }
    }

    @EventBusSubscriber(modid = "network", value = Dist.CLIENT)
    public static final class Game {
        /** [E] interacts with terminals and seats instead of opening the inventory. */
        @SubscribeEvent
        static void pre(ClientTickEvent.Pre e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.screen == null && prompt(mc) != null && mc.options.keyInventory.consumeClick())
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new NetworkMod.Action(NetworkMod.INTERACT, ""));
        }

        @SubscribeEvent
        static void tick(ClientTickEvent.Post e) {
            while (MENU.consumeClick()) Minecraft.getInstance().setScreen(new MenuScreen());
        }

        /** Background music off: the server sets the mood with ambient sound only. */
        @SubscribeEvent
        static void music(PlaySoundEvent e) {
            if (e.getSound() != null && e.getSound().getSource() == SoundSource.MUSIC) e.setSound(null);
        }
    }
}
