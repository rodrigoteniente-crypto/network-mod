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
    static final KeyMapping MAP = new KeyMapping("key.network.map", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.network");
    static final KeyMapping MENU = new KeyMapping("key.network.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, "key.categories.network");
    static final long TOAST_MS = 4200, FADE_MS = 650;

    // animation state (render thread only)
    static long joinedAt, toastAt;
    static double shownBalance, shownHand;

    static Component vt(String s) { return Component.literal(s).withStyle(st -> st.withFont(VT323)); }
    static Component mono(String s) { return Component.literal(s).withStyle(st -> st.withFont(MONO)); }

    static String route(Minecraft mc) {
        var d = mc.level.dimension();
        return d == Lobby.WORLD ? "LOBBY // CIUDAD" : d == Plots.WORLD ? "PARCELAS" : "MUNDO";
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
        int handNow = mc.player.getInventory().countItem(Items.DIAMOND);
        if (handNow != lastBalance) { lastBalance = handNow; flashAt = now; }
        float flash = 1 - easeOut((now - flashAt) / 900f);
        if (flash > 0) g.fill(x + 1, y + 32, x + w - 1, y + 45, alpha(0x5500E5FF, flash));
        icon(g, Items.DIAMOND, x + 7, y + 33, 0.6f);
        g.drawString(mc.font, mono(Math.round(shownHand) + " diamantes"), x + 20, y + 35, alpha(CYAN, in), false);
        icon(g, Items.GRASS_BLOCK, x + 7, y + 44, 0.6f);
        g.drawString(mc.font, mono(NetworkMod.clientPlot.myLots() + (NetworkMod.clientPlot.myLots() == 1 ? " lote" : " lotes")), x + 20, y + 46, alpha(YELLOW, in), false);
        g.drawString(mc.font, vt("KICK // SIN VINCULAR"), x + 8, y + 61, alpha(MUTED, in), false);

        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        if (pi.here() == NetworkMod.PlotInfo.HERE_BUYABLE || pi.here() == NetworkMod.PlotInfo.HERE_FREE) {
            int py = y + h + 6;
            box(g, x, py, w, 42, LINE);
            g.fill(x, py, x + 2, py + 42, YELLOW);
            g.drawString(mc.font, vt("LOTE LIBRE"), x + 8, py + 6, YELLOW, false);
            if (pi.here() == NetworkMod.PlotInfo.HERE_BUYABLE) {
                icon(g, Items.DIAMOND, x + 7, py + 16, 0.6f);
                g.drawString(mc.font, mono(Plots.LOT_PRICE + " para sumarlo"), x + 20, py + 18, BONE, false);
                g.drawString(mc.font, vt("N → PARCELAS → COMPRAR"), x + 8, py + 30, MUTED, false);
            } else g.drawString(mc.font, mono("Pegado a los tuyos: comprable"), x + 8, py + 20, MUTED, false);
        } else if (!pi.host().isEmpty()) {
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
        if (WorldMap.usable(mc)) { minimap(g, mc, in); compass(g, mc, in); } else if (mc.level.dimension() == Lobby.WORLD) compass(g, mc, in);
        hint(g, mc, now);
        placeCard(g, mc, now);
        toasts(g, mc, now);
        intro(g, mc, now);
        long f = now - NetworkMod.fadeAt;
        if (f < FADE_MS) g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha(0xFF070707, 1 - easeOut(f / (float) FADE_MS)));
    }

    static long lastBalance;
    static long flashAt;

    static void icon(GuiGraphics g, net.minecraft.world.item.Item item, int x, int y, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.renderItem(new net.minecraft.world.item.ItemStack(item), 0, 0);
        g.pose().popPose();
    }

    /** Always-on reminder that N opens the menu; breathes slowly so it's seen but not loud. */
    static void hint(GuiGraphics g, Minecraft mc, long now) {
        float a = 0.55f + 0.25f * (float) Math.sin(now / 900.0);
        int x = 8, y = g.guiHeight() - 20;
        g.fill(x, y, x + 13, y + 13, alpha(BG, a + 0.2f));
        g.renderOutline(x, y, 13, 13, alpha(BONE, a));
        g.drawString(mc.font, vt("N"), x + 4, y + 3, alpha(TEXT, a + 0.2f), false);
        g.drawString(mc.font, vt("MENÚ   M  MAPA"), x + 18, y + 3, alpha(BONE, a), false);
    }

    static void minimap(GuiGraphics g, Minecraft mc, float in) {
        int s = 72, x = 8 - Math.round((1 - in) * 24), y = 8;
        g.fill(x - 1, y - 1, x + s + 1, y + s + 1, alpha(LINE, in));
        WorldMap.draw(g, x, y, s, s, mc.player.getX(), mc.player.getZ(), 1f, false);
        g.drawString(mc.font, mono(mc.player.getBlockX() + "  " + mc.player.getBlockY() + "  " + mc.player.getBlockZ()), x, y + s + 4, alpha(BONE, in), true);
    }

    /** Compass ribbon: cardinal points and your marks, with distance. */
    static void compass(GuiGraphics g, Minecraft mc, float in) {
        int w = 200, cx = g.guiWidth() / 2, y = 6;
        float yaw = mc.player.getYRot();
        g.fill(cx - w / 2, y, cx + w / 2, y + 14, alpha(BG, in * 0.8f));
        g.fill(cx - w / 2, y + 14, cx + w / 2, y + 15, alpha(LINE, in));
        String[] names = {"S", "SO", "O", "NO", "N", "NE", "E", "SE"};
        for (int i = 0; i < 8; i++) {
            float rel = net.minecraft.util.Mth.wrapDegrees(i * 45 - yaw);
            if (Math.abs(rel) > 90) continue;
            int px = cx + Math.round(rel / 90f * (w / 2f - 8));
            Component lbl = vt(names[i]);
            g.drawString(mc.font, lbl, px - mc.font.width(lbl) / 2, y + 3, alpha(i == 4 ? RED : i % 2 == 0 ? TEXT : MUTED, in), false);
        }
        java.util.List<WorldMap.Mark> marks = WorldMap.usable(mc) ? WorldMap.marksHere() : new java.util.ArrayList<>();
        if (!WorldMap.usable(mc)) for (int i = 0; i < 3; i++)   // in the lobby the compass points at the three destinations
            marks.add(new WorldMap.Mark("", Lobby.PORTALS[i][0], Lobby.PORTALS[i][1], 0xFF000000 | CityPlan.RGB[i], PLACES[i][0]));
        WorldMap.Mark best = null; float bestRel = 12;
        for (WorldMap.Mark m : marks) {
            double dx0 = m.x() + 0.5 - mc.player.getX(), dz0 = m.z() + 0.5 - mc.player.getZ();
            float r0 = Math.abs(net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(dz0, dx0)) - 90 - yaw));
            if (r0 < bestRel) { bestRel = r0; best = m; }
        }
        for (WorldMap.Mark m : marks) {
            double dx = m.x() + 0.5 - mc.player.getX(), dz = m.z() + 0.5 - mc.player.getZ();
            float target = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
            float rel = net.minecraft.util.Mth.wrapDegrees(target - yaw);
            int px = cx + Math.round(Math.max(-90, Math.min(90, rel)) / 90f * (w / 2f - 8));
            g.fill(px - 2, y + 15, px + 3, y + 20, m.color());
            if (m == best) {
                Component dist = mono(m.name() + "  " + Math.round(Math.sqrt(dx * dx + dz * dz)) + "m");
                g.drawString(mc.font, dist, px - mc.font.width(dist) / 2, y + 22, m.color(), true);
            }
        }
        g.fill(cx, y, cx + 1, y + 14, alpha(YELLOW, in));
    }

    static final String[][] PLACES = {
        {"MUNDO", "Supervivencia con diamantes escasos"},
        {"PVP", "Arenas cerradas, muy pronto"},
        {"PARCELAS", "La ciudad: tu casa y tus vecinos"}};
    static final int[] PLACE_COLORS = {GREEN, RED, YELLOW};
    static int place = -1;
    static long placeAt;

    /** Names places without floating text: a card fades in when you approach a portal, and a title on arrival. */
    static void placeCard(GuiGraphics g, Minecraft mc, long now) {
        if (mc.level.dimension() != Lobby.WORLD) { place = -1; return; }
        int near = -1;
        for (int i = 0; i < 3; i++) {
            double dx = mc.player.getX() - Lobby.PORTALS[i][0], dz = mc.player.getZ() - Lobby.PORTALS[i][1];
            if (dx * dx + dz * dz < 12 * 12 && mc.player.getY() > Lobby.FLOOR - 2) near = i;
        }
        if (near != place) { place = near; placeAt = now; }
        if (place < 0) return;
        float a = easeOut((now - placeAt) / 350f);
        int y = g.guiHeight() - 92 - Math.round((1 - a) * 8);
        int accent = PLACE_COLORS[place];
        centered(g, mc, vt(PLACES[place][0]), y, 2.4f, alpha(accent, a));
        centered(g, mc, mono(PLACES[place][1]), y + 24, 1f, alpha(BONE, a));
        centered(g, mc, vt("ENTRÁ POR LA PUERTA"), y + 37, 1f, alpha(MUTED, a * (0.6f + 0.4f * (float) Math.sin(now / 300.0))));
    }

    static long introAt;
    static boolean introFull, doorSound;
    static Object lastDim;

    /** Black screen with RODSQUARE.NETWORK (only on joining), then subway doors slide open onto the station. */
    static void intro(GuiGraphics g, Minecraft mc, long now) {
        var d = mc.level.dimension();
        if (d != lastDim) { lastDim = d; if (d == Lobby.WORLD) { introAt = now; introFull = now - joinedAt < 3000; doorSound = false; } }
        if (d != Lobby.WORLD) return;
        long hold = introFull ? 2200 : 300, t = now - introAt;
        if (t > hold + 1100) return;
        int w = g.guiWidth(), h = g.guiHeight();
        float open = t < hold ? 0 : easeOut((t - hold) / 1000f);
        if (t >= hold && !doorSound) {
            doorSound = true;
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.PISTON_CONTRACT, 1.3f, 0.7f));
        }
        int half = w / 2, shift = Math.round(open * (half + 4));
        door(g, -shift, 0, half, h, false);
        door(g, half + shift, 0, w - half, h, true);
        if (introFull && t < hold + 150) {
            float a = Math.min(easeOut(t / 500f), 1 - easeOut((t - hold + 150) / 300f));
            centered(g, mc, vt("RODSQUARE.NETWORK" + ((now / 450) % 2 == 0 ? "_" : " ")), h / 2 - 12, 3f, alpha(TEXT, Math.max(0, a)));
            centered(g, mc, mono("Próxima estación: la tuya"), h / 2 + 18, 1f, alpha(MUTED, Math.max(0, a)));
        }
    }

    /** A subway door leaf: dark panel, tall window, rubber edge, yellow warning strip. */
    static void door(GuiGraphics g, int x, int y, int w, int h, boolean right) {
        if (x >= g.guiWidth() || x + w <= 0) return;
        g.fill(x, y, x + w, y + h, 0xFF0B0B0B);
        int wx = x + w / 4, ww = w / 2;
        g.fill(wx, y + h / 6, wx + ww, y + h / 2, 0xFF151A1F);
        g.renderOutline(wx, y + h / 6, ww, h / 3, 0xFF2E2E2E);
        int edge = right ? x : x + w - 4;
        g.fill(edge, y, edge + 4, y + h, 0xFF1C1C1C);
        g.fill(x, y + h - 10, x + w, y + h - 6, 0xFFFFD23F);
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
        int w = Math.max(mc.font.width(title), mc.font.width(body)) + 22, x = g.guiWidth() / 2 - w / 2, y = 40 - Math.round((1 - a) * 10);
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
        static void keys(RegisterKeyMappingsEvent e) { e.register(MENU); e.register(MAP); }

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
            while (MAP.consumeClick()) Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.MAPA));
            WorldMap.tick(Minecraft.getInstance());
        }

        /** Background music off: the server sets the mood with ambient sound only. */
        @SubscribeEvent
        static void music(PlaySoundEvent e) {
            if (e.getSound() != null && e.getSound().getSource() == SoundSource.MUSIC) e.setSound(null);
        }
    }
}
