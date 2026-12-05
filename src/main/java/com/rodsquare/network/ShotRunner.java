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
        new Shot("1_intro", 70, (s, p) -> Lobby.intro(p)),
        new Shot("1b_intro_network", 110, (s, p) -> { }),
        new Shot("2_llegada", 290, (s, p) -> { }),
        new Shot("3_callejon", 120, (s, p) -> tp(p, Lobby.WORLD, 0.5, CityPlan.G + 1, CityPlan.OZ + 29.5, 180, 8)),
        new Shot("3b_puerta_pvp", 100, (s, p) -> tp(p, Lobby.WORLD, 2.5, CityPlan.G + 1, CityPlan.OZ + 26.5, 90, 0)),
        new Shot("3c_paredes", 100, (s, p) -> tp(p, Lobby.WORLD, 0.5, CityPlan.G + 1, CityPlan.OZ + 38.5, 120, -5)),
        new Shot("4b_skyline", 120, (s, p) -> tp(p, Lobby.WORLD, 0.5, Lobby.FLOOR + 30, Lobby.OZ + 57.5, 180, 4)),
        new Shot("4_aerea", 160, (s, p) -> tp(p, Lobby.WORLD, 0.5, CityPlan.G + 34, CityPlan.OZ + 64.5, 180, 38)),
        new Shot("5_ciudad_parcelas", 200, (s, p) -> {
            try { java.nio.file.Files.writeString(TutorialScreen.file(), "ok"); } catch (Exception ignored) { }   // the tutorial gets its own shot
            Plots.handle(p, NetworkMod.GO_PLOT, ""); p.getAbilities().flying = true; p.onUpdateAbilities(); }),
        new Shot("5a_casa_en_venta", 120, (s, p) -> { tp(p, Plots.WORLD, Plots.lotX(0) + 7.5, Plots.GROUND + 1, Plots.lotZ(0) + 14.5, 180, 8); p.getAbilities().flying = false; p.onUpdateAbilities(); }),
        new Shot("5b_comprado", 120, (s, p) -> { tp(p, Plots.WORLD, Plots.lotX(1) + 8.5, Plots.GROUND + 1, Plots.lotZ(1) + 8.5, 180, 30); Plots.handle(p, NetworkMod.BUY_LOT, ""); }),
        new Shot("5c_vecino_mudado", 140, (s, p) -> {
            // self-check of the relocation: a fake neighbour with a chest holding a diamond, then we buy their lot
            ServerLevel l = s.getLevel(Plots.WORLD);
            Plots d = Plots.get(s);
            java.util.UUID fake = java.util.UUID.nameUUIDFromBytes("vecino".getBytes());
            long k = Plots.key(2, 1);
            d.ensureBuilt(l, k);
            d.lots.put(k, fake); d.homes.put(fake, k);
            net.minecraft.core.BlockPos c = new net.minecraft.core.BlockPos(Plots.lotX(2) + 8, Plots.GROUND + 1, Plots.lotZ(1) + 8);
            l.setBlock(c, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
            if (l.getBlockEntity(c) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity ch) ch.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 7));
            for (int y = 1; y <= 4; y++) l.setBlock(c.offset(2, y - 1, 2), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState(), 3);
            tp(p, Plots.WORLD, Plots.lotX(2) + 3.5, Plots.GROUND + 1, Plots.lotZ(1) + 3.5, 180, 30);
            Plots.handle(p, NetworkMod.BUY_LOT, "");
            long to = d.homes.get(fake);
            net.minecraft.core.BlockPos nc = new net.minecraft.core.BlockPos(Plots.lotX(Plots.ki(to)) + 8, Plots.GROUND + 1, Plots.lotZ(Plots.kj(to)) + 8);
            boolean ok = to != k && l.getBlockEntity(nc) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity ch2 && ch2.getItem(0).getCount() == 7
                && l.getBlockState(c).isAir() && p.getUUID().equals(d.lots.get(k));
            NetworkMod.LOG.info("RELOCATE_CHECK " + (ok ? "OK" : "FAIL") + " to=" + Plots.ki(to) + "," + Plots.kj(to));
            tp(p, Plots.WORLD, Plots.lotX(2) + 8, Plots.GROUND + 30, Plots.lotZ(1) + 30, 180, 50);
        }),
        new Shot("5d_casa_crece", 26, (s, p) -> { tp(p, Plots.WORLD, Plots.lotX(1) + 8.5, Plots.GROUND + 1, Plots.lotZ(1) + 13.5, 180, 20); p.getAbilities().flying = false; p.onUpdateAbilities(); Plots.levelUp(p); }),
        new Shot("5e_casa_grande", 60, (s, p) -> { }),
        new Shot("6_parcela_arriba", 100, (s, p) -> tp(p, Plots.WORLD, p.getX(), Plots.GROUND + 25, p.getZ() + 18, 180, 45)),
        new Shot("6b_casas", 160, (s, p) -> tp(p, Plots.WORLD, Plots.lotX(0) + 30, Plots.GROUND + 34, Plots.lotZ(0) - 26, 200, 42)),
        new Shot("6c_mercado", 120, (s, p) -> tp(p, Plots.WORLD, Plots.lotX(PlotTown.MARKET_BI * Plots.PER) + 32, Plots.GROUND + 14, Plots.lotZ(PlotTown.MARKET_BJ * Plots.PER) + 72, 180, 25)),
        new Shot("7_menu", 60, (s, p) -> client(() -> Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.INICIO)))),
        new Shot("8_menu_pozo", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.POZO)))),
        new Shot("8b_menu_parcelas", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.PARCELAS)))),
        new Shot("9_mapa_editor", 80, (s, p) -> client(ShotRunner::mapDemo)),
        new Shot("10_amigos", 40, (s, p) -> client(() -> {
            NetClient.social = com.google.gson.JsonParser.parseString("{\"friends\":[{\"uuid\":\"6f2a3a6e-1b7b-4c1e-9d3e-2c4b8f1a0001\",\"name\":\"rodsquare\",\"online\":true,\"dim\":\"network:parcelas\",\"x\":40,\"z\":-3990},"
                + "{\"uuid\":\"6f2a3a6e-1b7b-4c1e-9d3e-2c4b8f1a0002\",\"name\":\"vecina\",\"online\":false}],\"requests\":[{\"uuid\":\"6f2a3a6e-1b7b-4c1e-9d3e-2c4b8f1a0003\",\"name\":\"nuevo\"}],\"invites\":[]}").getAsJsonObject();
            MapData.track(NetClient.social);
            Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.AMIGOS));
        })),
        new Shot("11_clan", 60, (s, p) -> { Social.msg(p, "clanCreate", com.google.gson.JsonParser.parseString("{\"name\":\"LOS DEL POZO\",\"color\":1}").getAsJsonObject()); client(() -> Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.CLAN))); }),
        new Shot("11b_admin", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.ADMIN)))),
        new Shot("12_fabricar", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.inventory.CraftingScreen(
            new net.minecraft.world.inventory.CraftingMenu(0, Minecraft.getInstance().player.getInventory()), Minecraft.getInstance().player.getInventory(), net.minecraft.network.chat.Component.literal("Crafting"))))),
        new Shot("13_tutorial", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new TutorialScreen()))),
        new Shot("14_spawns", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new SpawnScreen(com.google.gson.JsonParser.parseString(
            "[{\"key\":0,\"num\":0,\"x\":0,\"z\":0},{\"key\":5,\"num\":4821,\"x\":210,\"z\":-140,\"fav\":true},{\"key\":6,\"num\":1307,\"x\":-380,\"z\":95},{\"key\":7,\"num\":7764,\"x\":60,\"z\":420}]").getAsJsonArray())))),
        new Shot("15_terminal", 60, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new ComputerScreen(com.google.gson.JsonParser.parseString(
            "{\"num\":4821,\"found\":3,\"key\":5,\"fresh\":true,\"x\":0,\"y\":70,\"z\":0}").getAsJsonObject())))),
        new Shot("16_carga", 40, (s, p) -> client(() -> { Minecraft.getInstance().setScreen(null); Loading.start("ENTRANDO AL POZO", Ui.BONE, 4000, "terminal #4821"); })),
        new Shot("17_muerte_a", 26, (s, p) -> client(() -> { NetClient.lastLost = 7; NetClient.lastPozo = true; Minecraft.getInstance().setScreen(new TunnelScreen()); })),
        new Shot("17_muerte_b", 36, (s, p) -> { }),
        new Shot("18a_titulo_presenta", 34, (s, p) -> client(() -> { TitleScreen2.played = false; Minecraft.getInstance().setScreen(new TitleScreen2()); })),
        new Shot("18b_titulo", 90, (s, p) -> { }),
        new Shot("18c_tutorial_pozo", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new TutorialScreen(1)))),
        new Shot("18d_ranking", 50, (s, p) -> client(() -> Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.RANKING)))),
        new Shot("19_computadora", 220, (s, p) -> {
            try { java.nio.file.Files.writeString(TutorialScreen.file(1), "ok"); } catch (Exception ignored) { }   // its own shot already
            client(() -> Minecraft.getInstance().setScreen(null));
            ServerLevel ow = s.overworld();
            Computers.Pc pc = Computers.at(0, 0);
            Computers.build(ow, pc);
            int y = Computers.surface(ow, pc.x(), pc.z() + 3);
            tp(p, net.minecraft.world.level.Level.OVERWORLD, pc.x() + 0.5, y + 0.5, pc.z() + 3.5, 180, 25);
            net.minecraft.world.item.ItemStack loot = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 12);
            Loot.mark(loot, Loot.RISK, Loot.SAFE);
            p.getInventory().add(loot);
        }),
        new Shot("19b_hud_pozo", 120, (s, p) -> { client(() -> Minecraft.getInstance().setScreen(null)); p.getAbilities().flying = false; p.onUpdateAbilities(); }),
        new Shot("19c_mapa_pozo", 60, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new MapScreen()))),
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

    static void client(Runnable r) { Minecraft.getInstance().execute(r); }

    /** Map editor demo: an image from the PC (generated here), some ink, a selected element. */
    static void mapDemo() {
        Minecraft mc = Minecraft.getInstance();
        try {
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(96, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = img.createGraphics();
            g.setColor(new java.awt.Color(0xFF1F3D)); g.fillRect(0, 0, 96, 64);
            g.setColor(new java.awt.Color(0xD8C8A8)); g.fillRect(8, 8, 80, 48);
            g.setColor(new java.awt.Color(0x070707)); g.fillRect(20, 20, 56, 24);
            g.dispose();
            java.nio.file.Files.createDirectories(MapScreen.folder());
            java.nio.file.Path f = MapScreen.folder().resolve("prueba.png");
            javax.imageio.ImageIO.write(img, "png", f.toFile());
            String key = Images.importFile(f);
            MapData.El e = new MapData.El();
            e.id = "demo"; e.media = key; e.dim = WorldMap.dim; e.x = mc.player.getX() + 20; e.z = mc.player.getZ() - 10; e.w = 36; e.h = 24; e.rot = 12;
            MapData.MINE.removeIf(x -> x.id.equals("demo"));
            MapData.add(e);
            MapData.selected = e;
            java.util.Set<Long> t = new java.util.HashSet<>();
            MapData.line(false, WorldMap.dim, mc.player.getX() - 30, mc.player.getZ() + 10, mc.player.getX() + 10, mc.player.getZ() + 25, 2, 2.5f, 0xFFFFD23F, t);
            MapData.line(false, WorldMap.dim, mc.player.getX() - 30, mc.player.getZ() + 18, mc.player.getX() - 5, mc.player.getZ() - 20, 1, 1.5f, 0xFF00E5FF, t);
            WorldMap.addMark(mc.player.getBlockX() - 12, mc.player.getBlockZ() + 4);
            MapScreen.tool = MapScreen.HAND;
            mc.setScreen(new MapScreen());
        } catch (Exception ex) { NetworkMod.LOG.warn("map demo failed: {}", ex.toString()); }
    }

    static void run(MinecraftServer s, int i) {
        s.execute(() -> { ServerPlayer p = s.getPlayerList().getPlayers().get(0); SHOTS[i].act().run(s, p); });
    }
}
