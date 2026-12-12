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
    static final KeyMapping INSPECT = new KeyMapping("key.network.inspect", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.network");
    static final KeyMapping MENU = new KeyMapping("key.network.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, "key.categories.network");
    static final long TOAST_MS = 4200, FADE_MS = 650;

    // animation state (render thread only)
    static long joinedAt, toastAt;
    static double shownBalance, shownHand;

    static net.minecraft.network.chat.MutableComponent vt(String s) { return Component.literal(s).withStyle(st -> st.withFont(VT323)); }
    static net.minecraft.network.chat.MutableComponent mono(String s) { return Component.literal(s).withStyle(st -> st.withFont(MONO)); }
    static final ResourceLocation HUD = ResourceLocation.fromNamespaceAndPath("network", "hud");
    /** The HUD's letter (0.71, idea 1): Chakra Petch. */
    static net.minecraft.network.chat.MutableComponent hud(String s) { return Component.literal(s).withStyle(st -> st.withFont(HUD)); }

    /** M opens the city map in your room and in the city; the drawing map everywhere else. */
    static boolean cityMap() {
        var mc = Minecraft.getInstance();
        return mc.level != null && (mc.level.dimension() == Lobby.WORLD || mc.level.dimension() == Plots.WORLD);
    }

    /** First Person Model's switch, reached by name (the mod may not be there). */
    static Object fpCore() {
        try { return Class.forName("dev.tr7zw.firstperson.FirstPersonModelCore").getField("instance").get(null); } catch (Throwable t) { return null; }
    }
    static void fpSet(boolean on) {
        try { Object c = fpCore(); c.getClass().getMethod("setEnabled", boolean.class).invoke(c, on); } catch (Throwable ignored) { }
    }

    static String route(Minecraft mc) {
        var d = mc.level.dimension();
        return d == Lobby.WORLD ? "TU HABITACIÓN" : d == Plots.WORLD ? "LA CIUDAD" : "EL EXTERIOR";
    }

    /** What [E] does at the crosshair, or null to keep the normal inventory key. */
    static String prompt(Minecraft mc) {
        if (LobbyFx.edit && LobbyFx.target >= 0 && mc.screen == null && mc.level != null && mc.level.dimension() == Plots.WORLD) return "EDITAR CARTEL " + String.format("%02d", LobbyFx.target);
        if (!(mc.hitResult instanceof BlockHitResult hit) || mc.level == null || mc.player == null) return null;
        var st = mc.level.getBlockState(hit.getBlockPos());
        if (st.getBlock() instanceof StairBlock && !mc.player.isPassenger() && !st.is(net.minecraft.world.level.block.Blocks.POLISHED_BLACKSTONE_STAIRS)) return "SENTARSE";   // not the metro stairs
        if (st.getBlock() instanceof ComputerBlock) return mc.level.dimension() == Lobby.WORLD ? "USAR LA PC" : mc.level.dimension() == Plots.WORLD ? "VIAJAR AL EXTERIOR" : "USAR TERMINAL";
        if (st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock && mc.level.dimension() == Lobby.WORLD) return "SALIR A LA CIUDAD";
        return null;
    }

    static void hud(GuiGraphics g, Minecraft mc, float dt) {
        long now = Util.getMillis();
        BillEdit.hud(g, mc);
        RadioClient.hud(g, mc, now);
        float ap = appear(now) * uncovered(now);
        if (ap > 0) {
            g.setColor(1, 1, 1, ap);
            g.pose().pushPose();
            g.pose().translate(0, (1 - ap) * 8, 0);
            NHud.draw(g, mc, now);
            g.pose().popPose();
            g.setColor(1, 1, 1, 1);
        }
        NHud.spot(g, mc, now);
        String prompt = (wasRoom ? !roomLocked(now) : appear(now) >= 1) && uncovered(now) >= 1 ? prompt(mc) : null;
        if (prompt != null) {
            Component c = vt("[E] " + prompt);
            int tw = mc.font.width(c), cx = g.guiWidth() / 2 - tw / 2, cy = g.guiHeight() / 2 + 16;
            float pulse = 0.65f + 0.35f * (float) Math.sin(now / 260.0);
            box(g, cx - 7, cy - 5, tw + 14, 17, alpha(YELLOW, pulse));
            g.drawString(mc.font, c, cx, cy, YELLOW, false);
        }
        intro(g, mc, now);
        boolean room = inRoom(mc);
        if (room && !wasRoom) roomAt = now;
        wasRoom = room;
        if (roomLocked(now)) {   // waking up in the void: black, then the computer through cinema bars
            long rt = now - roomAt;
            int W = g.guiWidth(), H = g.guiHeight(), bar = Math.round(H * 0.1f * (1 - smooth((rt - ROOM_LOCK + 900) / 900f)));
            if (rt < 1800) g.fill(0, 0, W, H, alpha(0xFF050505, 1 - smooth(rt / 1800f)));
            g.fill(0, 0, W, bar, 0xFF050505);
            g.fill(0, H - bar, W, H, 0xFF050505);
        }
        pozoFall(g, mc, now);
        lifts(g, mc, now);
        arrival(g, mc, now);
        // (0.73: no words in the middle of the screen near the lift: asked)
        if (landedAt > 0 && now - landedAt < 2000) g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha(0xFF070707, 1 - easeOut((now - landedAt) / 2000f)));
        Suck.overlay(g, mc, now);
        Loading.draw(g, mc, now);
        long f = now - NetworkMod.fadeAt;
        if (f < FADE_MS) g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha(0xFF070707, 1 - easeOut(f / (float) FADE_MS)));
    }

    static void icon(GuiGraphics g, net.minecraft.world.item.Item item, int x, int y, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.renderItem(new net.minecraft.world.item.ItemStack(item), 0, 0);
        g.pose().popPose();
    }

    static int place = -1;
    static long placeAt;

    /** Names places without floating text: a card fades in near the pozo and the PVP doors. */
    static void placeCard(GuiGraphics g, Minecraft mc, long now) {
        int near = -1;
        if (mc.level.dimension() == Plots.WORLD && mc.player.getY() > CityPlan.G - 1 && appear(now) > 0.9f) {
            double x = mc.player.getX(), y = mc.player.getY(), z = mc.player.getZ();
            double dp = Math.hypot(x - CityPlan.CX - 0.5, z - CityPlan.CZ - 0.5);
            if (dp < 10) near = 0;
        }
        if (now < NetClient.liftLeaves) near = -1;   // the lift's countdown has the screen
        if (near != place) { place = near; placeAt = now; }
        if (place < 0) return;
        float a = easeOut((now - placeAt) / 350f);
        int y = g.guiHeight() - 92 - Math.round((1 - a) * 8);
        boolean away = NetClient.liftState >= 2 && now < NetClient.liftUntil;
        String[] t = place == 0 ? (away ? new String[]{"ASCENSOR EN VIAJE", "Se fue con gente: mirá cómo vuelve", "VUELVE EN " + Math.max(1, (NetClient.liftUntil - now + 999) / 1000) + " S"} : new String[]{"EL EXTERIOR", "El ascensor baja con todos los que estén adentro", "ENTRÁ Y USÁ LA PC"})
            : new String[]{"PVP", "Las arenas están cerradas, muy pronto", "TODAVÍA NO"};
        int accent = RED;
        centered(g, mc, hud(t[0]), y, 2.0f, alpha(accent, a));
        centered(g, mc, mono(t[1]), y + 24, 1f, alpha(BONE, a));
        centered(g, mc, vt(t[2]), y + 37, 1f, alpha(MUTED, a * (0.6f + 0.4f * (float) Math.sin(now / 300.0))));
    }

    /** Down the lift: dark, no HUD, no hand; a red throb, the wind and the metres going by. */
    static boolean falling, windSounded;
    static long pozoEndAt;

    static boolean inPozo(Minecraft mc) {
        return mc.level != null && mc.player != null && mc.level.dimension() == Plots.WORLD && Lobby.overPozo(mc.player.getX(), mc.player.getZ()) && mc.player.getY() < CityPlan.G - 0.3;
    }

    static void pozoFall(GuiGraphics g, Minecraft mc, long now) {
        boolean f = inPozo(mc) && !NetClient.entryOn;   // on the entry menu you wait down there, but what you see is the city from the air
        if (f && !falling) { windSounded = false; if (now - NetClient.pozoAt > 3000) NetClient.pozoAt = now; }
        if (!f && falling) pozoEndAt = now;
        falling = f;
        if (!f) return;
        if (!windSounded) { windSounded = true; mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.ELYTRA_FLYING, 0.6f, 0.5f)); }
        float t = (now - NetClient.pozoAt) / 1000f;
        int W = g.guiWidth(), H = g.guiHeight();
        g.fill(0, 0, W, H, alpha(0xFF020001, Math.min(0.2f, t / 2f)));   // a little dark: you see yourself going down the shaft
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 5);
        g.fillGradient(0, 0, W, H / 3, alpha(0xFF3A0008, 0.35f * pulse), 0);
        g.fillGradient(0, H - H / 3, W, H, 0, alpha(0xFF3A0008, 0.35f * pulse));
        if (mc.screen != null) return;
        if (NetClient.pozoMode == 2) {   // arriving: waiting in the dark for the cabin to come for you
            g.fill(0, 0, W, H, alpha(0xFF020001, 0.86f));
            centered(g, mc, vt("ESPERANDO EL ASCENSOR"), H / 2 - 12, Math.max(1.8f, W / 260f), alpha(TEXT, 0.7f + 0.3f * (float) Math.sin(now / 300.0)));
            centered(g, mc, mono("está en viaje · ya baja a buscarte"), H / 2 + 22, 1f, BONE);
            return;
        }
        // the depth counter and a ruler that runs with you
        double depth = Math.max(0, CityPlan.G - mc.player.getY());
        float sc = Math.max(2f, W / 190f), a = smooth(t / 0.8f);
        int x = Math.round(W * 0.66f), y = H / 2;
        for (int k = -6; k <= 6; k++) {
            float off = (float) ((depth % 5) / 5 - k) * 14 * sc / 3;
            int ty = Math.round(y + off), len = Math.floorMod((int) Math.floor(depth / 5) + k, 2) == 0 ? 10 : 5;
            g.fill(x - 8 - len, ty, x - 8, ty + 1, alpha(BONE, a * Math.max(0, 1 - Math.abs(off) / (H * 0.3f))));
        }
        g.fill(x - 8, y - Math.round(H * 0.3f), x - 7, y + Math.round(H * 0.3f), alpha(RED, a * 0.7f));
        g.pose().pushPose();
        g.pose().translate(x, y - 4 * sc, 0);
        g.pose().scale(sc, sc, 1);
        g.drawString(mc.font, vt("-" + Math.round(depth) + " M"), 0, 0, alpha(TEXT, a), false);
        g.pose().popPose();
        g.drawString(mc.font, mono(NetClient.pozoMode == 1 ? "LA CIUDAD  ·  SUBIENDO" : "EL EXTERIOR  ·  SALIENDO"), x, y - Math.round(4 * sc) - 12, alpha(BONE, a), false);
    }

    /** Arriving in the city: black, then the street through cinema bars and its name, the HUD comes back after. */
    static void arrival(GuiGraphics g, Minecraft mc, long now) {
        long t = now - NetClient.arriveAt;
        if (NetClient.arriveAt == 0 || t > 4800) return;
        int W = g.guiWidth(), H = g.guiHeight();
        if (t < 1500) {   // out of the lift: the dark opens, red bands still running down
            float a0 = 1 - smooth(t / 1500f);
            g.fill(0, 0, W, H, alpha(0xFF050505, a0));
            if (!NetClient.arriveKind.equals("home")) for (int i = 0; i < 6; i++) { float y = ((t / 1000f * 1.1f + i / 6f) % 1f) * H; g.fill(0, Math.round(y), W, Math.round(y) + Math.max(1, H / 90), alpha(RED, 0.3f * a0)); }
        }
        float bars = smooth(t / 600f) * (1 - smooth((t - 4000) / 800f));
        int bar = Math.round(H * 0.1f * bars);
        g.fill(0, 0, W, bar, 0xFF050505);
        g.fill(0, H - bar, W, H, 0xFF050505);
        String kind = NetClient.arriveKind;
        String big = kind.equals("home") ? "TU CASA" : kind.equals("back") ? "DE VUELTA" : "LA CIUDAD";
        String small = kind.equals("home") ? "guardá lo que trajiste: parado acá, GUARDAR" : kind.equals("back") ? "elegí tu casa en el mapa [M] para guardar lo que traés" : "";   // (0.73.3: no line under LA CIUDAD: asked)
        float a = smooth((t - 900) / 700f) * (1 - smooth((t - 3600) / 700f));
        if (a <= 0) return;
        if (t > 900 && !arriveSounded) { arriveSounded = true; mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, 0.55f, 0.5f)); }
        float sc = Math.max(2.5f, W / 150f);
        centered(g, mc, vt(big), Math.round(H * 0.62f - (1 - a) * 6), sc, alpha(TEXT, a));
        centered(g, mc, mono(small), Math.round(H * 0.62f + 10 * sc), 1f, alpha(BONE, a));
        int lw = Math.round(60 * a), ly = Math.round(H * 0.62f + 10 * sc) + 14;
        g.fill(W / 2 - lw, ly, W / 2 + lw, ly + 1, alpha(RED, a));
    }

    static boolean arriveSounded;

    static boolean rising(long now) {
        var mc = Minecraft.getInstance();
        return NetClient.riseAt > 0 && now - NetClient.riseAt < 25000 && mc.player != null && mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD && mc.player.getY() < NetClient.riseTo - 0.1;
    }

    /** The lift's countdown at the top, the room's lift going up, and riding up out of the bottom of EL POZO. */
    static boolean cine;
    static net.minecraft.client.CameraType cineBefore;
    static net.minecraft.client.resources.sounds.SoundInstance drone;

    static void lifts(GuiGraphics g, Minecraft mc, long now) {
        int W = g.guiWidth(), H = g.guiHeight();
        boolean ride = falling || rising(now);   // seen from outside, like a film (going down the view is held, see turn())
        if (ride && mc.player != null) mc.player.setXRot(8);   // level, a little down
        if (ride && !cine) { cineBefore = mc.options.getCameraType(); mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK); }
        if (!ride && cine) mc.options.setCameraType(cineBefore == null ? net.minecraft.client.CameraType.FIRST_PERSON : cineBefore);
        cine = ride;
        if (ride) { int bar = Math.round(H * 0.11f); g.fill(0, 0, W, bar, 0xFF050505); g.fill(0, H - bar, W, H, 0xFF050505); }
        if (inShaft && drone == null) {   // the intro's air: a low, empty hum and a far wind
            drone = net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.AMBIENT_SOUL_SAND_VALLEY_LOOP.value(), 0.5f, 1f);
            mc.getSoundManager().play(drone);
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.ELYTRA_FLYING, 0.4f, 0.35f));
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.AMBIENT_CAVE.value(), 0.5f, 0.8f));
        }
        if (!inShaft && drone != null) { mc.getSoundManager().stop(drone); drone = null; }
        if (now < NetClient.liftLeaves && mc.screen == null) {
            int left = (int) Math.ceil((NetClient.liftLeaves - now) / 1000.0);
            float sc = Math.max(3f, W / 110f);
            centered(g, mc, vt(Integer.toString(left)), Math.round(H * 0.16f), sc, alpha(TEXT, 0.9f));
            centered(g, mc, mono("EL ASCENSOR BAJA · QUEDATE ADENTRO"), Math.round(H * 0.16f + 10 * sc), 1f, BONE);
        }
        long u = now - NetClient.liftUpAt;
        if (NetClient.liftUpAt > 0 && u < 3200) {   // going up to the city: everything red, you in the middle, light running down past you
            float in = smooth(u / 400f);
            g.fill(0, 0, W, H, alpha(0xFF14000A, in));
            g.fillGradient(0, 0, W, H, alpha(0xFFB00018, 0.55f * in), alpha(0xFF300008, 0.55f * in));
            for (int i = 0; i < 8; i++) {
                float y = ((u / 1000f * 1.1f + i / 8f) % 1f) * H;
                g.fill(0, Math.round(y), W, Math.round(y) + Math.max(2, H / 60), alpha(Ui.RED, 0.35f * in));
            }
            int ah = Math.round(H * 0.5f), ay = Math.round(H * 0.25f - (float) Math.sin(u / 180.0) * 2);
            if (mc.player != null && in > 0.5f) net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventoryFollowsMouse(g, W / 2 - ah / 2, ay, W / 2 + ah / 2, ay + ah, Math.round(ah * 0.42f), 0.0625f, W / 2f, ay - 40, mc.player);
            g.fill(W / 2 - ah / 3, ay + ah, W / 2 + ah / 3, ay + ah + 2, alpha(TEXT, in));
            centered(g, mc, vt("SUBIENDO A LA CIUDAD"), ay + ah + 12, Math.max(1.6f, W / 320f), alpha(TEXT, in));
            if (u > 2700) g.fill(0, 0, W, H, alpha(0xFF050505, smooth((u - 2700) / 500f)));
        }
        {
        long u2 = now - NetClient.liftDownAt;
        if (NetClient.liftDownAt > 0 && u2 < 3200) {   // back from the pozo by its terminal: the same lift, going down
            float in = smooth(u2 / 400f);
            g.fill(0, 0, W, H, alpha(0xFF14000A, in));
            g.fillGradient(0, 0, W, H, alpha(0xFFB00018, 0.55f * in), alpha(0xFF300008, 0.55f * in));
            for (int i = 0; i < 8; i++) {
                float y = (1 - (u2 / 1000f * 1.1f + i / 8f) % 1f) * H;
                g.fill(0, Math.round(y), W, Math.round(y) + Math.max(2, H / 60), alpha(Ui.RED, 0.35f * in));
            }
            int ah = Math.round(H * 0.5f), ay = Math.round(H * 0.25f - (float) Math.sin(u2 / 180.0) * 2);
            if (mc.player != null && in > 0.5f) net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventoryFollowsMouse(g, W / 2 - ah / 2, ay, W / 2 + ah / 2, ay + ah, Math.round(ah * 0.42f), 0.0625f, W / 2f, ay - 40, mc.player);
            g.fill(W / 2 - ah / 3, ay + ah, W / 2 + ah / 3, ay + ah + 2, alpha(TEXT, in));
            centered(g, mc, vt("VIAJANDO · VOLVÉS A NETWORK"), ay + ah + 12, Math.max(1.6f, W / 320f), alpha(TEXT, in));
            if (u2 > 2700) g.fill(0, 0, W, H, alpha(0xFF050505, smooth((u2 - 2700) / 500f)));
        }
        }
        if (rising(now)) {   // coming up from the bottom of the world
            float t = (now - NetClient.riseAt) / 1000f, a = smooth(t / 0.8f);
            g.fillGradient(0, 0, W, H / 3, alpha(0xFF050505, 0.6f), 0);
            g.fillGradient(0, H - H / 3, W, H, 0, alpha(0xFF050505, 0.6f));
            double y = mc.player.getY();
            float sc = Math.max(2f, W / 190f);
            int x = Math.round(W * 0.66f), cy = H / 2;
            for (int k = -6; k <= 6; k++) {
                float off = (float) (k - (y % 5) / 5) * 14 * sc / 3;
                int ty = Math.round(cy + off), len = Math.floorMod((int) Math.floor(y / 5) - k, 2) == 0 ? 10 : 5;
                g.fill(x - 8 - len, ty, x - 8, ty + 1, alpha(BONE, a * Math.max(0, 1 - Math.abs(off) / (H * 0.3f))));
            }
            g.fill(x - 8, cy - Math.round(H * 0.3f), x - 7, cy + Math.round(H * 0.3f), alpha(RED, a * 0.7f));
            g.pose().pushPose();
            g.pose().translate(x, cy - 4 * sc, 0);
            g.pose().scale(sc, sc, 1);
            g.drawString(mc.font, vt("Y " + Math.round(y)), 0, 0, alpha(TEXT, a), false);
            g.pose().popPose();
            g.drawString(mc.font, mono("EL EXTERIOR  ·  SUBIENDO"), x, cy - Math.round(4 * sc) - 12, alpha(BONE, a), false);
        }
    }

    static long introAt;
    static boolean introFull, doorSound;
    static Object lastDim;

    static final ResourceLocation LOGO = ResourceLocation.fromNamespaceAndPath("network", "textures/logo.png");
    static long shaftAt, landedAt;

    /** 0 → 1: how much of the HUD and hand is shown after landing (smooth). */
    static float appear(long now) {
        if (inShaft || falling || wasRoom || NetClient.entryOn || rising(Util.getMillis()) || NetClient.liftUpAt > 0 && Util.getMillis() - NetClient.liftUpAt < 3200) return 0;   // your room has no HUD at all: it shows up when you step out
        float f = 1;
        if (landedAt > 0) f = Math.min(f, smooth((now - landedAt - 1600) / 1100f));
        if (NetClient.arriveAt > 0) f = Math.min(f, smooth((now - NetClient.arriveAt - 4300) / 900f));
        if (pozoEndAt > 0) f = Math.min(f, smooth((now - pozoEndAt - 300) / 700f));
        return f;
    }
    static boolean inShaft;

    /** A menu of ours is up (the ESC list, the notebook): the HUD and your hand step aside, and come back when it shuts. */
    static long coverAt;
    static float uncovered(long now) {
        var s = Minecraft.getInstance().screen;
        if (s instanceof DeckScreen d && d.mode() != DeckScreen.FLAT && !(d instanceof MapScreen)) {   // the notebook: the HUD leaves at its own pace (NHud.slide), it is not cut off
            float u = 1 - smooth(NHud.slide);
            coverAt = now - (long) (u * 260);
            return u < 0.01f ? 0 : u;
        }
        if (s instanceof DeckScreen || s instanceof MenuScreen) { coverAt = now; return 0; }
        return smooth((now - coverAt) / 260f);
    }

    /** Your room: nothing on screen. The first seconds the camera is held on the computer; then you walk. */
    static final int ROOM_LOCK = 4200;
    static boolean wasRoom;
    static long roomAt;
    static boolean inRoom(Minecraft mc) { return mc.level != null && mc.player != null && mc.level.dimension() == Lobby.WORLD && !inShaft && Math.abs(mc.player.getZ() - (Rooms.Z + 6)) < 40; }
    static boolean roomLocked(long now) { return wasRoom && now - roomAt < ROOM_LOCK; }
    /** A cinematic is playing: the tutorial waits. */
    static boolean busy(long now) {
        return inShaft || falling || NetClient.entryOn || Suck.active() || roomLocked(now) || landedAt > 0 && now - landedAt < 2600 || NetClient.arriveAt > 0 && now - NetClient.arriveAt < 5200 || !wasRoom && appear(now) < 1;
    }

    /** Joining: you fall down the shaft; the screen opens from black and the logo fades in from 0 to 100%. */
    static void intro(GuiGraphics g, Minecraft mc, long now) {
        var d = mc.level.dimension();
        if (d != lastDim) { boolean first = lastDim == null; lastDim = d; NHud.dimension(); if (!first || d != Lobby.WORLD) Loading.auto(mc, now); }
        boolean shaft = d == Lobby.WORLD && Math.abs(mc.player.getX() - CityPlan.FIELD_X) < 70 && Math.abs(mc.player.getZ() - CityPlan.FIELD_Z - 50) < 90;   // the intro field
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
    }

    static boolean revealSounded;

    static float smooth(float x) { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }

    static void centered(GuiGraphics g, Minecraft mc, Component c, int y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(g.guiWidth() / 2f, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(mc.font, c, -mc.font.width(c) / 2, 0, color, false);
        g.pose().popPose();
    }

    @EventBusSubscriber(modid = "network", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Mod {
        @SubscribeEvent
        static void keys(RegisterKeyMappingsEvent e) { e.register(MENU); e.register(MAP); e.register(INSPECT); }

        @SubscribeEvent
        static void effects(net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent e) {
            e.register(ResourceLocation.fromNamespaceAndPath("network", "night"), new NightEffects());
            e.register(ResourceLocation.fromNamespaceAndPath("network", "city"), new NightEffects.City());
        }

        /** A repeated shell or keyboard (a paper underneath): drawn as in the shop, the little notebook or the keys going, not as paper (0.72.1). */
        @SubscribeEvent
        static void decorations(net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent e) {
            e.register(net.minecraft.world.item.Items.PAPER, (g, font, st, x, y) -> StickerScreen.unlockIcon(g, st, x, y));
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
        /** (0.74) A name with a look of its own (NameStyle): drawn by us, letter by letter, in place of the game's. */
        @SubscribeEvent
        static void nameTag(net.neoforged.neoforge.client.event.RenderNameTagEvent e) {
            if (!(e.getEntity() instanceof net.minecraft.world.entity.player.Player p)) return;
            int st = StickerFx.NAMESTYLE.getOrDefault(p.getUUID(), 0);
            if (st <= 0) return;
            Minecraft mc = Minecraft.getInstance();
            e.setCanRender(net.neoforged.neoforge.common.util.TriState.FALSE);
            boolean sneaky = p.isDiscrete();
            if (!Minecraft.renderNames() || p == mc.getCameraEntity() && !Laptop.gui || mc.player == null || p.isInvisibleTo(mc.player) || p.isVehicle() || mc.getEntityRenderDispatcher().distanceToSqr(p) > (sneaky ? 32 * 32 : 64 * 64)) return;
            if (Laptop.gui) return;   // (your figure in the notebook: no name over it)
            net.minecraft.world.phys.Vec3 at = p.getAttachments().getNullable(net.minecraft.world.entity.EntityAttachment.NAME_TAG, 0, p.getViewYRot(e.getPartialTick()));
            if (at == null) return;
            String name = e.getContent().getString();
            var font = mc.font;
            var ps = e.getPoseStack();
            ps.pushPose();
            ps.translate(at.x, at.y + 0.5, at.z);
            ps.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            ps.scale(0.025f, -0.025f, 0.025f);
            var m = ps.last().pose();
            long now = Util.getMillis();
            float hp = Math.max(0, Math.min(1, p.getHealth() / Math.max(1, p.getMaxHealth()))), beat = Math.max(0, Math.min(1, RadioClient.level));
            float x0 = -font.width(name) / 2f;
            int bg = (int) (mc.options.getBackgroundOpacity(0.25f) * 255) << 24, light = e.getPackedLight();
            font.drawInBatch(name, x0, 0, 0x20FFFFFF, false, m, e.getMultiBufferSource(), sneaky ? net.minecraft.client.gui.Font.DisplayMode.NORMAL : net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH, bg, light);   // its plate (and the name faint through walls, as the game does)
            if (!sneaky) {
                int n = name.length(), dp = NameStyle.depth(st);
                float x = x0;
                for (int i = 0; i < n; i++) {
                    String ch = name.substring(i, i + 1);
                    int col = NameStyle.color(st, i, n, now, hp, beat);
                    float y = -NameStyle.lift(st, i, now, beat);
                    for (int d2 = dp; d2 >= 1; d2--) { ps.pushPose(); ps.translate(d2 * 0.55f, d2 * 0.55f, d2 * 0.02f); font.drawInBatch(ch, x, y, NameStyle.behind(st, col), false, ps.last().pose(), e.getMultiBufferSource(), net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, light); ps.popPose(); }
                    font.drawInBatch(ch, x, y, col, false, m, e.getMultiBufferSource(), net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, light);
                    x += font.width(ch);
                }
            }
            ps.popPose();
        }

        /** Someone with a radio on: its station's picture beside their name (or a little speaker, if the station has none). */
        @SubscribeEvent
        static void radioTag(net.neoforged.neoforge.client.event.RenderNameTagEvent e) {
            if (!(e.getEntity() instanceof net.minecraft.world.entity.player.Player p) || p.isInvisible() || Laptop.gui || p == Minecraft.getInstance().player) return;   // (on your own figure in the notebook it flew up over the tabs)
            String id = RadioClient.OTHERS.get(p.getUUID());
            if (id == null || id.isEmpty()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && p.distanceToSqr(mc.player) > 48 * 48) return;
            ResourceLocation[] lg = RadioClient.LOGOS.get(id);
            var ps = e.getPoseStack();
            ps.pushPose();
            net.minecraft.world.phys.Vec3 at = p.getAttachments().getNullable(net.minecraft.world.entity.EntityAttachment.NAME_TAG, 0, p.getViewYRot(e.getPartialTick()));
            if (at == null) at = new net.minecraft.world.phys.Vec3(0, p.getBbHeight(), 0);
            ps.translate(at.x, at.y + 0.5, at.z);
            ps.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            ps.scale(0.025f, -0.025f, 0.025f);
            float x0 = -5, x1 = 5, y0 = -12, y1 = -2;   // just over the name, in the middle
            var pose = ps.last().pose();
            if (lg != null) {
                var vc = e.getMultiBufferSource().getBuffer(net.minecraft.client.renderer.RenderType.text(lg[0]));
                int light = 0xF000F0;
                vc.addVertex(pose, x0, y0, 0).setColor(-1).setUv(0, 0).setLight(light);
                vc.addVertex(pose, x0, y1, 0).setColor(-1).setUv(0, 1).setLight(light);
                vc.addVertex(pose, x1, y1, 0).setColor(-1).setUv(1, 1).setLight(light);
                vc.addVertex(pose, x1, y0, 0).setColor(-1).setUv(1, 0).setLight(light);
                vc.addVertex(pose, x1, y0, 0).setColor(-1).setUv(1, 0).setLight(light);   // and wound the other way: from behind too
                vc.addVertex(pose, x1, y1, 0).setColor(-1).setUv(1, 1).setLight(light);
                vc.addVertex(pose, x0, y1, 0).setColor(-1).setUv(0, 1).setLight(light);
                vc.addVertex(pose, x0, y0, 0).setColor(-1).setUv(0, 0).setLight(light);
            } else mc.font.drawInBatch("♫", x0 + 1, 0, 0xFFFF1F3D, false, pose, e.getMultiBufferSource(), net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH, 0x40000000, 0xF000F0);
            ps.popPose();
        }

        @SubscribeEvent
        static void logout(ClientPlayerNetworkEvent.LoggingOut e) { RadioClient.stop(); RadioClient.teardownSoon = true; WorldMap.saveCity(); WorldMap.cityLoaded = false; }

        static boolean nbSent, acSent;

        /** The voice chat comes with its own keys on N and M (turn it all off, mute the microphone): those are the notebook and the map here.
         *  Once per game, any key of another mod's on N or M is left free (its own menu, V, still has it all). */
        static void freeKeys(Minecraft mc) {
            try {
                java.nio.file.Path done = mc.gameDirectory.toPath().resolve("config/network-keys");
                if (java.nio.file.Files.exists(done)) return;
                boolean changed = false;
                for (KeyMapping k : mc.options.keyMappings) {
                    if (k == MAP || k == MENU || k.getName().startsWith("key.network")) continue;
                    int code = k.getKey().getValue();
                    if (k.getKey().getType() == InputConstants.Type.KEYSYM && (code == GLFW.GLFW_KEY_N || code == GLFW.GLFW_KEY_M) && !java.util.Set.of("key.categories.movement", "key.categories.gameplay", "key.categories.inventory", "key.categories.creative", "key.categories.multiplayer", "key.categories.ui", "key.categories.misc").contains(k.getCategory())) { k.setKey(InputConstants.UNKNOWN); changed = true; }
                }
                if (changed) { KeyMapping.resetMapping(); mc.options.save(); }
                java.nio.file.Files.createDirectories(done.getParent());
                java.nio.file.Files.writeString(done, "");
            } catch (Exception ignored) { }
        }
        static int nbTicks;

        /** Whoever has the notebook open holds it: on the left arm, raised; the Laptop layer puts it there. */
        @SubscribeEvent
        static void holding(net.neoforged.neoforge.client.event.RenderPlayerEvent.Pre e) {
            if (NetClient.entryOn && e.getEntity() == Minecraft.getInstance().player && !Laptop.gui) { e.setCanceled(true); return; }   // on the entry menu the camera is over the city: your own body is not part of that picture
            if (!Laptop.holds(e.getEntity())) return;
            var m = e.getRenderer().getModel();
            m.leftArmPose = net.minecraft.client.model.HumanoidModel.ArmPose.BLOCK;   // the left arm comes up under it (the pose of a raised shield); the right keeps what it held
        }

        @SubscribeEvent
        static void login(ClientPlayerNetworkEvent.LoggingIn e) {
            nbSent = false; acSent = false; nbTicks = 0; Laptop.OPEN.clear();
            joinedAt = Util.getMillis();
            RadioClient.stop();   // the radio does not come along from the last session
            RadioClient.OTHERS.clear();
            fpSet(Settings.body);
            NetworkMod.toasts.clear();
            toastAt = 0;
            NHud.toastAt = 0;
        }

        /** [E] interacts with terminals and seats instead of opening the inventory. */
        @SubscribeEvent
        static void pre(ClientTickEvent.Pre e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) Plots.wallsPre(mc.player);   // (0.73.3) closed lots: held off before the step
            if (mc.player != null && (inShaft || NetClient.entryOn || falling)) while (mc.options.keyInventory.consumeClick()) { }   // nothing to open during the intro
            if (mc.player != null && mc.screen == null && prompt(mc) != null && mc.options.keyInventory.consumeClick()) {
                if (LobbyFx.edit && LobbyFx.target >= 0 && mc.level.dimension() == Plots.WORLD) mc.setScreen(new BillboardScreen(LobbyFx.target));   // the admin editing a screen
                else PacketDistributor.sendToServer(new NetworkMod.Action(NetworkMod.INTERACT, ""));
            } else if (mc.player != null) PlotHolo.input(mc);
        }

        /** The first time you stand in the city the tutorial opens by itself, once the arrival has played. */
        static void firstCity(Minecraft mc) {
            long now = Util.getMillis();
            if (mc.level == null || mc.screen != null || mc.level.dimension() != Plots.WORLD || NetClient.entryOn || TutorialScreen.seen(0)) return;
            if (NetClient.arriveAt == 0 || now - NetClient.arriveAt < 5600 || busy(now)) return;
            try { java.nio.file.Files.writeString(TutorialScreen.file(0), "ok"); } catch (Exception ignored) { }
            mc.setScreen(new TutorialScreen());
        }

        @SubscribeEvent
        static void tick(ClientTickEvent.Post e) {
            while (MENU.consumeClick()) if (!busy(Util.getMillis())) notebook();   // not during the intro or the ride down
            while (INSPECT.consumeClick()) FirstPerson.inspectAt = Util.getMillis();   // [R]: look over what you hold
            while (MAP.consumeClick()) Minecraft.getInstance().setScreen(cityMap() ? new CityMapScreen() : new MapScreen());
            EntryCam.tick(Minecraft.getInstance());
            RadioMaker.pump();   // the owner's songs on their way up
            if (Minecraft.getInstance().player != null) Plots.wallsTick(Minecraft.getInstance().player);   // closed lots: a wall
            Minecraft.getInstance().options.pauseOnLostFocus = false;   // (alt-tab: the game stays as it was, no ESC menu)
            firstCity(Minecraft.getInstance());
            WorldMap.tick(Minecraft.getInstance());
            BillEdit.tick(Minecraft.getInstance());
            RadioClient.tick(Minecraft.getInstance());
            if (!Radios.offClient()) RadioSpeakers.tick(Minecraft.getInstance());
            TvRay.tick(Minecraft.getInstance());
            // the others see you holding the notebook: the server is told when it opens and shuts (not on every change of page)
            Minecraft nmc = Minecraft.getInstance();
            boolean nb = nmc.player != null && nmc.screen instanceof DeckScreen ds && ds.mode() != DeckScreen.FLAT;
            if (!acSent && nmc.getConnection() != null && nmc.player != null) {   // once, on coming in: what this game runs (see AntiCheat)
                acSent = true;
                freeKeys(nmc);
                NetClient.send("acHello", java.util.Map.of("m", net.neoforged.fml.ModList.get().getMods().stream().map(m -> m.getModId() + "@" + m.getVersion()).collect(java.util.stream.Collectors.joining(",")), "p", String.join(",", nmc.getResourcePackRepository().getSelectedIds())));
            }
            if (nb == nbSent) nbTicks = 0;
            else if (++nbTicks > 3) { nbSent = nb; nbTicks = 0; if (nmc.getConnection() != null) NetClient.send("nb", java.util.Map.of("on", nb ? 1 : 0)); }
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
            if (n.equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.HOTBAR))   // (0.72.1: the game's own crosshair again)
                 { e.setCanceled(true); return; }
            float ap = appear(Util.getMillis()) * uncovered(Util.getMillis());
            if (ap <= 0) { e.setCanceled(true); return; }
            if (ap < 1) e.getGuiGraphics().setColor(1, 1, 1, ap);
            if (n.getPath().equals("tab_list") && RadioClient.cardShown(Util.getMillis())) {   // (0.73) the players' list under the radio's card, not behind it
                e.getGuiGraphics().pose().pushPose();
                e.getGuiGraphics().pose().translate(0, 50, 0);
                swung = true;
            }
            if (SWING.contains(n.getPath())) {
                int k = n.getPath().equals("player_health") || n.getPath().equals("armor_level") ? 1 : n.getPath().equals("food_level") || n.getPath().equals("air_level") || n.getPath().equals("vehicle_health") ? 2 : n.getPath().startsWith("experience") ? 3 : 0;
                e.getGuiGraphics().pose().pushPose();
                e.getGuiGraphics().pose().translate(FirstPerson.hudX(k), FirstPerson.hudY(k) - NHud.LIFT - (k == 2 ? 2 : 0) + Ui.smooth(NHud.slide) * 90, 0);   // higher up; and down out of sight while the notebook is open
                swung = true;
            }
        }

        /** The vanilla layers that move with you (ours moves its own bar). */
        static final java.util.Set<String> SWING = java.util.Set.of("player_health", "armor_level", "food_level", "air_level", "vehicle_health", "experience_bar", "experience_level", "selected_item_name");
        static boolean swung;

        @SubscribeEvent
        static void layerPost(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Post e) {
            e.getGuiGraphics().setColor(1, 1, 1, 1);
            if (swung && !e.getName().getNamespace().equals("network") && (SWING.contains(e.getName().getPath()) || e.getName().getPath().equals("tab_list"))) { e.getGuiGraphics().pose().popPose(); swung = false; }
        }

        /** The hand slides up into view after landing; hidden during the intro. */
        @SubscribeEvent
        static void arm(net.neoforged.neoforge.client.event.RenderArmEvent e) {   // (0.73.3) with a shirt on, your hand wears its sleeve
            if (Uniform.arm(e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), e.getPlayer(), e.getArm() == net.minecraft.world.entity.HumanoidArm.RIGHT)) e.setCanceled(true);
        }
        @SubscribeEvent
        static void hand(net.neoforged.neoforge.client.event.RenderHandEvent e) {
            float ap = appear(Util.getMillis()) * uncovered(Util.getMillis());
            if (ap <= 0 || Suck.active()) { e.setCanceled(true); return; }
            e.getPoseStack().translate((e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND ? -0.2f : 0.2f) * ap, -(1 - ap) * 0.6f, 0);   // the held item sits nearer the middle of the view
            FirstPerson.hand(e);
        }

        /** The camera looks straight down the shaft and can't be moved while you fall; down the pozo it tips into the dark. */
        @SubscribeEvent
        static void camera(net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles e) {
            if (inShaft) {   // gliding backwards over the field, a little crooked; when PRESENTA leaves the view tips up into the dark
                float up = smooth((Util.getMillis() - shaftAt - 5200) / 1500f);
                e.setYaw(0); e.setPitch(10 - 98 * up); e.setRoll(7 * (1 - up));
                return;
            }
            if (roomLocked(Util.getMillis())) { e.setYaw(180); e.setPitch(3); e.setRoll(0); return; }
            Suck.camera(e);
            TunnelScreen.camera(e);
            FirstPerson.camera(e);
        }

        /** In your room and in the city the view is always 55°: it eases in when you arrive and out when you go down. */
        static float fovMix;
        static long fovAt;

        @SubscribeEvent
        static void fov(net.neoforged.neoforge.client.event.ViewportEvent.ComputeFov e) {
            var mc = Minecraft.getInstance();
            if (e.usedConfiguredFov() && mc.level != null) {
                long now = Util.getMillis();
                float dt = fovAt == 0 ? 0 : Math.min(0.1f, (now - fovAt) / 1000f);
                fovAt = now;
                boolean lobby = mc.level.dimension() == Lobby.WORLD || mc.level.dimension() == Plots.WORLD;
                fovMix += ((lobby ? 1 : 0) - fovMix) * (1 - (float) Math.exp(-4 * dt));
                if (fovMix > 0.001f) e.setFOV(e.getFOV() + (55 - e.getFOV()) * fovMix);
                if (roomLocked(now)) e.setFOV(e.getFOV() - 16 * (1 - smooth((now - roomAt) / (float) ROOM_LOCK)));   // pulls back from the computer
            }
            Suck.fov(e);
            TunnelScreen.fov(e);
            FirstPerson.fov(e);
            if (e.usedConfiguredFov()) e.setFOV(e.getFOV() * DeckScreen.fovFactor());   // your PC in front of you: the world behind closes in
            if (e.usedConfiguredFov()) lastFov = e.getFOV();   // what the world is really drawn with, for things we project on the HUD
        }

        static double lastFov = 70;

        /** No walking for a moment after landing: the city comes in first. */
        @SubscribeEvent
        static void input(net.neoforged.neoforge.client.event.MovementInputUpdateEvent e) {
            long now = Util.getMillis();
            if (roomLocked(now)) { e.getEntity().setYRot(180); e.getEntity().setXRot(3); }   // so the view does not jump when it lets go
            if (inShaft || landedAt > 0 && now - landedAt < 2600 || Suck.active() || NetClient.arriveAt > 0 && now - NetClient.arriveAt < 1500 || falling || roomLocked(now) || rising(now) || NetClient.liftUpAt > 0 && now - NetClient.liftUpAt < 3200) {
                var in = e.getInput();
                in.forwardImpulse = 0; in.leftImpulse = 0; in.jumping = false; in.shiftKeyDown = false;
                in.up = in.down = in.left = in.right = false;
            } else DeckScreen.walk(e.getInput());
        }

        /** Going down in the lift the view is held: the mouse does not turn you. */
        @SubscribeEvent
        static void turn(net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent e) {
            if (falling || rising(Util.getMillis())) e.setMouseSensitivity(-1.0 / 3.0);   // in the lift the view is held: looking up or down showed through its walls
        }

        /** Nothing to point at or break while a cinematic plays (the intro field, the room waking up, the lifts). */
        @SubscribeEvent
        static void outline(net.neoforged.neoforge.client.event.RenderHighlightEvent.Block e) {
            if (inShaft || falling || roomLocked(Util.getMillis()) || Suck.active()) e.setCanceled(true);
        }
        @SubscribeEvent
        static void clicks(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered e) {
            long now = Util.getMillis();
            if (inShaft || falling || roomLocked(now) || rising(now) || Suck.active()) { e.setCanceled(true); e.setSwingHand(false); return; }
        }

        /** What players say goes to the screens that show the chat. */
        @SubscribeEvent
        static void chatLine(net.neoforged.neoforge.client.event.ClientChatReceivedEvent e) {
            String raw = e.getMessage().getString();
            int cut = raw.startsWith("<") ? raw.indexOf("> ") : -1;
            if (cut > 1) NetClient.say(raw.substring(1, cut), raw.substring(cut + 2));
        }

        /** The intro field has no end: the dark swallows it thirty blocks out. */
        @SubscribeEvent
        static void fogRange(net.neoforged.neoforge.client.event.ViewportEvent.RenderFog e) {
            if (!inShaft) return;
            e.setNearPlaneDistance(3); e.setFarPlaneDistance(30);
            e.setCanceled(true);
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
            // the voice chat's own setup screen must not cut an arrival or show up in the room: it opens later with its key
            var ns = e.getNewScreen();
            if (ns instanceof net.minecraft.client.gui.screens.PauseScreen && Minecraft.getInstance().level != null && (inShaft || roomLocked(Util.getMillis()))) { e.setCanceled(true); return; }   // no pause until the computer can be used
            if (ns instanceof net.minecraft.client.gui.screens.PauseScreen ps && ps.showsPauseMenu() && Minecraft.getInstance().level != null) {   // ESC is our menu; CONFIGURACIÓN asks for Minecraft's own
                if (MenuScreen.vanilla) MenuScreen.vanilla = false; else { e.setNewScreen(MenuScreen.open(MenuScreen.INICIO)); return; }
            }
            if (ns != null && ns.getClass().getName().startsWith("de.maxhenkel.voicechat") && ns.getClass().getSimpleName().contains("Onboarding") && (wasRoom || busy(Util.getMillis()))) { e.setCanceled(true); return; }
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
if (t.contains("network_owner")) e.getToolTip().add(1, vt("CRAFTEADO POR " + t.getString("network_owner").toUpperCase()).withColor(0xD8C8A8));
            int n = StickerScreen.count(e.getItemStack());
            if (n > 0 && !e.getToolTip().isEmpty()) {   // a thing with stickers: its name in the colour of its best one, and how many
                int col = StickerScreen.tint(e.getItemStack()) & 0xFFFFFF;
                e.getToolTip().set(0, e.getToolTip().get(0).copy().withStyle(s -> s.withColor(col)));
                e.getToolTip().add(1, net.minecraft.network.chat.Component.literal(n + (n == 1 ? " sticker" : " stickers")).withColor(0xC9C9C4));
            }
        }

        /** Inventories and chests in the NETWORK look: dark panel, square slots, a red bar on top. */
        @SubscribeEvent
        static void plain(net.neoforged.neoforge.client.event.ScreenEvent.BackgroundRendered e) {
            if (Minecraft.getInstance().level == null && !(e.getScreen() instanceof TitleScreen2)) e.getGuiGraphics().fill(0, 0, e.getScreen().width, e.getScreen().height, 0xFF070707);   // options before entering: black, not the game's landscape
        }

        @SubscribeEvent
        static void containerBg(net.neoforged.neoforge.client.event.ContainerScreenEvent.Render.Background e) {
            var s = e.getContainerScreen();
            if (!(s instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen)) return;   // inventory and crafting use the recoloured textures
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
        }

        /** Over the crafting window: the table's stickers in its empty corners; and the recipe book's red in your colour. */
        @SubscribeEvent
        static void craftDecor(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post e) {
            if (!(e.getScreen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> s)) return;
            GuiGraphics g = e.getGuiGraphics();
            for (var w : s.children()) if (w instanceof net.minecraft.client.gui.components.ImageButton b && b.getWidth() == 20 && b.getHeight() == 18 && b.visible) {   // the recipe book's button
                int c = Ui.RED;
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                g.setColor((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, 1);
                g.blit(ResourceLocation.fromNamespaceAndPath("network", b.isHoveredOrFocused() ? "textures/gui/book_mask_hi.png" : "textures/gui/book_mask.png"), b.getX(), b.getY(), 0, 0, 20, 18, 20, 18);
                g.setColor(1, 1, 1, 1);
            }
            if (!(s instanceof net.minecraft.client.gui.screens.inventory.CraftingScreen) || NetClient.CRAFT_ST.isEmpty()) return;
            int x = s.getGuiLeft(), y = s.getGuiTop();
            int[][] spots = {{150, 4}, {92, 60}, {150, 60}, {74, 20}, {92, 2}};   // (as marked: right top, under the arrow, right bottom, before the arrow, over it)
            for (int i = 0; i < Math.min(spots.length, NetClient.CRAFT_ST.size()); i++) {
                Object[] st = NetClient.CRAFT_ST.get(i);
                g.pose().pushPose();
                g.pose().translate(x + spots[i][0] + 9, y + spots[i][1] + 9, 200);
                g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((Float) st[2]));
                StickerScreen.thumb(g, (String) st[0], -9, -9, 18);
                g.pose().popPose();
            }
        }

        /** Labels redrawn light on the dark panel. */
        @SubscribeEvent
        static void containerFg(net.neoforged.neoforge.client.event.ContainerScreenEvent.Render.Foreground e) {
            var s = e.getContainerScreen();
            GuiGraphics g = e.getGuiGraphics();
            var font = Minecraft.getInstance().font;
            if (s instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen) {
                g.fill(96, 6, 170, 17, 0xFF141414);
                g.drawString(font, vt("FABRICAR"), 97, 8, SOFT, false);
            } else if (s instanceof net.minecraft.client.gui.screens.inventory.CraftingScreen) {
                g.fill(28, 4, 100, 15, 0xFF141414);
                g.drawString(font, vt("MESA DE CRAFTEO"), 29, 6, TEXT, false);
                g.fill(7, 70, 80, 81, 0xFF141414);
                g.drawString(font, vt("INVENTARIO"), 8, 72, SOFT, false);
            } else if (s instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen) {
                int h = s.getYSize();
                g.fill(7, 4, s.getXSize() - 7 - (ChestSkin.button == s ? 82 : 0), 15, 0xFF101010);   // (PERSONALIZAR sits at its right)
                g.drawString(font, vt(s.getTitle().getString().toUpperCase()), 8, 6, TEXT, false);
                g.fill(7, h - 96, s.getXSize() - 7, h - 85, 0xFF101010);
                g.drawString(font, vt("TU INVENTARIO"), 8, h - 94, SOFT, false);
            }
        }

        /** Your PC, reachable from the inventory: a little notebook next to the recipe book. */
        static net.minecraft.client.gui.components.Button pcButton;

        static net.minecraft.client.gui.components.Button sgButton, flatButton;


        /** Spatial GUI's settings, reached by name: the mod may not be there, or be another version. */
        static Object spatialHolder;   // 1.7.x keeps its settings in AutoConfig (Cloth); newer ones in a class of their own
        static Object spatial() {
            try {
                Class<?> cfg = Class.forName("org.tastytrash.spatialGUI.client.SpatialGUIConfig");
                spatialHolder = Class.forName("me.shedaniel.autoconfig.AutoConfig").getMethod("getConfigHolder", Class.class).invoke(null, cfg);
                return Class.forName("me.shedaniel.autoconfig.ConfigHolder").getMethod("getConfig").invoke(spatialHolder);
            } catch (Throwable t) { spatialHolder = null; }
            try { return Class.forName("org.tastytrash.spatialGUI.config.SpatialGUIConfig").getMethod("get").invoke(null); } catch (Throwable t) { return null; }
        }
        /** Once: the inventory in the air a little further from you than the mod's own distance, so more of the world is seen round it. */
        static void spatialTune() {
            if (Settings.sgTuned) return;
            try {
                Object cfg = spatial();
                if (cfg == null) return;
                cfg.getClass().getField("firstPersonScreenDistance").setDouble(cfg, 1.65);
                spatialSet(spatialOn());   // (saves)
            } catch (Throwable ignored) { }
            Settings.sgTuned = true; Settings.save();
        }
        static boolean spatialOn() {
            try { Object c = spatial(); return c.getClass().getField("enabled").getBoolean(c); } catch (Throwable t) { return false; }
        }
        static void spatialSet(boolean on) {
            try {
                Object c = spatial();
                c.getClass().getField("enabled").setBoolean(c, on);
                try {   // kept for next time
                    if (spatialHolder != null) Class.forName("me.shedaniel.autoconfig.ConfigHolder").getMethod("save").invoke(spatialHolder);
                    else { Object h = c.getClass().getField("HANDLER").get(null); h.getClass().getMethod("save").invoke(h); }
                } catch (Throwable ignored) { }
            } catch (Throwable ignored) { }
        }

        @SubscribeEvent
        static void inventoryButton(net.neoforged.neoforge.client.event.ScreenEvent.Init.Post e) {
            if (e.getScreen() instanceof net.minecraft.client.gui.screens.ConnectScreen) for (var l : e.getListenersList()) if (l instanceof net.minecraft.client.gui.components.Button b) b.setMessage(vt("CANCELAR"));
            if (!(e.getScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen inv)) return;
            pcButton = new net.minecraft.client.gui.components.Button.Builder(Component.empty(), b -> { Minecraft.getInstance().player.closeContainer(); notebook(); }).bounds(inv.getGuiLeft() + 126, inv.height / 2 - 22, 20, 18)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(vt("TU PC  [N]"))).build();
            e.addListener(pcButton);
            spatialTune();
            if (spatial() != null) {   // Spatial GUI: the inventory in the air (3D) or flat (2D), two buttons by FABRICAR
                sgButton = new net.minecraft.client.gui.components.Button.Builder(Component.empty(), b -> { if (!spatialOn()) { spatialSet(true); Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(Minecraft.getInstance().player)); } })
                    .bounds(inv.getGuiLeft() + 141, inv.getGuiTop() + 5, 14, 13).tooltip(net.minecraft.client.gui.components.Tooltip.create(vt("INVENTARIO EN 3D"))).build();
                flatButton = new net.minecraft.client.gui.components.Button.Builder(Component.empty(), b -> { if (spatialOn()) { spatialSet(false); Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(Minecraft.getInstance().player)); } })
                    .bounds(inv.getGuiLeft() + 157, inv.getGuiTop() + 5, 14, 13).tooltip(net.minecraft.client.gui.components.Tooltip.create(vt("INVENTARIO EN 2D"))).build();
                e.addListener(sgButton); e.addListener(flatButton);
            } else sgButton = flatButton = null;
        }

        /** It follows the inventory when the recipe book slides it, and is drawn our way: dark, a white notebook on it. */
        @SubscribeEvent
        static void inventoryButtonDraw(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post e) {
            if (!(e.getScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen inv) || pcButton == null) return;
            pcButton.setPosition(inv.getGuiLeft() + 126, inv.height / 2 - 22);
            GuiGraphics g = e.getGuiGraphics();
            int x = pcButton.getX(), y = pcButton.getY();
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.fill(x, y, x + 20, y + 18, pcButton.isHovered() ? Ui.RED : 0xFF141414);
            g.renderOutline(x, y, 20, 18, pcButton.isHovered() ? 0xFFF4F4F2 : 0xFF2E2E2E);
            Ui.bitmap(g, Ui.PC, x + 4, y + 3, 1, 0xFFF4F4F2);
            if (sgButton != null && flatButton != null) {   // a little person alone (3D); a little person in a frame (2D); the one in use is lit
                boolean on3 = spatialOn();
                for (var b : new net.minecraft.client.gui.components.Button[]{sgButton, flatButton}) {
                    boolean is3 = b == sgButton, lit = is3 == on3;
                    b.setPosition(inv.getGuiLeft() + (is3 ? 141 : 157), inv.getGuiTop() + 5);
                    int bx = b.getX(), by = b.getY(), col = lit ? 0xFF070707 : 0xFFF4F4F2;
                    g.fill(bx, by, bx + 14, by + 13, lit ? 0xFFF4F4F2 : b.isHovered() ? Ui.RED : 0xFF141414);
                    g.renderOutline(bx, by, 14, 13, 0xFF2E2E2E);
                    g.fill(bx + 6, by + 3, bx + 8, by + 5, col);                       // head
                    g.fill(bx + 5, by + 6, bx + 9, by + 9, col);                       // body
                    g.fill(bx + 5, by + 9, bx + 6, by + 11, col); g.fill(bx + 8, by + 9, bx + 9, by + 11, col);   // legs
                    if (!is3) g.renderOutline(bx + 2, by + 1, 10, 11, col);
                }
            }
            g.pose().popPose();
        }

        /** Your room is yours: nobody else is drawn in the lobby dimension. */
        @SubscribeEvent
        static void others(net.neoforged.neoforge.client.event.RenderPlayerEvent.Pre e) {
            var mc = Minecraft.getInstance();
            if (mc.level != null && mc.level.dimension() == Lobby.WORLD && e.getEntity() != mc.player) e.setCanceled(true);
        }

        /** N: your PC wherever you are. */
        static void notebook() { NetClient.send("roomPc", null); }

        static void quitToRoom() {
            var mc = Minecraft.getInstance();
            boolean pozo = mc.level != null && Loot.inPozo(mc.level);
            mc.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(ok -> { if (ok) NetClient.send("quitToRoom", null); mc.setScreen(null); },
                vt("RENDIRSE"), mono(pozo ? "Estás en EL EXTERIOR: vas a morir y todo lo que llevás queda tirado ahí. Volvés a tu habitación." : "Volvés a tu habitación y perdés todo lo que llevás SIN GUARDAR.")));
        }

        static void pauseGo(String id) {
            var mc = Minecraft.getInstance();
            boolean pozo = mc.level != null && Loot.inPozo(mc.level);
            switch (id) {
                case "menu" -> notebook();
                case "room" -> quitToRoom();
                default -> mc.setScreen(new TutorialScreen(pozo ? 1 : 0));
            }
        }

        @SubscribeEvent
        static void music(PlaySoundEvent e) {
            if (e.getSound() != null && e.getSound().getSource() == SoundSource.MUSIC) e.setSound(null);
        }
    }
}
