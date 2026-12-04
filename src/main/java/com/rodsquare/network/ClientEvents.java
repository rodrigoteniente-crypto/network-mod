package com.rodsquare.network;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import static com.rodsquare.network.Ui.*;

public final class ClientEvents {
    static final ResourceLocation VT323 = ResourceLocation.fromNamespaceAndPath("network", "vt323"), MONO = ResourceLocation.fromNamespaceAndPath("network", "mono");
    static final KeyMapping MENU = new KeyMapping("key.network.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, "key.categories.network");
    static final long TOAST_MS = 4200, FADE_MS = 650;

    // animation state (render thread only)
    static long joinedAt, toastAt;
    static double shownBalance, shownHand;

    static Component vt(String s) { return Component.literal(s).withStyle(st -> st.withFont(VT323)); }
    static Component mono(String s) { return Component.literal(s).withStyle(st -> st.withFont(MONO)); }

    static String route(Minecraft mc) {
        var d = mc.level.dimension();
        return d == Lobby.WORLD ? "LOBBY // AZOTEA" : d == Plots.WORLD ? "PARCELAS" : "MUNDO";
    }

    /** What [E] does at the crosshair, or null to keep the normal inventory key. */
    static String prompt(Minecraft mc) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || mc.level == null || mc.player == null) return null;
        var st = mc.level.getBlockState(hit.getBlockPos());
        if (st.getBlock() instanceof StairBlock && !mc.player.isPassenger()) return "SENTARSE";
        return null;
    }

    static void hud(GuiGraphics g, Minecraft mc, float dt) {
        long now = Util.getMillis();
        float in = easeOut((now - joinedAt) / 450f);
        // numbers glide toward their value instead of jumping
        double k = Math.min(1, dt * 0.25);
        shownBalance += (NetworkMod.clientBalance - shownBalance) * k;
        shownHand += (mc.player.getInventory().countItem(Items.DIAMOND) - shownHand) * k;

        int w = 136, h = 76, x = g.guiWidth() - w - 8 + Math.round((1 - in) * 24), y = 8;
        g.pose().pushPose();
        box(g, x, y, w, h, alpha(LINE, in));
        g.drawString(mc.font, vt("NETWORK // SISTEMA"), x + 8, y + 6, alpha(BONE, in), false);
        g.fill(x + 8, y + 17, x + w - 8, y + 18, alpha(LINE, in));
        g.drawString(mc.font, vt("RUTA"), x + 8, y + 22, alpha(MUTED, in), false);
        g.drawString(mc.font, vt(route(mc)), x + 36, y + 22, alpha(YELLOW, in), false);
        g.drawString(mc.font, mono("◆ " + Math.round(shownBalance) + " depositados"), x + 8, y + 35, alpha(CYAN, in), false);
        g.drawString(mc.font, mono("◆ " + Math.round(shownHand) + " en mano"), x + 8, y + 46, alpha(CYAN, in), false);
        g.drawString(mc.font, vt("KICK // SIN VINCULAR"), x + 8, y + 61, alpha(MUTED, in), false);

        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        if (!pi.host().isEmpty()) {
            int py = y + h + 6;
            box(g, x, py, w, 42, LINE);
            g.fill(x, py, x + 2, py + 42, YELLOW);
            g.drawString(mc.font, vt("PARCELA // SOCIAL"), x + 8, py + 6, YELLOW, false);
            g.drawString(mc.font, vt("ANFITRIÓN  " + pi.host().toUpperCase()), x + 8, py + 18, BONE, false);
            g.drawString(mc.font, vt("INVITADOS  " + pi.guests() + " / " + pi.limit()), x + 8, py + 29, BONE, false);
        }
        g.pose().popPose();

        String prompt = prompt(mc);
        if (prompt != null) {
            Component c = vt("[E] " + prompt);
            int tw = mc.font.width(c), cx = g.guiWidth() / 2 - tw / 2, cy = g.guiHeight() / 2 + 16;
            float pulse = 0.65f + 0.35f * (float) Math.sin(now / 260.0);
            box(g, cx - 7, cy - 5, tw + 14, 17, alpha(YELLOW, pulse));
            g.drawString(mc.font, c, cx, cy, YELLOW, false);
        }
        placeCard(g, mc, now);
        toasts(g, mc, now);
        long f = now - NetworkMod.fadeAt;
        if (f < FADE_MS) g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha(0xFF070707, 1 - easeOut(f / (float) FADE_MS)));
    }

    static final String[][] PLACES = {
        {"MUNDO", "Supervivencia con diamantes escasos"},
        {"PARCELAS", "Tu sala de estar, para vos y tus invitados"},
        {"PVP", "Arenas cerradas, muy pronto"}};
    static final int[] PLACE_COLORS = {BONE, YELLOW, RED};
    static int place = -1;
    static long placeAt;

    /** Names places without floating text: a card fades in when you approach a portal, and a title on arrival. */
    static void placeCard(GuiGraphics g, Minecraft mc, long now) {
        if (mc.level.dimension() != Lobby.WORLD) { place = -1; return; }
        int near = -1;
        for (int i = 0; i < 3; i++) {
            double dx = mc.player.getX() - Lobby.PORTALS[i][0], dz = mc.player.getZ() - Lobby.PORTALS[i][1];
            if (dx * dx + dz * dz < 8 * 8 && mc.player.getY() > Lobby.TOP - 4) near = i;
        }
        if (near != place) { place = near; placeAt = now; }
        float arrive = (now - joinedAt) / 1000f;
        if (place < 0 && arrive < 4.5f) {
            float a = arrive < 0.6f ? easeOut(arrive / 0.6f) : arrive > 3.5f ? 1 - easeOut(arrive - 3.5f) : 1;
            centered(g, mc, vt("RODSQUARE PRESENTA:"), g.guiHeight() / 3 - 18, 1.2f, alpha(MUTED, a));
            centered(g, mc, vt("NETWORK"), g.guiHeight() / 3, 3.2f, alpha(TEXT, a));
            return;
        }
        if (place < 0) return;
        float a = easeOut((now - placeAt) / 350f);
        int y = g.guiHeight() - 92 - Math.round((1 - a) * 8);
        int accent = PLACE_COLORS[place];
        centered(g, mc, vt(PLACES[place][0]), y, 2.4f, alpha(accent, a));
        centered(g, mc, mono(PLACES[place][1]), y + 24, 1f, alpha(BONE, a));
        centered(g, mc, vt("TIRATE PARA ENTRAR"), y + 37, 1f, alpha(MUTED, a * (0.6f + 0.4f * (float) Math.sin(now / 300.0))));
    }

    static void centered(GuiGraphics g, Minecraft mc, Component c, int y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(g.guiWidth() / 2f, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(mc.font, c, -mc.font.width(c) / 2, 0, color, false);
        g.pose().popPose();
    }

    /** One toast at a time under the boss bar: slide in, hold, slide out. */
    static void toasts(GuiGraphics g, Minecraft mc, long now) {
        NetworkMod.Toast t = NetworkMod.toasts.peek();
        if (t == null) return;
        if (toastAt == 0) toastAt = now;
        long age = now - toastAt;
        if (age > TOAST_MS) { NetworkMod.toasts.poll(); toastAt = 0; return; }
        float a = age < 250 ? easeOut(age / 250f) : age > TOAST_MS - 300 ? 1 - easeOut((age - (TOAST_MS - 300)) / 300f) : 1;
        Component title = vt(t.title()), body = mono(t.body());
        int w = Math.max(mc.font.width(title), mc.font.width(body)) + 22, x = g.guiWidth() / 2 - w / 2, y = 24 - Math.round((1 - a) * 10);
        int accent = 0xFF000000 | t.accent();
        g.fill(x, y, x + w, y + 30, alpha(BG, a));
        g.renderOutline(x, y, w, 30, alpha(LINE, a));
        g.fill(x, y, x + 3, y + 30, alpha(accent, a));
        g.drawString(mc.font, title, x + 11, y + 5, alpha(accent, a), false);
        g.drawString(mc.font, body, x + 11, y + 17, alpha(BONE, a), false);
    }

    @EventBusSubscriber(modid = "network", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Mod {
        @SubscribeEvent
        static void keys(RegisterKeyMappingsEvent e) { e.register(MENU); }

        @SubscribeEvent
        static void layers(RegisterGuiLayersEvent e) {
            e.registerAboveAll(ResourceLocation.fromNamespaceAndPath("network", "hud"), (g, dt) -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null && mc.level != null && !mc.options.hideGui) hud(g, mc, dt.getGameTimeDeltaTicks());
            });
        }
    }

    @EventBusSubscriber(modid = "network", value = Dist.CLIENT)
    public static final class Game {
        @SubscribeEvent
        static void login(ClientPlayerNetworkEvent.LoggingIn e) {
            joinedAt = Util.getMillis();
            NetworkMod.toasts.clear();
            toastAt = 0;
        }

        /** [E] interacts with terminals and seats instead of opening the inventory. */
        @SubscribeEvent
        static void pre(ClientTickEvent.Pre e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.screen == null && prompt(mc) != null && mc.options.keyInventory.consumeClick())
                PacketDistributor.sendToServer(new NetworkMod.Action(NetworkMod.INTERACT, ""));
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
