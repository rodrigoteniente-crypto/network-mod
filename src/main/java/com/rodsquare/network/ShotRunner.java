package com.rodsquare.network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * CI only (env NETWORK_SHOTS): creates a world, waits for the lobby to build, walks a list of camera spots
 * and saves screenshots to run/screenshots, then quits. Lets every change be checked in-game without a person.
 */
@EventBusSubscriber(modid = "network", value = Dist.CLIENT)
public final class ShotRunner {
    static final boolean ON = System.getenv("NETWORK_SHOTS") != null;
    static int stage, wait;

    interface Act { void run(MinecraftServer s, ServerPlayer p); }
    record Shot(String name, int ticks, Act act) {}

    static void tp(ServerPlayer p, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, double x, double y, double z, float yaw, float pitch) {
        ServerLevel l = p.server.getLevel(dim);
        p.getAbilities().flying = true; p.onUpdateAbilities();
        p.teleportTo(l, x, y, z, yaw, pitch);
    }

    static final Shot[] SHOTS = {
        new Shot("1_intro", 130, (s, p) -> Lobby.intro(p)),
        new Shot("2_llegada", 340, (s, p) -> { }),
        new Shot("3_callejon", 120, (s, p) -> tp(p, Lobby.WORLD, 0.5, CityPlan.G + 1, CityPlan.OZ + 29.5, 180, 8)),
        new Shot("3b_puerta_mundo", 100, (s, p) -> tp(p, Lobby.WORLD, 2.5, CityPlan.G + 1, CityPlan.OZ + 26.5, 90, 0)),
        new Shot("3c_paredes", 100, (s, p) -> tp(p, Lobby.WORLD, 0.5, CityPlan.G + 1, CityPlan.OZ + 38.5, 120, -5)),
        new Shot("4_aerea", 160, (s, p) -> tp(p, Lobby.WORLD, 0.5, CityPlan.G + 34, CityPlan.OZ + 64.5, 180, 38)),
        new Shot("5_ciudad_parcelas", 200, (s, p) -> { Plots.handle(p, NetworkMod.GO_PLOT, ""); p.getAbilities().flying = true; p.onUpdateAbilities(); }),
        new Shot("5b_comprado", 120, (s, p) -> { tp(p, Plots.WORLD, Plots.lotX(1) + 8.5, Plots.GROUND + 1, Plots.lotZ(1) + 8.5, 180, 30); Plots.handle(p, NetworkMod.BUY_LOT, ""); }),
        new Shot("6_parcela_arriba", 100, (s, p) -> tp(p, Plots.WORLD, p.getX(), Plots.GROUND + 25, p.getZ() + 18, 180, 45)),
        new Shot("7_menu", 60, (s, p) -> Minecraft.getInstance().execute(() -> Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.INICIO)))),
    };

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        if (!ON) return;
        Minecraft mc = Minecraft.getInstance();
        if (stage == 0 && mc.level == null && mc.getOverlay() == null && mc.screen != null) {
            stage = 1;
            mc.options.renderDistance().set(10);
            LevelSettings ls = new LevelSettings("shots", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("shots", ls, new WorldOptions(6000L, false, false), WorldPresets::createNormalWorldDimensions, mc.screen);
            return;
        }
        MinecraftServer s = mc.getSingleplayerServer();
        if (stage < 1 || s == null || mc.player == null) return;
        if (stage == 1) {   // wait for the lobby build to finish, then a little more for chunks to render
            if (!Lobby.PENDING.isEmpty() || Lobby.of(s.getLevel(Lobby.WORLD)).built < Lobby.VERSION) { wait = 0; return; }
            if (++wait < 200) return;
            stage = 2; wait = 0; run(s, 0);
            return;
        }
        int i = stage - 2;
        if (i >= SHOTS.length) { mc.stop(); return; }
        if (++wait < SHOTS[i].ticks()) return;
        Screenshot.grab(mc.gameDirectory, SHOTS[i].name() + ".png", mc.getMainRenderTarget(), m -> { });
        stage++; wait = 0;
        if (i + 1 < SHOTS.length) run(s, i + 1);
    }

    static void run(MinecraftServer s, int i) {
        s.execute(() -> { ServerPlayer p = s.getPlayerList().getPlayers().get(0); SHOTS[i].act().run(s, p); });
    }
}
