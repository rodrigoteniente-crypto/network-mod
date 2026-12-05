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

    static net.minecraft.network.chat.MutableComponent vt(String s) { return Component.literal(s).withStyle(st -> st.withFont(VT323)); }
    static net.minecraft.network.chat.MutableComponent mono(String s) { return Component.literal(s).withStyle(st -> st.withFont(MONO)); }

    static String route(Minecraft mc) {
        var d = mc.level.dimension();
        return d == Lobby.WORLD ? "LOBBY // CIUDAD" : d == Plots.WORLD ? "PARCELAS" : "EL POZO";
    }

    /** What [E] does at the crosshair, or null to keep the normal inventory key. */
    static String prompt(Minecraft mc) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || mc.level == null || mc.player == null) return null;
        var st = mc.level.getBlockState(hit.getBlockPos());
        if (st.getBlock() instanceof StairBlock && !mc.player.isPassenger()) return "SENTARSE";
        if (st.getBlock() instanceof ComputerBlock) return "USAR TERMINAL";
        return null;
    }

    static void hud(GuiGraphics g, Minecraft mc, float dt) {
        long now = Util.getMillis();
        float ap = appear(now);
        if (ap > 0) {
            g.setColor(1, 1, 1, ap);
            g.pose().pushPose();
            g.pose().translate(0, (1 - ap) * 8, 0);
            NHud.draw(g, mc, now);
            g.pose().popPose();
            g.setColor(1, 1, 1, 1);
        }
        String prompt = prompt(mc);
        if (prompt != null) {
            Component c = vt("[E] " + prompt);
            int tw = mc.font.width(c), cx = g.guiWidth() / 2 - tw / 2, cy = g.guiHeight() / 2 + 16;
            float pulse = 0.65f + 0.35f * (float) Math.sin(now / 260.0);
            box(g, cx - 7, cy - 5, tw + 14, 17, alpha(YELLOW, pulse));
            g.drawString(mc.font, c, cx, cy, YELLOW, false);
        }
        intro(g, mc, now);
        if (landedAt > 0 && now - landedAt < 2000) g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha(0xFF070707, 1 - easeOut((now - landedAt) / 2000f)));
        Suck.overlay(g, mc, now);
        Loading.draw(g, mc, now);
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
        {"EL POZO", "Bajá, explorá y volvé con el botín"},
        {"PVP", "Arenas cerradas, muy pronto"},
        {"PARCELAS", "La ciudad: tu casa y tus vecinos"}};
    static final int[] PLACE_COLORS = {BONE, RED, YELLOW};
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
        centered(g, mc, vt(place == 0 ? "TIRATE AL POZO" : "ENTRÁ POR LA PUERTA"), y + 37, 1f, alpha(MUTED, a * (0.6f + 0.4f * (float) Math.sin(now / 300.0))));
    }

    static long introAt;
    static boolean introFull, doorSound;
    static Object lastDim;

    static final ResourceLocation LOGO = ResourceLocation.fromNamespaceAndPath("network", "textures/logo.png");
    static long shaftAt, landedAt;

    /** 0 → 1: how much of the HUD and hand is shown after landing (smooth). */
    static float appear(long now) {
        if (inShaft) return 0;
        if (landedAt == 0) return 1;
        float f = (now - landedAt - 1600) / 1100f;
        return f <= 0 ? 0 : f >= 1 ? 1 : f * f * (3 - 2 * f);
    }
    static boolean inShaft;

    /** Joining: you fall down the shaft; the screen opens from black and the logo fades in from 0 to 100%. */
    static void intro(GuiGraphics g, Minecraft mc, long now) {
        var d = mc.level.dimension();
        if (d != lastDim) { boolean first = lastDim == null; lastDim = d; NHud.dimension(); if (!first || d != Lobby.WORLD) Loading.auto(mc, now); }
        boolean shaft = d == Lobby.WORLD && Math.abs(mc.player.getX() - CityPlan.SHAFT_X) < 6 && Math.abs(mc.player.getZ() - CityPlan.SHAFT_Z) < 6 && mc.player.getY() > CityPlan.SHAFT_BOTTOM;
        if (shaft && !inShaft) shaftAt = now;
        if (!shaft && inShaft) landedAt = now;
        inShaft = shaft;
        if (!shaft) return;
        long t = now - shaftAt;
        int W = g.guiWidth(), H = g.guiHeight();
        if (t < 1800) g.fill(0, 0, W, H, alpha(0xFF070707, 1 - easeOut(t / 1800f)));
        // cinematic bars and a dark vignette while falling
        int bar = Math.round(H * 0.09f * easeOut(t / 900f));
        g.fill(0, 0, W, bar, 0xFF070707);
        g.fill(0, H - bar, W, H, 0xFF070707);
        g.fillGradient(0, bar, W, bar + H / 5, 0x99070707, 0);
        g.fillGradient(0, H - bar - H / 5, W, H - bar, 0, 0x99070707);
        // first RODSQUARE.ONLINE PRESENTA: (fades in, opens up, fades out), then NETWORK lands
        float pIn = smooth((t - 1500) / 1500f), pOut = 1 - smooth((t - 5000) / 1000f);
        float sc = Math.max(1f, W / 260f);
        Brand.presenta(g, W / 2f, H / 2f - 6 * sc - (1 - pOut) * 10, sc, pIn * pOut, (1 - pOut) * 3 + pIn * 0.5f);
        if (t > 6400 && !revealSounded) { revealSounded = true; mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, 0.6f, 0.7f)); }
        if (t < 6400) revealSounded = false;
        float n = smooth((t - 6400) / 1600f);
        float lw = W * 0.56f * (1.06f - 0.06f * easeOut((t - 6400) / 1800f));
        Brand.network(g, W / 2f, H / 2f - lw * Brand.NH / Brand.NW / 2, lw, n, Math.max(0, 1 - (t - 6400) / 900f));
        if (n > 0.05f) {   // the three colours settle under the word
            int[] three = {BONE, RED, YELLOW};
            float by = H / 2f + lw * Brand.NH / Brand.NW / 2 + 8;
            for (int i = 0; i < 3; i++) g.fill(W / 2 - 25 + i * 18, Math.round(by), W / 2 - 25 + i * 18 + 14, Math.round(by) + 3, alpha(three[i], n));
        }
    }

    static boolean revealSounded;

    static float smooth(float x) { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }

    /** A subway door leaf (unused since the shaft intro): dark panel, tall window, rubber edge, yellow warning strip. */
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
        static void effects(net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent e) {
            e.register(ResourceLocation.fromNamespaceAndPath("network", "night"), new NightEffects());
        }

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
            NHud.toastAt = 0;
        }

        /** [E] interacts with terminals and seats instead of opening the inventory. */
        @SubscribeEvent
        static void pre(ClientTickEvent.Pre e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.screen == null && prompt(mc) != null && mc.options.keyInventory.consumeClick())
                PacketDistributor.sendToServer(new NetworkMod.Action(NetworkMod.INTERACT, ""));
            else if (mc.player != null) PlotHolo.input(mc);
        }

        @SubscribeEvent
        static void tick(ClientTickEvent.Post e) {
            while (MENU.consumeClick()) Minecraft.getInstance().setScreen(new MenuScreen());
            while (MAP.consumeClick()) Minecraft.getInstance().setScreen(new MapScreen());
            WorldMap.tick(Minecraft.getInstance());
            MapData.tick();
            Suck.tick(Minecraft.getInstance());
            Minecraft.getInstance().getToasts().clear();   // vanilla advancement/recipe toasts covered our HUD
        }

        /** Background music off: the server sets the mood with ambient sound only. */
        /** Our crosshair and hotbar replace the vanilla ones; during the intro nothing but our layer draws; after it everything fades in. */
        @SubscribeEvent
        static void layer(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre e) {
            var n = e.getName();
            if (n.getNamespace().equals("network")) return;
            if (n.equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CROSSHAIR) || n.equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.HOTBAR)) { e.setCanceled(true); return; }
            float ap = appear(Util.getMillis());
            if (ap <= 0) { e.setCanceled(true); return; }
            if (ap < 1) e.getGuiGraphics().setColor(1, 1, 1, ap);
        }

        @SubscribeEvent
        static void layerPost(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Post e) { e.getGuiGraphics().setColor(1, 1, 1, 1); }

        /** The hand slides up into view after landing; hidden during the intro. */
        @SubscribeEvent
        static void hand(net.neoforged.neoforge.client.event.RenderHandEvent e) {
            float ap = appear(Util.getMillis());
            if (ap <= 0 || Suck.active()) { e.setCanceled(true); return; }
            e.getPoseStack().translate(0, -(1 - ap) * 0.6f, 0);
            FirstPerson.hand(e);
        }

        /** The camera looks straight down the shaft and can't be moved while you fall. */
        @SubscribeEvent
        static void camera(net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles e) {
            if (inShaft) { e.setYaw(0); e.setPitch(90); e.setRoll(0); return; }
            Suck.camera(e);
            TunnelScreen.camera(e);
            FirstPerson.camera(e);
        }

        @SubscribeEvent
        static void fov(net.neoforged.neoforge.client.event.ViewportEvent.ComputeFov e) {
            Suck.fov(e);
            TunnelScreen.fov(e);
            FirstPerson.fov(e);
        }

        /** No walking for a moment after landing: the city comes in first. */
        @SubscribeEvent
        static void input(net.neoforged.neoforge.client.event.MovementInputUpdateEvent e) {
            if (inShaft || landedAt > 0 && Util.getMillis() - landedAt < 2600 || Suck.active()) {
                var in = e.getInput();
                in.forwardImpulse = 0; in.leftImpulse = 0; in.jumping = false; in.shiftKeyDown = false;
                in.up = in.down = in.left = in.right = false;
            }
        }

        /** Lobby night is pitch black behind the city. */
        @SubscribeEvent
        static void fog(net.neoforged.neoforge.client.event.ViewportEvent.ComputeFogColor e) {
            var mc = Minecraft.getInstance();
            if (mc.level != null && mc.level.dimension() == Lobby.WORLD) { e.setRed(0); e.setGreen(0); e.setBlue(0); }
        }

        @SubscribeEvent
        static void commands(net.neoforged.neoforge.client.event.RegisterClientCommandsEvent e) {
            e.getDispatcher().register(net.minecraft.commands.Commands.literal("tutorial").then(net.minecraft.commands.Commands.literal("saltar").executes(ctx -> { NHud.skip(); return 1; })));
        }

        @SubscribeEvent
        static void death(net.neoforged.neoforge.client.event.ScreenEvent.Opening e) {
            if (e.getNewScreen() instanceof net.minecraft.client.gui.screens.DeathScreen) e.setNewScreen(new TunnelScreen());
            if (e.getNewScreen() instanceof net.minecraft.client.gui.screens.TitleScreen && !(e.getCurrentScreen() instanceof TitleScreen2)) e.setNewScreen(new TitleScreen2());
        }

        /** Vanilla's waits (connecting, terrain, world generation) wear the NETWORK loading screen. */
        @SubscribeEvent
        static void loadingOverlay(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post e) {
            var s = e.getScreen();
            if (s instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen || s instanceof net.minecraft.client.gui.screens.LevelLoadingScreen
                || s instanceof net.minecraft.client.gui.screens.ConnectScreen || s instanceof net.minecraft.client.gui.screens.ProgressScreen
                || s instanceof net.minecraft.client.gui.screens.GenericMessageScreen) Loading.overlay(e.getGuiGraphics(), s, e.getMouseX(), e.getMouseY(), e.getPartialTick());
        }

        /** Loot state on every item: what you can lose and what is yours for good. */
        @SubscribeEvent
        static void tooltip(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent e) {
            var cd = e.getItemStack().get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if (cd == null) return;
            var t = cd.copyTag();
            if (t.contains(Loot.RISK)) e.getToolTip().add(1, vt("■ EN RIESGO · se pierde si morís sin asegurarlo").withColor(RED));
            else if (t.contains(Loot.SAFE)) e.getToolTip().add(1, vt("■ ASEGURADO · vuelve con vos si morís").withColor(BONE));
        }

        /** Inventories and chests in the NETWORK look: dark panel, square slots, a red bar on top. */
        @SubscribeEvent
        static void containerBg(net.neoforged.neoforge.client.event.ContainerScreenEvent.Render.Background e) {
            var s = e.getContainerScreen();
            if (!(s instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen || s instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen)) return;
            GuiGraphics g = e.getGuiGraphics();
            int x = s.getGuiLeft(), y = s.getGuiTop(), w = s.getXSize(), h = s.getYSize();
            g.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xF7101010);
            g.renderOutline(x - 2, y - 2, w + 4, h + 4, LINE);
            g.fill(x - 2, y - 2, x + w + 2, y, RED);
            for (var sl : s.getMenu().slots) {
                int sx = x + sl.x - 1, sy = y + sl.y - 1;
                g.fill(sx, sy, sx + 18, sy + 18, 0xFF070707);
                g.renderOutline(sx, sy, 18, 18, 0xFF2E2E2E);
            }
            if (s instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen) {
                Minecraft mc = Minecraft.getInstance();
                g.fill(x + 26, y + 8, x + 75, y + 78, 0xFF070707);
                g.renderOutline(x + 26, y + 8, 49, 70, LINE);
                if (mc.player != null) net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventoryFollowsMouse(g, x + 26, y + 8, x + 75, y + 78, 30, 0.0625f, e.getMouseX(), e.getMouseY(), mc.player);
                g.drawString(mc.font, vt("→"), x + 136, y + 30, MUTED, false);
            }
        }

        /** Labels redrawn light on the dark panel. */
        @SubscribeEvent
        static void containerFg(net.neoforged.neoforge.client.event.ContainerScreenEvent.Render.Foreground e) {
            var s = e.getContainerScreen();
            GuiGraphics g = e.getGuiGraphics();
            var font = Minecraft.getInstance().font;
            if (s instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen) {
                g.fill(96, 6, 170, 17, 0xFF101010);
                g.drawString(font, vt("FABRICAR 2×2"), 97, 8, SOFT, false);
            } else if (s instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen) {
                int h = s.getYSize();
                g.fill(7, 4, s.getXSize() - 7, 15, 0xFF101010);
                g.drawString(font, vt(s.getTitle().getString().toUpperCase()), 8, 6, TEXT, false);
                g.fill(7, h - 96, s.getXSize() - 7, h - 85, 0xFF101010);
                g.drawString(font, vt("TU INVENTARIO"), 8, h - 94, SOFT, false);
            }
        }

        /** The N menu, reachable from the inventory. */
        @SubscribeEvent
        static void inventoryButton(net.neoforged.neoforge.client.event.ScreenEvent.Init.Post e) {
            if (e.getScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen inv) {
                e.addListener(new Ui.NButton(inv.width / 2 - 40, inv.height / 2 - 83 - 20, 80, 16, vt("MENÚ  [N]"), b -> Minecraft.getInstance().setScreen(new MenuScreen()), false).accent(RED));
            }
        }

        @SubscribeEvent
        static void music(PlaySoundEvent e) {
            if (e.getSound() != null && e.getSound().getSource() == SoundSource.MUSIC) e.setSound(null);
        }
    }
}
