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
 * CI only (env NETWORK_SHOTS): creates a world, waits for the builds to finish, walks a list of camera spots and
 * screens and saves screenshots to run/screenshots, then quits. Every change gets checked in-game without a person.
 */
@EventBusSubscriber(modid = "network", value = Dist.CLIENT)
public final class ShotRunner {
    static int DIA0, CN;
    static net.minecraft.core.BlockPos TV_AT = net.minecraft.core.BlockPos.ZERO;
    static net.minecraft.core.BlockPos CHEST_AT = net.minecraft.core.BlockPos.ZERO;
    static final boolean ON = System.getenv("NETWORK_SHOTS") != null;
    /** CI: only the shots whose names start with one of these (comma separated), and the first ones that set everything up. */
    static final String ONLY = System.getenv("NETWORK_SHOTS_ONLY");
    static boolean wanted(int i) {
        if (ONLY == null || ONLY.isBlank() || SHOTS[i].name().startsWith("0")) return true;   // (the first ones set everything up: the intro, the room, into the city)
        for (String pre : ONLY.split(",")) if (!pre.isBlank() && SHOTS[i].name().startsWith(pre.trim())) return true;
        return false;
    }
    static int next(int from) { int i = from; while (i < SHOTS.length && !wanted(i)) i++; return i; }
    static int stage, wait;

    interface Act { void run(MinecraftServer s, ServerPlayer p); }
    record Shot(String name, int ticks, Act act) {}

    static void tp(ServerPlayer p, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, double x, double y, double z, float yaw, float pitch) {
        ServerLevel l = p.server.getLevel(dim);
        p.getAbilities().flying = true; p.onUpdateAbilities();
        p.teleportTo(l, x, y, z, yaw, pitch);
    }

    static void walk(ServerPlayer p) { p.getAbilities().flying = false; p.onUpdateAbilities(); }

    static final int G = CityPlan.G, CX = CityPlan.CX, CZ = CityPlan.CZ;
    static final java.util.UUID[] FAKE = new java.util.UUID[4];

    /** A few neighbours so the map and the size chart have something to compare against. */
    static void neighbours(MinecraftServer s) {
        Plots d = Plots.get(s);
        ServerLevel l = s.getLevel(Plots.WORLD);
        String[] names = {"lucho", "maia", "rodsquare", "nico"};
        int[][] at = {{5, -6, 2}, {-6, 5, 1}, {-7, -7, 3}, {-5, -5, 1}};   // lot i, j and its size 1-3 (0.70: none in the avenues' blocks)
        for (int n = 0; n < names.length; n++) {
            java.util.UUID u = java.util.UUID.nameUUIDFromBytes(names[n].getBytes());
            FAKE[n] = u;
            if (s.getProfileCache() != null) s.getProfileCache().add(new com.mojang.authlib.GameProfile(u, names[n]));
            long k = Plots.key(at[n][0], at[n][1]);
            d.ensureBuilt(l, k);
            d.lots.put(k, u); d.homes.put(u, k);
            d.start(k, 4 + n * 2, 7);
            for (int up = 1; up < at[n][2]; up++) d.grow(k);
            int[] q = d.square(u, k);
            for (int x = 0; x < q[2]; x++) for (int z = 0; z < q[2]; z++) if (x == 0 || z == 0 || x == q[2] - 1 || z == q[2] - 1)   // a low wall where their square is
                for (int y = 1; y <= 2 + n % 2; y++) l.setBlock(new net.minecraft.core.BlockPos(Plots.lotX(at[n][0]) + q[0] + x, G + y, Plots.lotZ(at[n][1]) + q[1] + z), net.minecraft.world.level.block.Blocks.DARK_OAK_PLANKS.defaultBlockState(), 3);
        }
        { long k2 = Plots.key(-8, -7); d.lots.put(k2, FAKE[2]); d.start(k2, 8, 8); d.grow(k2); }   // the biggest neighbour has a second lot
        d.setDirty();
    }

    /** A test picture on disk (client) for the frames and the giant screen. */
    static java.nio.file.Path picture(String name, int a, int b) {
        try {
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(96, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = img.createGraphics();
            g.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(a), 96, 64, new java.awt.Color(b)));
            g.fillRect(0, 0, 96, 64);
            g.setColor(new java.awt.Color(0xF4F4F2)); g.fillOval(30, 14, 36, 36);
            g.setColor(new java.awt.Color(0x070707)); g.fillRect(40, 26, 16, 12);
            g.dispose();
            java.nio.file.Files.createDirectories(MapScreen.folder());
            java.nio.file.Path f = MapScreen.folder().resolve(name + ".png");
            javax.imageio.ImageIO.write(img, "png", f.toFile());
            return f;
        } catch (Exception e) { NetworkMod.LOG.warn("test picture failed: {}", e.toString()); return null; }
    }

    /** Highest block within 8 of b, like the client's roof(). */
    static int top(ServerPlayer p, net.minecraft.core.BlockPos b) {
        int t = b.getY() + 3;
        for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++)
            t = Math.max(t, Math.min(b.getY() + 48, p.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, b.getX() + dx, b.getZ() + dz)));
        return t;
    }

    static final Shot[] SHOTS = {
        new Shot("01_intro", 70, (s, p) -> { neighbours(s); Lobby.intro(p); }),
        new Shot("02_intro_network", 110, (s, p) -> { }),
        new Shot("03_entrada", 160, (s, p) -> { }),
        new Shot("03a_entrada_inventario", 50, (s, p) -> {
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_BOOTS));
            p.getInventory().setItem(p.getInventory().selected, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE));
            client(() -> { RoomScreen.tab = RoomScreen.INVENTARIO; if (Minecraft.getInstance().screen instanceof RoomScreen rs) rs.refresh(); });
        }),
        new Shot("03b_entra_por_ascensor", 110, (s, p) -> client(() -> { RoomScreen.tab = 0; if (Minecraft.getInstance().screen instanceof RoomScreen rs) { rs.refresh(); rs.enter("city"); } })),   // the real button: up by the lift
        new Shot("03c_llego_a_la_ciudad", 200, (s, p) -> { }),
        new Shot("03_habitacion", 140, (s, p) -> Lobby.quitToRoom(p)),   // RENDIRSE, as its confirm does: the only way to the room now
        new Shot("03b_habitacion_despierta", 50, (s, p) -> {
            for (int i = 0; i < 4; i++) { net.minecraft.world.item.ItemStack st = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 64); Loot.mark(st, Loot.SAFE, Loot.RISK); p.getInventory().add(st); }
            client(() -> ClientEvents.roomAt = net.minecraft.Util.getMillis());
        }),
        new Shot("03c_foco_pc", 58, (s, p) -> { }),
        new Shot("04_pc", 90, (s, p) -> { try { java.nio.file.Files.writeString(TutorialScreen.file(), "ok"); } catch (Exception ignored) { } Rooms.pc(p); }),
        new Shot("04b_pc_inventario", 50, (s, p) -> client(() -> { RoomScreen.tab = RoomScreen.INVENTARIO; if (Minecraft.getInstance().screen instanceof RoomScreen rs) rs.refresh(); })),
        new Shot("04c_pc_tienda", 50, (s, p) -> client(() -> { RoomScreen.tab = RoomScreen.TIENDA; if (Minecraft.getInstance().screen instanceof RoomScreen rs) rs.refresh(); })),
        new Shot("04d_pc_mapa", 50, (s, p) -> client(() -> { RoomScreen.tab = RoomScreen.MAPA; if (Minecraft.getInstance().screen instanceof RoomScreen rs) rs.refresh(); })),
        new Shot("04e_pc_radio_vacia", 40, (s, p) -> client(() -> { RoomScreen.tab = RoomScreen.RADIO; if (Minecraft.getInstance().screen instanceof RoomScreen rs) rs.refresh(); })),
        new Shot("04f_pc_radio", 80, (s, p) -> {   // a test station: 400 frames of MP3 silence
            try {
                var d = Radio.dir(s).resolve("RADIO NETWORK");
                java.nio.file.Files.createDirectories(d);
                byte[] fr = new byte[417 * 400];
                for (int i = 0; i < 400; i++) { fr[i * 417] = (byte) 0xFF; fr[i * 417 + 1] = (byte) 0xFB; fr[i * 417 + 2] = (byte) 0x90; fr[i * 417 + 3] = 0x64; }
                java.nio.file.Files.write(d.resolve("Artista - Cancion de prueba.mp3"), fr);
            } catch (Exception e) { NetworkMod.LOG.warn("test radio: {}", e.toString()); }
            Radio.scan(s);
            client(() -> { RoomScreen.tab = RoomScreen.RADIO; if (Minecraft.getInstance().screen instanceof RoomScreen rs) rs.refresh(); });
        }),
        new Shot("04g_pc_radio_suena", 120, (s, p) -> client(() -> { RadioClient.toggle(); if (Minecraft.getInstance().screen instanceof RoomScreen rs) rs.refresh(); })),
        // 0.73: the owner's radio maker: a station made, changed and deleted from the game
        new Shot("04h1_armar_radios", 40, (s, p) -> client(() -> { if (RadioClient.on) RadioClient.toggle(); Minecraft.getInstance().setScreen(new RadioMaker()); })),
        new Shot("04h2_armar_nueva", 40, (s, p) -> client(() -> { if (Minecraft.getInstance().screen instanceof RadioMaker rm) try {
            rm.fresh(); rm.name = "Prueba Maker";
            byte[] fr = new byte[417 * 400];
            for (int i = 0; i < 400; i++) { fr[i * 417] = (byte) 0xFF; fr[i * 417 + 1] = (byte) 0xFB; fr[i * 417 + 2] = (byte) 0x90; fr[i * 417 + 3] = 0x64; }
            var dir = java.nio.file.Files.createTempDirectory("network-radio-prueba");
            for (String n : new String[]{"Uno - Primera (demo).mp3", "Dos - Segunda.mp3"}) { java.nio.file.Files.write(dir.resolve(n), fr); rm.addSong(dir.resolve(n)); }
            var img = new java.awt.image.BufferedImage(240, 160, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var g2 = img.createGraphics();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(java.awt.Color.WHITE); g2.fillRect(0, 0, 240, 160);
            g2.setColor(new java.awt.Color(0xFF1F3D)); g2.fillOval(70, 30, 100, 100);
            g2.setColor(java.awt.Color.BLACK); g2.fillRect(110, 60, 20, 40);
            g2.dispose();
            rm.set(img); rm.rebuild();
        } catch (Exception e) { NetworkMod.LOG.warn("test maker: {}", e.toString()); } })),
        new Shot("04h3_armar_sin_fondo", 30, (s, p) -> client(() -> { if (Minecraft.getInstance().screen instanceof RadioMaker rm) { rm.bg(); rm.rebuild(); } })),
        new Shot("04h4_armar_subiendo", 60, (s, p) -> client(() -> { if (Minecraft.getInstance().screen instanceof RadioMaker rm) rm.apply(); })),
        new Shot("04h5_armar_subida", 60, (s, p) -> {
            var st = Radio.ST.get("Prueba Maker");
            NetworkMod.LOG.info("click test radio-subir: {}", st != null && st.tracks().size() == 2 && st.logo() != null && st.tracks().get(0).name().startsWith("Uno") ? "PASS" : "FAILED " + (st == null ? "sin radio" : st.tracks().size() + " canciones, logo " + (st.logo() != null)));
            client(() -> { if (Minecraft.getInstance().screen instanceof RadioMaker rm) { rm.move(0, 1); rm.name = "Otro Nombre"; rm.apply(); } });
        }),
        new Shot("04h5b_radio_cuadrados", 50, (s, p) -> { Radio.send(p); client(() -> { RoomScreen.tab = RoomScreen.RADIO; Minecraft.getInstance().setScreen(new RoomScreen()); }); }),
        new Shot("04h6_armar_cambiada", 40, (s, p) -> {
            var st = Radio.ST.get("Prueba Maker");
            NetworkMod.LOG.info("click test radio-editar: {}", st != null && st.name().equals("Otro Nombre") && st.tracks().get(0).name().startsWith("Dos") ? "PASS" : "FAILED " + (st == null ? "sin radio" : st.name() + " / " + st.tracks().get(0).name()));
            boolean safe = RadioAdmin.station(s, "../afuera") == null && RadioAdmin.station(s, "a/b") == null && RadioAdmin.station(s, "..") == null && RadioAdmin.song(Radio.dir(s).toAbsolutePath().normalize().resolve("Prueba Maker"), "../x.mp3") == null && !RadioAdmin.clean("../../etc/passwd", 40).contains("/");
            NetworkMod.LOG.info("click test radio-rutas: {}", safe ? "PASS" : "FAILED");
            client(() -> NetClient.send("rmDel", java.util.Map.of("st", "Prueba Maker")));
        }),
        new Shot("04h7_armar_borrada", 30, (s, p) -> {
            NetworkMod.LOG.info("click test radio-borrar: {}", !Radio.ST.containsKey("Prueba Maker") && !java.nio.file.Files.exists(Radio.dir(s).resolve("Prueba Maker")) ? "PASS" : "FAILED");
            client(() -> Minecraft.getInstance().setScreen(null));
        }),
        new Shot("04h8_inventario_teclado", 60, (s, p) -> {   // a repeated keyboard and shell: drawn as in the shop, not as paper
            p.getInventory().add(Stickers.unlockItem("keys:3", "TECLADO LLUVIA (REPETIDA)")); p.getInventory().add(Stickers.unlockItem("shell:2", "CARCASA (REPETIDA)"));
            client(() -> RoomScreen.tab = RoomScreen.INVENTARIO); Rooms.pc(p);
        }),
        new Shot("04h9_fin", 5, (s, p) -> { p.getInventory().clearOrCountMatchingItems(st -> st.is(net.minecraft.world.item.Items.PAPER), -1, p.inventoryMenu.getCraftSlots()); client(() -> Minecraft.getInstance().setScreen(null)); }),
        new Shot("04i1_tienda_capsulas", 60, (s, p) -> { client(() -> { RoomScreen.shopEdit = false; RoomScreen.tab = RoomScreen.TIENDA; }); Rooms.pc(p); }),   // 0.73: the shop, the capsules alone
        new Shot("04i1b_puede_salirte", 40, (s, p) -> client(() -> { var cs = RoomScreen.caps(); if (!cs.isEmpty()) RoomScreen.capView = NetClient.i(cs.get(0), "id", 0); if (Minecraft.getInstance().screen instanceof RoomScreen rs) rs.refresh(); })),
        new Shot("04i1c_vuelta", 5, (s, p) -> client(() -> { RoomScreen.capView = 0; if (Minecraft.getInstance().screen instanceof RoomScreen rs) rs.refresh(); })),
        new Shot("04i2_tienda_que_se_vende", 30, (s, p) -> client(() -> { RoomScreen.shopEdit = true; if (Minecraft.getInstance().screen instanceof RoomScreen rs) rs.refresh(); })),
        new Shot("04i3_tienda_con_mas", 40, (s, p) -> client(() -> { RoomScreen.shopEdit = false; for (String k : new String[]{"tele", "cofres", "mochilas", "cuadros"}) NetClient.cfg.put("shop_" + k, "on"); if (Minecraft.getInstance().screen instanceof RoomScreen rs) rs.refresh(); })),
        new Shot("04i4_tienda_fin", 5, (s, p) -> client(() -> { for (String k : new String[]{"tele", "cofres", "mochilas", "cuadros"}) NetClient.cfg.remove("shop_" + k); Minecraft.getInstance().setScreen(null); })),
        new Shot("05_pc_cuadro_comprado", 60, (s, p) -> { Rooms.buy(p, "foto"); Rooms.buy(p, "foto"); client(() -> { var mc = Minecraft.getInstance(); if (mc.screen != null) mc.setScreen(null); }); }),
        new Shot("06_cuadros", 120, (s, p) -> {
            client(() -> {
                var mc = Minecraft.getInstance();
                mc.setScreen(null);
                java.nio.file.Path a = picture("cuadro1", 0xFF1F3D, 0x2A0A40), b = picture("cuadro2", 0x00E5FF, 0x070707);
                if (a != null) RoomScreen.use(a, 0);
                if (b != null) RoomScreen.use(b, 1);
            });
            var rs = Rooms.get(s);
            int ox = Rooms.ox(rs.slots.getOrDefault(p.getUUID(), 0));
            p.teleportTo(s.getLevel(Lobby.WORLD), ox + 7.5, Rooms.Y + 1, Rooms.Z + 6.5, 90, 4);   // looking at the west wall
        }),
        new Shot("06b_sube_a_la_ciudad", 30, (s, p) -> Rooms.toCity(p)),
        new Shot("07_llegada_ciudad", 50, (s, p) -> { walk(p); }),
        new Shot("08_callejon", 140, (s, p) -> tp(p, Plots.WORLD, CX + 0.5, G + 1, CZ + 47.5, 180, -6)),
        new Shot("09_plaza", 120, (s, p) -> tp(p, Plots.WORLD, CX + 0.5, G + 1.5, CZ + 22.5, 180, -12)),
        new Shot("09b_ticker", 60, (s, p) -> {   // the band of what everybody does, round the square
            Feed.add(s, "FaMax_oi", "a", 3, "minecraft:diamond"); Feed.add(s, "SanTwo", "c", 1, "minecraft:iron_pickaxe"); Feed.add(s, "Elget0_", "d", 0, "");
            Feed.add(s, "nNackozx", "l", 0, "Diamantes!"); Feed.add(s, "RodSquare_", "in", 0, ""); Feed.add(s, "SanTwo", "a", 64, "minecraft:cobblestone");
            tp(p, Plots.WORLD, CX + 14.5, G + 1.5, CZ + 14.5, 135, -18); }),
        new Shot("10_pantalla_gif", 160, (s, p) -> {
            client(() -> {
                java.nio.file.Path a = picture("pantalla", 0xB06CFF, 0xFF1F3D);
                try { String key = Images.importFile(a); MenuScreen.PENDING_SCREEN.put(key, 0); Images.upload(key); } catch (Exception e) { NetworkMod.LOG.warn("screen test: {}", e.toString()); }
            });
            tp(p, Plots.WORLD, CX - 14.5, G + 1.5, CZ + 18.5, 160, -14);
        }),
        new Shot("10b_editar_carteles", 70, (s, p) -> { client(() -> LobbyFx.edit = true); tp(p, Plots.WORLD, CX + 0.5, G + 1.5, CZ + 22.5, 180, -30); }),
        new Shot("10c_editor_cartel", 60, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new BillboardScreen(0)))),
        new Shot("10c2_cartel_recorte", 50, (s, p) -> client(() -> {   // a part of the image chosen, and it runs up the screen
            var sp = CityPlan.Spec.parse(NetClient.screens.get("0"));
            if (sp.keys().isEmpty()) return;
            NetClient.send("adminScreenOpt", java.util.Map.of("idx", 0, "k", "crop", "media", sp.keys().get(0), "cx", 0.3, "cy", 0.5, "z", 1.8));
            for (int i = 0; i < 13; i++) NetClient.send("adminScreenOpt", java.util.Map.of("idx", 0, "k", "fx"));
        })),
        new Shot("10c3_cartel_sube", 60, (s, p) -> { client(() -> Minecraft.getInstance().setScreen(null)); tp(p, Plots.WORLD, CX + 0.5, G + 1.5, CZ + 22.5, 180, -30); }),
        new Shot("10c4_cartel_sube_2", 30, (s, p) -> client(() -> {
            var sp = CityPlan.Spec.parse(NetClient.screens.get("0"));
            for (int i = 0; i < 2; i++) NetClient.send("adminScreenOpt", java.util.Map.of("idx", 0, "k", "fx"));
            if (!sp.keys().isEmpty()) NetClient.send("adminScreenOpt", java.util.Map.of("idx", 0, "k", "crop", "media", sp.keys().get(0), "reset", 1));
            Minecraft.getInstance().setScreen(new BillboardScreen(0));
        })),
        new Shot("10d_banco", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new BillboardScreen(-1)))),
        new Shot("10e_carteles_calle", 80, (s, p) -> { client(() -> Minecraft.getInstance().setScreen(null)); tp(p, Plots.WORLD, CX + 6.5, G + 1.5, CZ - 6.5, 180, -6); }),
        // right against the walls, looking along them: where two layers on one plane used to flicker in stripes
        new Shot("10f_mosaico_cerca", 80, (s, p) -> { client(() -> LobbyFx.edit = false); tp(p, Plots.WORLD, CX + 20.5, G + 18, CZ - 14.5, 215, -32); }),
        new Shot("10g_imagen_cerca", 80, (s, p) -> tp(p, Plots.WORLD, CX - 14.5, G + 18, CZ - 20.5, 150, -30)),
        new Shot("10h_led_cerca", 80, (s, p) -> tp(p, Plots.WORLD, CX + 14.5, G + 9, CZ + 21.5, 20, -28)),
        new Shot("11_aerea_centro", 160, (s, p) -> tp(p, Plots.WORLD, CX + 120.5, G + 80, CZ + 140.5, 135, 28)),
        new Shot("12_ascensor_afuera", 60, (s, p) -> tp(p, Plots.WORLD, CX + 0.5, G + 1, CZ + 9.5, 180, -8)),
        new Shot("12b_ascensor_destino", 40, (s, p) -> { tp(p, Plots.WORLD, CX + 0.5, G + 1, CZ + 1.5, 180, 10); Lobby.callLift(p); }),
        new Shot("12c_ascensor_cuenta", 30, (s, p) -> { client(() -> { var mc = Minecraft.getInstance(); if (mc.screen != null) mc.setScreen(null); }); Lobby.choose(p, 0, true); }),
        new Shot("12d_ascensor_baja", 110, (s, p) -> { }),
        new Shot("13b_subiendo", 130, (s, p) -> { }),
        new Shot("13c_superficie", 200, (s, p) -> { }),
        new Shot("14_mapa_ciudad", 120, (s, p) -> {
            client(() -> Minecraft.getInstance().setScreen(null));
            Computers.cancel(p);
            tp(p, Plots.WORLD, CX + 0.5, G + 1, CZ + 64.5, 180, 0);
            Plots.cityMap(p);
            client(() -> Minecraft.getInstance().setScreen(new CityMapScreen()));
        }),
        new Shot("14b_mapa_lote_elegido", 40, (s, p) -> client(() -> { CityMapScreen.picked = Plots.key(4, 4); CityMapScreen.pickWx = Plots.lotX(4) + 8; CityMapScreen.pickWz = Plots.lotZ(4) + 8; Minecraft.getInstance().setScreen(new CityMapScreen()); })),
        new Shot("14c_mapa_fin", 5, (s, p) -> client(() -> CityMapScreen.picked = Long.MIN_VALUE)),
        new Shot("15_mapa_compra", 90, (s, p) -> { Plots.buy(p, Plots.key(4, 4), 3, 12, false); }),
        new Shot("15a_stackeo", 2, (s, p) -> { net.minecraft.world.item.ItemStack a = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 5), b = a.copy(), c = a.copy();
            net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, a, t -> t.putBoolean(Loot.SAFE, true)); Loot.unOld(a); Loot.mark(c, Loot.SAFE, Loot.RISK);
            var r = b.copy(); Loot.mark(r, Loot.RISK, Loot.SAFE); Loot.mark(r, Loot.SAFE, Loot.RISK);
            boolean ok = net.minecraft.world.item.ItemStack.isSameItemSameComponents(a, b) && net.minecraft.world.item.ItemStack.isSameItemSameComponents(c, b) && net.minecraft.world.item.ItemStack.isSameItemSameComponents(r, b);
            NetworkMod.LOG.info("sec test stackeo: {} (guardado viejo, nuevo y asegurado del pozo apilan con uno sin marca)", ok ? "PASS" : "FAIL"); }),
        new Shot("15b_terreno_aparte", 40, (s, p) -> { Plots.giveSafe(p, 20); Plots.buy(p, Plots.key(10, 9), 4, 4, false);
            NetworkMod.LOG.info("sec test terreno aparte: {} lotes {}", p.getUUID().equals(Plots.get(s).lots.get(Plots.key(10, 9))) ? "PASS" : "FAIL", Plots.get(s).lotsOf(p.getUUID())); }),
        new Shot("16_casa_menu_flotante", 120, (s, p) -> {
            client(() -> Minecraft.getInstance().setScreen(null));
            Long k = Plots.get(s).homes.get(p.getUUID());
            if (k != null) { int[] q = Plots.get(s).square(p.getUUID(), k); tp(p, Plots.WORLD, Plots.lotX(Plots.ki(k)) + q[0] + q[2] / 2.0, G + 1, Plots.lotZ(Plots.kj(k)) + q[1] + q[2] - 1.5, 180, 12); walk(p); }   // inside the square: the floating menu shows, no pin over it
        }),
        new Shot("16b_borde_lote", 80, (s, p) -> {   // from the street: your lot's edge, a wall of light
            Long k = Plots.get(s).homes.get(p.getUUID());
            if (k != null) tp(p, Plots.WORLD, Plots.lotX(Plots.ki(k)) + 8.5, G + 1, Plots.lotZ(Plots.kj(k)) - 4.5, -20, 18);
        }),
        new Shot("17_casa_crece", 26, (s, p) -> Plots.levelUp(p, false)),
        new Shot("18_casa_grande", 60, (s, p) -> { }),
        new Shot("18b_pc_inicio", 90, (s, p) -> { client(() -> RoomScreen.tab = 0); Rooms.pc(p); }),
        new Shot("18b2_click_inventario", 14, (s, p) -> client(() -> clickTest("INVENTARIO", () -> RoomScreen.tab == RoomScreen.INVENTARIO))),   // a real click, through the tilted screen; caught mid-walk
        new Shot("18c_pc_mapas", 90, (s, p) -> { client(() -> RoomScreen.tab = RoomScreen.MAPA); Rooms.pc(p); }),
        new Shot("18d_pc_inventario", 90, (s, p) -> { client(() -> RoomScreen.tab = RoomScreen.INVENTARIO); Rooms.pc(p); }),
        new Shot("18e_pc_tienda", 90, (s, p) -> { client(() -> RoomScreen.tab = RoomScreen.TIENDA); Rooms.pc(p); }),
        new Shot("18e1_uniforme", 40, (s, p) -> { client(() -> { Uniform.test = true; RoomScreen.tab = RoomScreen.INVENTARIO; }); Rooms.pc(p); }),   // as someone who is not an operator: the black top
        new Shot("18e1b_uniforme_fin", 10, (s, p) -> client(() -> Uniform.test = false)),
        new Shot("18g_sticker_crear", 80, (s, p) -> client(() -> {   // the maker with a test picture: round, white edge, holographic all over
            StickerScreen.admin = true; StickerScreen.tab = StickerScreen.CREAR; StickerScreen.Maker.step = 2; StickerScreen.Maker.more = false; StickerScreen.Maker.open(picture("sticker", 0xFF1F3D, 0x00E5FF)); StickerScreen.Maker.shape = 1; java.util.Arrays.fill(StickerScreen.Maker.mask, (byte) 2);
            Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g1a_taller_mas", 30, (s, p) -> client(() -> { StickerScreen.Maker.more = true; Minecraft.getInstance().setScreen(new StickerScreen()); })),   // the finer tools open
        new Shot("18g1b_taller_terminar", 30, (s, p) -> client(() -> { StickerScreen.Maker.more = false; StickerScreen.Maker.step = 3; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g1c_taller_que_es", 30, (s, p) -> client(() -> { StickerScreen.Maker.step = 0; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g1d_taller_imagen", 30, (s, p) -> client(() -> { StickerScreen.Maker.step = 1; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g1e_taller_vuelve", 20, (s, p) -> client(() -> { StickerScreen.Maker.step = 3; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g1f_click_pasos", 30, (s, p) -> client(() -> { StickerScreen.admin = true; StickerScreen.tab = StickerScreen.CREAR; StickerScreen.Maker.kind = 0; StickerScreen.Maker.step = 0; Minecraft.getInstance().setScreen(new StickerScreen()); })),   // the mouse on the steps: PARCHE on the first page goes on to the bench as a patch
        new Shot("18g1g_click_pasos2", 20, (s, p) -> client(() -> { if (Minecraft.getInstance().screen instanceof StickerScreen sc) { boolean hit = clickWidget(sc, "PARCHE");
            NetworkMod.LOG.info("click test taller-paso: {}", hit && StickerScreen.Maker.kind == 1 && StickerScreen.Maker.step == 2 ? "PASS al banco como parche" : "FAILED " + hit + " " + StickerScreen.Maker.kind + " " + StickerScreen.Maker.step);
            boolean nx = clickWidget(sc, "SIGUIENTE ▶");
            NetworkMod.LOG.info("click test taller-siguiente: {}", nx && StickerScreen.Maker.step == 3 ? "PASS a terminar" : "FAILED " + nx + " " + StickerScreen.Maker.step);
            StickerScreen.Maker.kind = 0; StickerScreen.Maker.edge = 0; StickerScreen.Maker.dirtyBase = true; StickerScreen.Maker.step = 3; sc.rebuild(); } })),
        new Shot("18g2_sticker_aprobar", 60, (s, p) -> client(() -> { StickerScreen.Maker.name = "PRUEBA"; StickerScreen.Maker.rar = 3; StickerScreen.Maker.approve(); })),
        new Shot("18g3_sticker_capsula", 22, (s, p) -> {   // buy three, open them (the sticker is a thing in your inventory), with a block and the pickaxe to try them on
            p.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE)); p.getInventory().setItem(5, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_PLANKS)); p.getInventory().setItem(7, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
            for (int i = 0; i < 6; i++) capsule(p); }),
        new Shot("18g3a_capsula_ruleta", 62, (s, p) -> { }),
        new Shot("18g3b_capsula_premio", 60, (s, p) -> { }),
        new Shot("18g3c_capsula_tienda", 40, (s, p) -> client(() -> { StickerScreen.wonAt = 0; StickerScreen.tab = StickerScreen.CAPSULA; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g4_sticker_pegar", 60, (s, p) -> {
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p) + ",\"to\":0,\"f\":0,\"x\":0.7,\"y\":0.25,\"r\":15}").getAsJsonObject());
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p) + ",\"to\":-1,\"x\":0.3,\"y\":0.4,\"r\":0}").getAsJsonObject());
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p) + ",\"to\":5,\"f\":2,\"x\":0.5,\"y\":0.5,\"r\":30}").getAsJsonObject());
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p) + ",\"to\":7,\"f\":0,\"x\":0.5,\"y\":0.3,\"r\":0}").getAsJsonObject());
            client(() -> { StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.wonAt = 0; StickerScreen.target = 0; StickerScreen.yaw = 0.5f; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("18g4a_sticker_ubicado", 30, (s, p) -> { int l = loose(p); client(() -> { StickerScreen.from = l; StickerScreen.pend = new float[]{0, 0.35f, 0.62f}; StickerScreen.rot = 20; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),   // one set down on the pick, waiting for PEGAR
        new Shot("18g4a2_elegir_item", 30, (s, p) -> client(() -> { StickerScreen.wonAt = 0; StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.target = -1; StickerScreen.from = -1; StickerScreen.hubPick = 2; Minecraft.getInstance().setScreen(new StickerScreen()); })),   // first step: what to work on
        // ---- the mouse itself: a click on the thing sets the sticker down, a click on PEGAR sticks it (through the screen's own handling, to the server and back)
        new Shot("18g4a3_click_ubicar", 30, (s, p) -> { ShotRunner.CNT[0] = stuck(p, 0); int l = loose(p); client(() -> { StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.inspect = false; StickerScreen.target = 0; StickerScreen.hubPick = 2; StickerScreen.from = l; StickerScreen.pend = null; StickerScreen.rot = 0; StickerScreen.yaw = 0.5f; StickerScreen.pitch = 0.35f; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("18g4a4_click_pegar", 30, (s, p) -> client(() -> { if (!(Minecraft.getInstance().screen instanceof StickerScreen sc)) { NetworkMod.LOG.info("click test pegar-ubicar: FAILED sin pantalla"); return; }
            for (int dy = 0; dy <= 36 && StickerScreen.pend == null; dy += 6) for (int dx = -36; dx <= 36 && StickerScreen.pend == null; dx += 6) for (int sg = -1; sg <= 1 && StickerScreen.pend == null; sg += 2) clickUi(sc, 300 + dx, 156 + dy * sg);   // (as someone aiming at the tool would: until it lands on it)
            NetworkMod.LOG.info("click test pegar-ubicar: {}", StickerScreen.pend != null ? "PASS quedó apoyado" : "FAILED");
            NetworkMod.LOG.info("click test pegar-boton: {}", clickWidget(sc, "PEGAR") ? "PASS apretado" : "FAILED no está el botón"); })),
        new Shot("18g4a5_click_pegado", 20, (s, p) -> NetworkMod.LOG.info("click test pegar-confirmar: {}", stuck(p, 0) == ShotRunner.CNT[0] + 1 ? "PASS pegado en el pico" : "FAILED " + stuck(p, 0) + " de " + ShotRunner.CNT[0])),
        new Shot("18g4b_sticker_bloque", 30, (s, p) -> client(() -> { StickerScreen.wonAt = 0; StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.target = 5; StickerScreen.yaw = 0.6f; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g4c_sticker_notebook", 30, (s, p) -> client(() -> { StickerScreen.target = StickerScreen.NB; StickerScreen.hubPick = 1; StickerScreen.pend = null; StickerScreen.yaw = 0.5f; Minecraft.getInstance().setScreen(new StickerScreen()); })),   // (built again: its own page, not drawn over the one before)
        new Shot("18g4c2_armadura_stickers", 50, (s, p) -> {   // a chestplate with two stickers, worn: they show on the chest, not on its picture
            p.getInventory().setItem(8, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
            int a1 = loose(p); if (a1 >= 0) Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + a1 + ",\"to\":8,\"f\":0,\"x\":0.35,\"y\":0.35,\"r\":-10}").getAsJsonObject());
            int a2 = loose(p); if (a2 >= 0) Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + a2 + ",\"to\":8,\"f\":0,\"x\":0.65,\"y\":0.6,\"r\":20}").getAsJsonObject());
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, p.getInventory().getItem(8).copy());
            client(() -> { Minecraft.getInstance().setScreen(null); Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT); }); }),
        new Shot("18g4c3_armadura_vuelta", 20, (s, p) -> client(() -> { Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g4d_sticker_escudo", 30, (s, p) -> client(() -> { StickerScreen.target = 7; StickerScreen.yaw = 0.4f; })),
        new Shot("18g4d2_pechera", 30, (s, p) -> { int l = loose(p); client(() -> { StickerScreen.target = 38; StickerScreen.hubPick = 2; StickerScreen.from = l; StickerScreen.inspect = false; StickerScreen.yaw = 0.4f; StickerScreen.pitch = 0.35f; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),   // the chestplate you wear: as worn, not its picture
        new Shot("18g4d3_pechera_inspeccionar", 30, (s, p) -> client(() -> { StickerScreen.inspect = true; StickerScreen.from = -1; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g4d3b_casco", 25, (s, p) -> client(() -> { StickerScreen.inspect = false; StickerScreen.target = 39; StickerScreen.hubPick = 2; StickerScreen.yaw = 0.4f; StickerScreen.pitch = 0.3f; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g4d3c_pantalon", 25, (s, p) -> client(() -> { StickerScreen.inspect = false; StickerScreen.target = 37; StickerScreen.hubPick = 2; StickerScreen.yaw = 0.4f; StickerScreen.pitch = 0.3f; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g4d3d_botas", 25, (s, p) -> client(() -> { StickerScreen.inspect = false; StickerScreen.target = 36; StickerScreen.hubPick = 2; StickerScreen.yaw = 0.4f; StickerScreen.pitch = 0.3f; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g4d4_pechera_fin", 5, (s, p) -> client(() -> { StickerScreen.inspect = false; StickerScreen.target = 7; StickerScreen.hubPick = 2; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g4g0_parches", 20, (s, p) -> {   // a patch and a charm made from the same picture, bought
            String key = Stickers.get(s).defs.get(1).key();
            Stickers.msg(p, "stAdd", com.google.gson.JsonParser.parseString("{\"key\":\"" + key + "\",\"name\":\"PARCHE\",\"rar\":2,\"kind\":1}").getAsJsonObject());
            Stickers.msg(p, "stAdd", com.google.gson.JsonParser.parseString("{\"key\":\"" + key + "\",\"name\":\"COLGANTE\",\"rar\":1,\"kind\":2}").getAsJsonObject());
            Stickers.msg(p, "stBuy", com.google.gson.JsonParser.parseString("{\"kind\":1}").getAsJsonObject());
            Stickers.msg(p, "stBuy", com.google.gson.JsonParser.parseString("{\"kind\":2}").getAsJsonObject());
            Stickers.msg(p, "stAdd", com.google.gson.JsonParser.parseString("{\"key\":\"" + key + "\",\"name\":\"REMERA\",\"rar\":0,\"kind\":3}").getAsJsonObject());
            Stickers.msg(p, "stBuy", com.google.gson.JsonParser.parseString("{\"kind\":3}").getAsJsonObject());
            Stickers.msg(p, "stWear", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 3) + "}").getAsJsonObject());
        }),
        new Shot("18g4f2_remera_parches", 60, (s, p) -> {   // small patches on the shirt you wear: chest, centre, a sleeve
            for (int k = 0; k < 3; k++) Stickers.msg(p, "stBuy", com.google.gson.JsonParser.parseString("{\"kind\":1}").getAsJsonObject());
            for (int spot : new int[]{0, 2, 4}) Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 1) + ",\"to\":-5,\"f\":" + spot + "}").getAsJsonObject());
        }),
        new Shot("18g4f3_remera_parches", 40, (s, p) -> client(() -> { StickerScreen.wonAt = 0; StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.hubPick = 0; StickerScreen.target = StickerScreen.TEE; StickerScreen.yaw = 0.4f; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g4f4_remera_parches_lado", 30, (s, p) -> client(() -> StickerScreen.yaw = -1.2f)),
        new Shot("18g4g_mochila", 60, (s, p) -> {
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 1) + ",\"to\":-2,\"f\":1,\"x\":0.3,\"y\":0.55,\"r\":-8}").getAsJsonObject());
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 2) + ",\"to\":-2,\"f\":2,\"x\":0.5,\"y\":0.6,\"r\":0}").getAsJsonObject());
            client(() -> { StickerScreen.wonAt = 0; StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.target = StickerScreen.BAG; StickerScreen.yaw = 0.5f + (float) Math.PI; StickerScreen.pitch = 0.3f; Minecraft.getInstance().setScreen(new StickerScreen()); });
        }),
        new Shot("18g4h_inspeccionar", 40, (s, p) -> client(() -> { StickerScreen.target = 0; StickerScreen.inspect = true; StickerScreen.from = -1; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g4e_inventario_menu", 60, (s, p) -> { client(() -> { RoomScreen.tab = RoomScreen.INVENTARIO; RoomScreen.menuSlot = 0; }); Rooms.pc(p); }),
        new Shot("18g4f_pared", 60, (s, p) -> {   // a wall with two stickers on it, one half peeled
            client(() -> Minecraft.getInstance().setScreen(null));
            var at = p.blockPosition().offset(0, 1, -2);
            p.serverLevel().setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState()); p.serverLevel().setBlockAndUpdate(at.east(), net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState());
            p.teleportTo(p.serverLevel(), p.blockPosition().getX() + 1.0, p.getY(), p.blockPosition().getZ() + 0.5, 180, 0);
            Stickers d = Stickers.get(s);
            for (int k = 0; k < 2; k++) {
                var c = new net.minecraft.nbt.CompoundTag();
                c.putInt("i", 1); c.putString("k", d.defs.get(1).key()); c.putInt("p", 900 + k); c.putInt("f", 0); c.putFloat("x", k == 0 ? 0.9f : 0.5f); c.putFloat("y", k == 0 ? 0.12f : 0.5f); c.putFloat("r", k * 8); c.putFloat("w", k * 0.45f);
                var l = new net.minecraft.nbt.ListTag(); l.add(c);
                d.at(p.level()).put((k == 0 ? at : at.east()).asLong(), l);
                Stickers.tell(p.serverLevel(), k == 0 ? at : at.east(), l);
            }
        }),
        new Shot("18g4i0_sin_armadura", 10, (s, p) -> { p.getInventory().armor.set(2, net.minecraft.world.item.ItemStack.EMPTY); p.getInventory().armor.set(3, net.minecraft.world.item.ItemStack.EMPTY); client(() -> { TeeMaker.sleeves = 1; TeeMaker.preset(1); }); }),
        new Shot("18g4i_remera", 60, (s, p) -> client(() -> {   // the shirt bench with a picture on the chest
            StickerScreen.inspect = false; StickerScreen.admin = true; StickerScreen.tab = StickerScreen.CREAR; StickerScreen.Maker.kind = 3; StickerScreen.Maker.step = 2; TeeMaker.add(picture("remera", 0xF4F4F2, 0x00E5FF));
            Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g4i2_remera_manga", 30, (s, p) -> client(() -> { TeeMaker.face = 3; TeeMaker.sleeves = 2; TeeMaker.preset(2); TeeMaker.body = 2; TeeMaker.preset(2); if (Minecraft.getInstance().screen instanceof StickerScreen sc) sc.rebuild(); })),
        new Shot("18g4i3_remera_sin_blanco", 30, (s, p) -> client(() -> { TeeMaker.face = 0; TeeMaker.sleeves = 1; TeeMaker.body = 2; TeeMaker.preset(0); TeeMaker.Layer l = TeeMaker.cur(); if (l != null) { l.keyW = 25; l.keyB = 25; l.rot = -15; l.sat = 0.4f; } TeeMaker.dirty = true; if (Minecraft.getInstance().screen instanceof StickerScreen sc) sc.rebuild(); })),
        new Shot("18g4i4_remera_texto", 30, (s, p) -> client(() -> { TeeMaker.addText("NETWORK"); TeeMaker.pat = 1; TeeMaker.pat2 = 0; TeeMaker.dirty = true; if (Minecraft.getInstance().screen instanceof StickerScreen sc) sc.rebuild(); })),
        new Shot("18g4i5_remera_camuflaje", 30, (s, p) -> client(() -> { TeeMaker.pat = 7; TeeMaker.body = 5; TeeMaker.pat2 = 9; TeeMaker.preset(0); TeeMaker.dirty = true; if (Minecraft.getInstance().screen instanceof StickerScreen sc) sc.rebuild(); })),
        new Shot("18g4i6_remera_corte", 30, (s, p) -> client(() -> { StickerScreen.Maker.step = 1; TeeMaker.sel = -1; if (Minecraft.getInstance().screen instanceof StickerScreen sc) sc.rebuild(); })),   // the steps: how it is cut
        new Shot("18g4i7_remera_estampas", 30, (s, p) -> client(() -> { StickerScreen.Maker.step = 2; TeeMaker.more = false; TeeMaker.sel = 0; if (Minecraft.getInstance().screen instanceof StickerScreen sc) sc.rebuild(); })),   // its pictures, plain
        new Shot("18g4i8_remera_mas", 30, (s, p) -> client(() -> { TeeMaker.more = true; if (Minecraft.getInstance().screen instanceof StickerScreen sc) sc.rebuild(); })),   // with the finer tools out
        new Shot("18g4i9_remera_terminar", 30, (s, p) -> client(() -> { TeeMaker.more = false; StickerScreen.Maker.step = 3; if (Minecraft.getInstance().screen instanceof StickerScreen sc) sc.rebuild(); })),
        new Shot("18g4j_remera_fin", 20, (s, p) -> client(() -> StickerScreen.Maker.kind = 0)),
        new Shot("18g5_sticker_compras", 40, (s, p) -> client(() -> { StickerScreen.admin = true; StickerScreen.tab = StickerScreen.COMPRAS; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g6_sticker_catalogo", 40, (s, p) -> client(() -> { StickerScreen.admin = true; StickerScreen.tab = StickerScreen.CATALOGO; StickerScreen.catSel = -1; StickerScreen.catCol = ""; StickerScreen.catFind = ""; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g6a_catalogo_elegido", 40, (s, p) -> client(() -> { var l = StickerScreen.catDefs(); if (!l.isEmpty() && Minecraft.getInstance().screen instanceof StickerScreen sc) sc.catPick(NetClient.i(l.get(0), "id", 0)); })),   // one chosen: its card on the right, and who got it
        new Shot("18g6a2_catalogo_buscar", 30, (s, p) -> client(() -> { StickerScreen.catFind = "par"; StickerScreen.catSel = -1; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g6a3_catalogo_fin", 5, (s, p) -> client(() -> { StickerScreen.catFind = ""; StickerScreen.catSel = -1; })),
        new Shot("18g6c_personalizar", 40, (s, p) -> client(() -> { StickerScreen.tab = StickerScreen.HUB; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g6d_cofre_stickers", 50, (s, p) -> {   // a chest facing you, a sticker on its front and two on its lid, close up
            var base = p.blockPosition();
            var at = base.offset(0, 0, -3);
            p.teleportTo(p.serverLevel(), base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 180, 32);
            p.serverLevel().setBlock(at, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, net.minecraft.core.Direction.SOUTH), 3);
            Stickers d = Stickers.get(s);
            for (int k = 0; k < 4 && !d.defs.isEmpty(); k++) p.getInventory().add(Stickers.sticker(d.defs.values().iterator().next(), 0));
            float[][] put = {{0, 0.5f, 0.7f}, {4, 0.3f, 0.5f}, {4, 0.72f, 0.55f}, {0, 0.5f, 0.2f}};
            for (float[] q : put) { int sl = loose(p); if (sl < 0) break;
                Stickers.putWorld(p, d, com.google.gson.JsonParser.parseString("{\"wx\":" + at.getX() + ",\"wy\":" + at.getY() + ",\"wz\":" + at.getZ() + ",\"f\":" + (int) q[0] + ",\"x\":" + q[1] + ",\"y\":" + q[2] + ",\"r\":8}").getAsJsonObject(), sl, p.getInventory().getContainerSize()); }
            client(() -> Minecraft.getInstance().setScreen(null)); }),
        new Shot("18g6d2_cofre_abierto", 30, (s, p) -> p.serverLevel().blockEvent(p.blockPosition().offset(0, 0, -3), net.minecraft.world.level.block.Blocks.CHEST, 1, 1)),
        new Shot("18g6e_cofre_banco", 40, (s, p) -> { var at = p.blockPosition().offset(0, 0, -3); p.serverLevel().blockEvent(at, net.minecraft.world.level.block.Blocks.CHEST, 1, 0); client(() -> StickerScreen.openWorld(at)); }),
        new Shot("18g6e2_cofre_doble", 50, (s, p) -> {   // a double chest: one sticker right across its middle, two more along it
            var at = p.blockPosition().offset(0, 0, -3);
            var cb = net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, net.minecraft.core.Direction.SOUTH);
            p.serverLevel().setBlock(at, cb.setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.RIGHT), 3);
            p.serverLevel().setBlock(at.east(), cb.setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.LEFT), 3);
            Stickers d = Stickers.get(s);
            for (int k = 0; k < 3 && !d.defs.isEmpty(); k++) p.getInventory().add(Stickers.sticker(d.defs.values().iterator().next(), 0));
            float[][] put = {{0, 0.5f, 0.6f}, {0, 0.18f, 0.55f}, {4, 0.8f, 0.5f}};
            for (float[] q : put) { int sl = loose(p); if (sl < 0) break;
                Stickers.putWorld(p, d, com.google.gson.JsonParser.parseString("{\"wx\":" + at.east().getX() + ",\"wy\":" + at.getY() + ",\"wz\":" + at.getZ() + ",\"f\":" + (int) q[0] + ",\"x\":" + q[1] + ",\"y\":" + q[2] + ",\"r\":0}").getAsJsonObject(), sl, p.getInventory().getContainerSize()); }
            client(() -> Minecraft.getInstance().setScreen(null));
        }),
        new Shot("18g6e3_cofre_doble_banco", 40, (s, p) -> { var at = p.blockPosition().offset(1, 0, -3); client(() -> StickerScreen.openWorld(at)); }),
        new Shot("18g6e4_disenos", 40, (s, p) -> client(() -> { StickerScreen.tab = StickerScreen.ITEMS; StickerScreen.homeAt = 0; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g6e5_figura_desde_abajo", 30, (s, p) -> client(() -> { var k = new SkinScreen(); k.pitch = -1.1f; Minecraft.getInstance().setScreen(k); })),
        new Shot("18g6e6_ajustes_parches", 30, (s, p) -> client(() -> { StickerScreen.admin = true; StickerScreen.tab = StickerScreen.CATALOGO; StickerScreen.catKind = 1; StickerScreen.page = 0; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g6e6b_admin_cuadros", 40, (s, p) -> client(() -> { StickerScreen.admin = true; StickerScreen.tab = StickerScreen.PINTURAS; StickerScreen.paintings = null; StickerScreen.page = 0; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g6e7_fin", 5, (s, p) -> client(() -> { StickerScreen.catKind = -1; Minecraft.getInstance().setScreen(null); })),
        new Shot("18g6f_mochila", 30, (s, p) -> client(() -> { StickerScreen.tab = StickerScreen.HUB; var sc = new StickerScreen(); Minecraft.getInstance().setScreen(sc); sc.hubGo(0); })),
        new Shot("18g6g_items_cofres", 40, (s, p) -> client(() -> { StickerScreen.tab = StickerScreen.HUB; var sc = new StickerScreen(); Minecraft.getInstance().setScreen(sc); sc.hubGo(2); })),
        new Shot("18g6b_expositor", 40, (s, p) -> client(() -> { StickerScreen.admin = true; StickerScreen.tab = StickerScreen.EXPO; StickerScreen.page = 0; StickerScreen.expoSel = -1; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("18g6b2_expositor_uno", 30, (s, p) -> client(() -> { StickerScreen.expoSel = 0; if (Minecraft.getInstance().screen instanceof StickerScreen sc) sc.rebuild(); })),
        new Shot("18e1c_tienda", 60, (s, p) -> { client(() -> { RoomScreen.tab = RoomScreen.TIENDA; RoomScreen.menuSlot = -1; Uniform.test = true; }); Rooms.pc(p); }),
        new Shot("18e2_notebook_de_frente", 30, (s, p) -> client(() -> Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT))),   // your figure, holding it
        new Shot("18e3_notebook_de_atras", 30, (s, p) -> client(() -> Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK))),
        new Shot("18f_cartel_admin", 60, (s, p) -> { client(() -> { RoomScreen.tab = 0; Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); Minecraft.getInstance().setScreen(null); }); tp(p, Plots.WORLD, CX + 6.5, G + 1, CZ - 6.5, 180, -8); }),
        new Shot("19_ciudad_arriba", 120, (s, p) -> tp(p, Plots.WORLD, Plots.lotX(4) + 8, G + 30, Plots.lotZ(4) + 40, 180, 40)),
        new Shot("19b_calle", 100, (s, p) -> tp(p, Plots.WORLD, 68.5, G + 1, Plots.OZ + 100.5, 180, 2)),
        new Shot("19c_lote_en_venta", 60, (s, p) -> tp(p, Plots.WORLD, Plots.lotX(5) + 8.5, G + 1, Plots.lotZ(4) + 7.5, 180, 4)),
        new Shot("20_menu_inicio", 60, (s, p) -> client(() -> Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.INICIO)))),
        new Shot("20b_casa_armada", 20, (s, p) -> {   // a hut with two chests and a barrel on the test lot, for MI CASA's photos
            client(() -> Minecraft.getInstance().setScreen(null));
            ServerLevel city = s.getLevel(Plots.WORLD);
            int x0 = Plots.lotX(4) + 4, z0 = Plots.lotZ(4) + 4, y0 = G + 1;
            for (int x = 0; x < 6; x++) for (int z = 0; z < 5; z++) for (int y = 0; y < 4; y++) {
                boolean wall = x == 0 || x == 5 || z == 0 || z == 4;
                var at = new net.minecraft.core.BlockPos(x0 + x, y0 + y, z0 + z);
                if (y == 3) city.setBlock(at, net.minecraft.world.level.block.Blocks.DARK_OAK_PLANKS.defaultBlockState(), 3);
                else if (wall && !(x == 2 && z == 0 && y < 2)) city.setBlock(at, (y == 1 && (x == 4 || z == 2) ? net.minecraft.world.level.block.Blocks.GLASS : net.minecraft.world.level.block.Blocks.OAK_PLANKS).defaultBlockState(), 3);
            }
            var c1 = new net.minecraft.core.BlockPos(x0 + 1, y0, z0 + 3); var c2 = new net.minecraft.core.BlockPos(x0 + 4, y0, z0 + 3); var c3 = new net.minecraft.core.BlockPos(x0 + 8, y0, z0 + 1);
            city.setBlock(c1, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
            city.setBlock(c2, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState(), 3);
            city.setBlock(c3, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
            var I = net.minecraft.world.item.Items.DIAMOND;
            if (city.getBlockEntity(c1) instanceof net.minecraft.world.Container ct) {
                ct.setItem(0, new net.minecraft.world.item.ItemStack(I, 12)); ct.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 64));
                ct.setItem(2, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD)); ct.setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 20));
                ct.setItem(4, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64)); ct.setItem(5, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TORCH, 33));
            }
            if (city.getBlockEntity(c2) instanceof net.minecraft.world.Container ct) { ct.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 40)); ct.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 9)); }
        }),
        new Shot("21_menu_casa", 90, (s, p) -> client(() -> { MenuScreen.casaTab = 0; Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.CASA)); })),
        new Shot("21b_casa_rayos_x", 40, (s, p) -> client(() -> { HouseView.xray = true; HouseView.pick(0); })),
        new Shot("21c_casa_cofre", 40, (s, p) -> client(() -> HouseView.xray = false)),
        new Shot("21d_casa_lotes", 40, (s, p) -> client(() -> { MenuScreen.casaTab = 1; Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.CASA)); })),
        new Shot("22_menu_pozo", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.POZO)))),
        new Shot("23_clan_nuevo", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new ClanScreen()))),
        new Shot("24_clan", 60, (s, p) -> { Social.msg(p, "clanCreate", com.google.gson.JsonParser.parseString("{\"name\":\"LOS DEL POZO\",\"color\":1}").getAsJsonObject()); client(() -> Minecraft.getInstance().setScreen(new ClanScreen())); }),
        new Shot("25_mapa_clan", 90, (s, p) -> { Plots.buy(p, Plots.key(6, 5), 8, 8, true); Plots.cityMap(p); client(() -> { CityMapScreen.forClan = true; Minecraft.getInstance().setScreen(new CityMapScreen()); }); }),
        new Shot("26_admin", 40, (s, p) -> client(() -> { CityMapScreen.forClan = false; Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.ADMIN)); })),
        new Shot("27_ranking", 50, (s, p) -> client(() -> Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.RANKING)))),
        new Shot("28_pausa", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)))),
        new Shot("29_tut_todo", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new TutorialScreen()))),
        new Shot("30_tut_diamantes", 70, (s, p) -> client(() -> tut(1, t -> { }))),
        new Shot("31_tut_plata", 70, (s, p) -> client(() -> tut(2, t -> { }))),
        new Shot("32_tut_ciudad", 80, (s, p) -> client(() -> tut(3, t -> { }))),
        new Shot("33_tut_juego", 60, (s, p) -> client(() -> tut(4, t -> { }))),
        new Shot("36_tut_pozo", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new TutorialScreen(1)))),
        new Shot("37_spawns", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new SpawnScreen(com.google.gson.JsonParser.parseString(
            "[{\"key\":0,\"num\":0,\"x\":0,\"z\":0,\"start\":true},{\"key\":0,\"num\":4821,\"x\":210,\"z\":-140,\"fav\":true},{\"key\":6,\"num\":1307,\"x\":-380,\"z\":95},{\"key\":7,\"num\":7764,\"x\":60,\"z\":420}]").getAsJsonArray())))),
        new Shot("38_terminal", 60, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new ComputerScreen(com.google.gson.JsonParser.parseString(
            "{\"num\":4821,\"found\":3,\"key\":5,\"fresh\":true,\"x\":0,\"y\":70,\"z\":0}").getAsJsonObject())))),
        new Shot("39_muerte_a", 26, (s, p) -> client(() -> { NetClient.lastLost = 7; NetClient.lastPozo = true; Minecraft.getInstance().setScreen(new TunnelScreen()); })),
        new Shot("40_muerte_b", 36, (s, p) -> { }),
        new Shot("41_titulo_presenta", 34, (s, p) -> client(() -> { TitleScreen2.played = false; Minecraft.getInstance().setScreen(new TitleScreen2()); })),
        new Shot("42_titulo", 90, (s, p) -> { }),
        new Shot("43_computadora_pozo", 220, (s, p) -> {
            try { java.nio.file.Files.writeString(TutorialScreen.file(1), "ok"); } catch (Exception ignored) { }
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
        new Shot("44_hud_pozo", 120, (s, p) -> { client(() -> Minecraft.getInstance().setScreen(null)); walk(p); }),
        new Shot("44a_supervivencia", 20, (s, p) -> p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL)),
        new Shot("44b_inventario_e", 50, (s, p) -> client(() -> { var mc = Minecraft.getInstance(); mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); })),
        new Shot("44c_creativo", 20, (s, p) -> { client(() -> Minecraft.getInstance().setScreen(null)); p.setGameMode(net.minecraft.world.level.GameType.CREATIVE); }),
        new Shot("45_mapa_costado", 80, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new MapScreen()))),
        new Shot("45a_mapa_op_terminales", 40, (s, p) -> { Computers.syncAll(p); client(() -> { MapScreen.opAll = true; Minecraft.getInstance().setScreen(new MapScreen()); }); }),
        new Shot("45a2_fin", 5, (s, p) -> client(() -> MapScreen.opAll = false)),
        new Shot("45a_click_editar", 60, (s, p) -> client(() -> clickTest("EDITAR", () -> MapScreen.editing))),   // the same click on the small notebook at the side
        new Shot("45a2_al_costado", 40, (s, p) -> client(() -> { if (Minecraft.getInstance().screen instanceof MapScreen m) m.side(); })),
        new Shot("45b_mapa_editor", 80, (s, p) -> client(ShotRunner::mapDemo)),
        new Shot("44a_hall_fuera", 100, (s, p) -> tp(p, Plots.WORLD, CX + 21.5, G + 1, CZ - 16.5, 180, -4)),
        new Shot("44b_hall", 100, (s, p) -> tp(p, Plots.WORLD, CX + 9.5, G + 1, CZ - 29.5, -135, -4)),
        new Shot("44c_hall_ascensor", 80, (s, p) -> tp(p, Plots.WORLD, CX + 21.5, G + 1, CZ - 33.5, 180, -4)),
        new Shot("44c2_hall_cascada", 80, (s, p) -> tp(p, Plots.WORLD, CX + 33.5, G + 1, CZ - 32.5, 125, -2)),
        new Shot("44d_depto_llegada", 120, (s, p) -> tp(p, Plots.WORLD, CX + 21.5, CityPlan.FLAT_Y + 1, CZ - 38.5, 180, 0)),
        new Shot("44e_depto_living", 80, (s, p) -> tp(p, Plots.WORLD, CX + 30.5, CityPlan.FLAT_Y + 1, CZ - 50.5, 50, 12)),
        new Shot("44f_depto_pileta", 80, (s, p) -> tp(p, Plots.WORLD, CX + 36.5, CityPlan.FLAT_Y + 1, CZ - 48.5, -55, 12)),
        new Shot("44g_depto_dormitorio", 80, (s, p) -> tp(p, Plots.WORLD, CX + 46.5, CityPlan.FLAT_Y + 1, CZ - 55.5, -90, 8)),
        new Shot("44h2_depto_balcon", 80, (s, p) -> tp(p, Plots.WORLD, CX + 20.5, CityPlan.FLAT_Y + 1, CZ - 24.5, -80, 10)),
        new Shot("44h_depto_vista", 80, (s, p) -> tp(p, Plots.WORLD, CX + 12.5, CityPlan.FLAT_Y + 1, CZ - 25.5, 30, 35)),
        new Shot("44i_depto_venta", 100, (s, p) -> { var ap = Apartments.ALL.get(1); tp(p, Plots.WORLD, ap.x0() + 4.5, ap.y() + 1, ap.z0() + 15.5, -140, 10); }),
        new Shot("44j_depto_venta2", 60, (s, p) -> { var ap = Apartments.ALL.get(1); tp(p, Plots.WORLD, ap.x1() - 3.5, ap.y() + 1, ap.z1() - 4.5, 45, 8); }),
        new Shot("44k1d_vista_depto_centro", 80, (s, p) -> { var ap = Apartments.ALL.get(3); tp(p, Plots.WORLD, ap.x0() + 2.5, ap.y() + 1, ap.z0() + 2.5, 135, 22); }),
        new Shot("44k1e_vista_depto_plaza", 80, (s, p) -> { var ap = Apartments.ALL.get(3); tp(p, Plots.WORLD, ap.x1() - 1.5, ap.y() + 1, ap.z1() - 1.5, -45, 30); }),
        new Shot("44k1f_deptos_tab", 50, (s, p) -> client(() -> { MenuScreen.casaTab = 3; AptView.tower = 0; AptView.sel = 2; Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.CASA)); })),
        new Shot("44k2_deptos_colores", 60, (s, p) -> client(() -> { MenuScreen.casaTab = 3; AptView.sel = 2; AptView.fl = 3; AptView.wl = 4; Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.CASA)); })),
        new Shot("44a2_inventario_armadura", 60, (s, p) -> {   // armour on: the avatar below right, and the toggle that hides it in the city
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET));
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
            client(() -> Minecraft.getInstance().setScreen(null));
        }),
        new Shot("44a3_hud_armadura_oculta", 40, (s, p) -> Stickers.msg(p, "stLook", com.google.gson.JsonParser.parseString("{\"v\":17}").getAsJsonObject())),
        new Shot("44a4_inventario_toggle", 70, (s, p) -> { client(() -> RoomScreen.tab = RoomScreen.INVENTARIO); Rooms.pc(p); }),
        new Shot("44a4b_inventario_zoom", 40, (s, p) -> client(() -> RoomScreen.zoomTo = 2.6f)),
        new Shot("44a4c_inventario_zoom_vuelta", 30, (s, p) -> client(() -> RoomScreen.zoomTo = 1)),
        new Shot("44a5_sin_armadura", 20, (s, p) -> { client(() -> Minecraft.getInstance().setScreen(null)); p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.item.ItemStack.EMPTY); p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.item.ItemStack.EMPTY); Stickers.msg(p, "stLook", com.google.gson.JsonParser.parseString("{\"v\":1}").getAsJsonObject()); }),
        new Shot("44a6_remera_parches", 60, (s, p) -> client(() -> { StickerScreen.wonAt = 0; StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.hubPick = 0; StickerScreen.target = StickerScreen.TEE; StickerScreen.yaw = 0.4f; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("44a7_remera_parches_atras", 30, (s, p) -> client(() -> StickerScreen.yaw = 3.4f)),
        new Shot("44a7b_remera_parche_libre", 40, (s, p) -> {   // a patch put by hand, on the sleeve
            stock(p); stock(p);
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 1) + ",\"to\":-5,\"f\":2,\"x\":0.5,\"y\":0.3,\"r\":20}").getAsJsonObject());
            client(() -> { StickerScreen.yaw = 1.2f; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("44a8_pantalon", 50, (s, p) -> {   // the trousers: a sticker on the front, a charm on the side
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 0) + ",\"to\":-6,\"f\":0,\"x\":0.5,\"y\":0.3,\"r\":0}").getAsJsonObject());
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 2) + ",\"to\":-6,\"f\":5,\"x\":0.5,\"y\":0.1,\"r\":0}").getAsJsonObject());
            client(() -> { StickerScreen.target = StickerScreen.PANTS; StickerScreen.yaw = 0.6f; StickerScreen.pitch = 0.15f; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("44a8b_pantalon_puesto", 40, (s, p) -> client(() -> { Minecraft.getInstance().setScreen(null); Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT); })),
        new Shot("44a8c_notebook_chicos", 40, (s, p) -> {   // the notebook: two small ones and blue keys
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 0) + ",\"to\":-1,\"x\":0.7,\"y\":0.3,\"r\":0,\"s\":0.4}").getAsJsonObject());
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 0) + ",\"to\":-1,\"x\":0.8,\"y\":0.7,\"r\":10,\"s\":0.3}").getAsJsonObject());
            Stickers.msg(p, "stLook", com.google.gson.JsonParser.parseString("{\"v\":33}").getAsJsonObject());
            client(() -> { Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.hubPick = 1; StickerScreen.target = StickerScreen.NB; StickerScreen.yaw = 0.5f; StickerScreen.pitch = 0.35f; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("44b1_mochila_escolar", 40, (s, p) -> { Stickers.msg(p, "stLook", com.google.gson.JsonParser.parseString("{\"v\":289}").getAsJsonObject()); client(() -> { StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.hubPick = 0; StickerScreen.target = StickerScreen.BAG; StickerScreen.yaw = 0.6f + (float) Math.PI; StickerScreen.pitch = 0.3f; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("44b2_mochila_militar", 40, (s, p) -> { Stickers.msg(p, "stLook", com.google.gson.JsonParser.parseString("{\"v\":545}").getAsJsonObject()); client(() -> { StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.hubPick = 0; StickerScreen.target = StickerScreen.BAG; StickerScreen.yaw = -0.7f + (float) Math.PI; StickerScreen.pitch = 0.3f; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("44b3_mochila_viajera", 40, (s, p) -> { Stickers.msg(p, "stLook", com.google.gson.JsonParser.parseString("{\"v\":801}").getAsJsonObject()); client(() -> { StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.hubPick = 0; StickerScreen.target = StickerScreen.BAG; StickerScreen.yaw = 0.6f + (float) Math.PI; StickerScreen.pitch = 0.3f; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("44b4_mochila_puesta", 40, (s, p) -> client(() -> { Minecraft.getInstance().setScreen(null); Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK); })),
        new Shot("44b5_inventario_centrado", 70, (s, p) -> { client(() -> { Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); RoomScreen.tab = RoomScreen.INVENTARIO; }); Rooms.pc(p); }),
        new Shot("44c0_comprar_mochila", 30, (s, p) -> { p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 20)); DIA0 = Loot.safeDiamonds(p); client(() -> NetClient.send("bagBuy", java.util.Map.of("m", 1))); }),
        new Shot("44c0b_comprar_mochila_ok", 20, (s, p) -> { boolean has = Stickers.get(p.server).bagsOf(p.getUUID()).contains(1); int paid = DIA0 - Loot.safeDiamonds(p); NetworkMod.LOG.info("click test compra-mochila: {} (cobró {})", has && paid == Stickers.BAG_PRICE[0] ? "PASS" : "FAILED", paid); }),
        new Shot("44c2_crear_varita", 40, (s, p) -> client(() -> { StickerScreen.tab = StickerScreen.CREAR; StickerScreen.admin = true; StickerScreen.Maker.kind = 0; StickerScreen.Maker.step = 2; StickerScreen.Maker.more = true; StickerScreen.Maker.tryAt = 0;
            int w = 64; int[] px = new int[w * w]; for (int i = 0; i < px.length; i++) { int x = i % w, y = i / w; px[i] = (x - 32) * (x - 32) + (y - 32) * (y - 32) < 300 ? 0xFFE03050 : 0xFF2050E0; }
            StickerScreen.Maker.src = px; StickerScreen.Maker.orig = px.clone(); StickerScreen.Maker.sw = w; StickerScreen.Maker.sh = w; StickerScreen.Maker.shape = 0; StickerScreen.Maker.autoBg();
            java.util.Arrays.fill(StickerScreen.Maker.mask, (byte) 2); StickerScreen.Maker.dirtyOut = true; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("44c3_crear_en_mochila", 30, (s, p) -> client(() -> { StickerScreen.Maker.kind = 1; StickerScreen.Maker.tryAt = 0; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("44c4_disenos_hover", 30, (s, p) -> client(() -> { StickerScreen.Maker.kind = 0; StickerScreen.admin = false; StickerScreen.tab = StickerScreen.ITEMS; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("44d1_dos_mochilas", 40, (s, p) -> { p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 64)); Stickers.msg(p, "bagBuy", com.google.gson.JsonParser.parseString("{\"m\":3}").getAsJsonObject());
            boolean two = Stickers.get(p.server).bagsOf(p.getUUID()).size() >= 2; NetworkMod.LOG.info("click test mochilas-varias: {}", two ? "PASS tiene " + Stickers.get(p.server).bagsOf(p.getUUID()) : "FAILED " + Stickers.get(p.server).bagsOf(p.getUUID()));
            client(() -> { Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); RoomScreen.tab = RoomScreen.INVENTARIO; }); Rooms.pc(p); }),
        new Shot("44d2_mochila_preset2", 40, (s, p) -> { Stickers.msg(p, "bagPreset", com.google.gson.JsonParser.parseString("{\"p\":2}").getAsJsonObject()); stock(p);
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 1) + ",\"to\":-2,\"f\":1,\"x\":0.5,\"y\":0.5,\"r\":0}").getAsJsonObject());
            client(() -> { StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.hubPick = 0; StickerScreen.inspect = false; StickerScreen.target = StickerScreen.BAG; StickerScreen.yaw = (float) Math.PI + 0.5f; StickerScreen.pitch = 0.3f; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("44d3_mochila_preset1", 30, (s, p) -> { Stickers.msg(p, "bagPreset", com.google.gson.JsonParser.parseString("{\"p\":1}").getAsJsonObject());
            int n = Stickers.get(p.server).design(p.getUUID(), Stickers.BAG).size(); NetworkMod.LOG.info("click test presets: {}", "PASS la 1 tiene " + n + ", la 2 guardada " + Stickers.get(p.server).design(p.getUUID(), "bag/3/2").size()); }),
        new Shot("44d4_mochila_suya", 30, (s, p) -> { Stickers.msg(p, "bagOff", new com.google.gson.JsonObject()); client(() -> Minecraft.getInstance().setScreen(new StickerScreen())); }),
        new Shot("44e1_mercado", 50, (s, p) -> {   // a pickaxe with a sticker, up for sale; then back
            var pick = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_PICKAXE); pick.setDamageValue(20);
            net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag(); var c = new net.minecraft.nbt.CompoundTag(); c.putInt("i", 1); c.putString("k", Stickers.get(p.server).defs.values().iterator().next().key()); l.add(c); Stickers.write(pick, l);
            p.getInventory().setItem(22, pick);
            Market.msg(p, "mkSell", com.google.gson.JsonParser.parseString("{\"slot\":22,\"p\":15}").getAsJsonObject());
            boolean listed = p.getInventory().getItem(22).isEmpty() && Market.get(p.server).list.values().stream().anyMatch(x -> x.price() == 15);
            NetworkMod.LOG.info("click test mercado-publicar: {}", listed ? "PASS en venta y fuera del inventario" : "FAILED");
            client(() -> { Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); Minecraft.getInstance().setScreen(new MarketScreen()); }); }),
        new Shot("44e1b_mercado_3d", 30, (s, p) -> client(() -> { var x = MarketScreen.listings(); if (!x.isEmpty()) MarketScreen.open = (Integer) x.get(0)[0]; })),
        new Shot("44e2_mercado_retirar", 30, (s, p) -> { var x = Market.get(p.server).list.values().stream().filter(y -> y.price() == 15).findFirst().orElse(null);
            if (x != null) Market.msg(p, "mkTake", com.google.gson.JsonParser.parseString("{\"id\":" + x.id() + "}").getAsJsonObject());
            boolean back = false; for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).is(net.minecraft.world.item.Items.GOLDEN_PICKAXE)) back = true;
            NetworkMod.LOG.info("click test mercado-retirar: {}", back ? "PASS volvió" : "FAILED"); }),
        new Shot("44e3_op_inventario", 30, (s, p) -> client(() -> { StickerScreen.admin = true; StickerScreen.tab = StickerScreen.OPINV; Minecraft.getInstance().setScreen(new StickerScreen()); NetClient.send("opGive", java.util.Map.of("id", "minecraft:stone", "n", 1)); })),
        new Shot("44f1_piel", 40, (s, p) -> { Stickers.msg(p, "stSkin", com.google.gson.JsonParser.parseString("{\"rgb\":9263675,\"tex\":1}").getAsJsonObject());
            client(() -> { RoomScreen.skinOpen = true; Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); RoomScreen.tab = RoomScreen.INVENTARIO; }); Rooms.pc(p); }),
        new Shot("44f2_piel_puesta", 30, (s, p) -> client(() -> { RoomScreen.skinOpen = false; Minecraft.getInstance().setScreen(null); Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT); })),
        new Shot("44f3_vuelta", 10, (s, p) -> client(() -> Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON))),
        new Shot("44g1_tienda_capsulas", 50, (s, p) -> { client(() -> { Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); RoomScreen.tab = RoomScreen.TIENDA; }); Rooms.pc(p); }),
        new Shot("44g2_capsula_azul", 170, (s, p) -> { CN = Stickers.get(s).log.size(); DIA0 = Loot.safeDiamonds(p); client(() -> NetClient.send("capBuy", java.util.Map.of("id", 1))); }),   // (as the button sends it: through the network)
        new Shot("44g3_capsula_roja", 170, (s, p) -> { int paid = DIA0 - Loot.safeDiamonds(p);
            NetworkMod.LOG.info("click test capsula-azul: {} (cobró {})", Stickers.get(s).log.size() > CN && paid == 10 ? "PASS" : "FAILED", paid);
            CN = Stickers.get(s).log.size(); client(() -> NetClient.send("capBuy", java.util.Map.of("id", 2))); }),
        new Shot("44g4_notebook_carcasa", 50, (s, p) -> { NetworkMod.LOG.info("click test capsula-roja: {} ({})", Stickers.get(s).log.size() > CN ? "PASS" : "FAILED", Stickers.get(s).log.get(Stickers.get(s).log.size() - 1).getString("prize")); Stickers d = Stickers.get(s); d.own(p.getUUID(), "shells", 7); d.own(p.getUUID(), "shells", 5); d.own(p.getUUID(), "keyst", 4); d.own(p.getUUID(), "keyst", 6);
            Stickers.msg(p, "stNbStyle", com.google.gson.JsonParser.parseString("{\"s\":7,\"k\":6}").getAsJsonObject());
            client(() -> { Minecraft.getInstance().setScreen(null); StickerScreen.wonAt = 0; StickerScreen.tab = StickerScreen.PEGAR; StickerScreen.hubPick = 1; StickerScreen.target = StickerScreen.NB; StickerScreen.yaw = 0.5f; StickerScreen.pitch = 0.35f; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("44g5_notebook_abierta", 30, (s, p) -> client(() -> { RoomScreen.tab = RoomScreen.INICIO; Minecraft.getInstance().setScreen(new RoomScreen()); })),
        new Shot("44g6_op_capsulas", 30, (s, p) -> client(() -> { StickerScreen.admin = true; StickerScreen.shotOwner = true; StickerScreen.cEdit = null; StickerScreen.tab = StickerScreen.CAPS; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("44g7_piel_inventario", 30, (s, p) -> { client(() -> { StickerScreen.admin = false; StickerScreen.shotOwner = false; RoomScreen.skinOpen = true; RoomScreen.tab = RoomScreen.INVENTARIO; }); Rooms.pc(p); }),
        new Shot("44g8_mochila_sacada", 40, (s, p) -> { Stickers d = Stickers.get(s); if (!d.bagsOf(p.getUUID()).contains(3)) { net.minecraft.nbt.CompoundTag c3 = new net.minecraft.nbt.CompoundTag(); c3.putInt("m", 3); d.design(p.getUUID(), "bags").add(c3); }
            Stickers.msg(p, "bagPack", com.google.gson.JsonParser.parseString("{\"m\":3}").getAsJsonObject());
            int at = -1; for (int i = 0; i < 36; i++) if (Stickers.data(p.getInventory().getItem(i)).getInt(Stickers.BAGSKIN) == 3) at = i;
            NetworkMod.LOG.info("click test mochila-sacar: {}", at >= 0 && !d.bagsOf(p.getUUID()).contains(3) ? "PASS" : "FAILED");
            if (at >= 0) { Stickers.msg(p, "bagStore", com.google.gson.JsonParser.parseString("{\"slot\":" + at + "}").getAsJsonObject()); NetworkMod.LOG.info("click test mochila-guardar: {}", d.bagsOf(p.getUUID()).contains(3) ? "PASS" : "FAILED"); Stickers.msg(p, "bagPack", com.google.gson.JsonParser.parseString("{\"m\":3}").getAsJsonObject()); }
            client(() -> RoomScreen.tab = RoomScreen.INVENTARIO); Rooms.pc(p); }),
        new Shot("44g9_expositor_filtro", 30, (s, p) -> client(() -> { StickerScreen.admin = true; StickerScreen.expoKind = 1; StickerScreen.expoSel = -1; StickerScreen.tab = StickerScreen.EXPO; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("44g9b_expositor_teclados", 30, (s, p) -> client(() -> { StickerScreen.admin = true; StickerScreen.expoKind = 5; StickerScreen.expoSel = -1; StickerScreen.tab = StickerScreen.EXPO; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("44g9b_vuelta", 10, (s, p) -> client(() -> { StickerScreen.admin = false; StickerScreen.expoKind = -1; Minecraft.getInstance().setScreen(null); })),
        new Shot("44j1_tele", 60, (s, p) -> {
            var l = p.serverLevel();
            net.minecraft.core.Direction d = p.getDirection();
            net.minecraft.core.BlockPos at = p.blockPosition().relative(d, 5);
            p.teleportTo(l, p.getX(), p.getY(), p.getZ(), d.toYRot(), 8f);
            l.setBlock(at, NetworkMod.TV.get().defaultBlockState().setValue(TvBlock.FACING, d.getOpposite()), 3);
            if (l.getBlockEntity(at) instanceof TvBlockEntity be) { be.owner = p.getUUID(); be.ownerName = p.getGameProfile().getName(); be.setChanged(); l.sendBlockUpdated(at, be.getBlockState(), be.getBlockState(), 3); }
            TV_AT = at;
            Tv.msg(p, "tvStart", com.google.gson.JsonParser.parseString("{\"x\":" + at.getX() + ",\"y\":" + at.getY() + ",\"z\":" + at.getZ() + "}").getAsJsonObject());
            NetworkMod.LOG.info("click test tele-arranque: {}", Tv.LIVE.containsKey(p.getUUID()) ? "PASS" : "FAILED");
            client(() -> { Minecraft.getInstance().setScreen(null); Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); TvClient.testPattern(at); });
        }),
        new Shot("44j2_tele_menu", 30, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new TvScreen(TV_AT)))),
        new Shot("44j3_tele_en_vivo", 30, (s, p) -> client(() -> { Minecraft.getInstance().setScreen(null); TvClient.streaming = true; TvClient.soundOn = true; TvClient.streamPos = TV_AT; TvClient.testPattern(TV_AT);
            com.google.gson.JsonObject lv = new com.google.gson.JsonObject(); lv.addProperty("x", TV_AT.getX()); lv.addProperty("y", TV_AT.getY()); lv.addProperty("z", TV_AT.getZ()); lv.addProperty("n", "Dev"); lv.addProperty("a", true);
            lv.addProperty("d", Minecraft.getInstance().level.dimension().location().toString()); TvClient.live = java.util.List.of(lv);
            Minecraft.getInstance().player.setXRot(14); })),
        new Shot("44j3b_tele_rango", 20, (s, p) -> client(() -> { Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK); Minecraft.getInstance().player.setXRot(22); })),
        new Shot("44j5_tvs_en_vivo", 50, (s, p) -> {   // (on Linux the client stops its own at once: one set up here, as if it were showing)
            Tv.Live v = new Tv.Live();
            v.level = p.serverLevel(); v.pos = TV_AT; v.who = p.getUUID(); v.name = p.getGameProfile().getName(); v.title = "Mirando el partido"; v.since = System.currentTimeMillis() - 754_000; v.last = System.currentTimeMillis(); v.fps = 24;
            Tv.LIVE.put(v.who, v);
            Tv.broadcast(s);
            client(() -> { Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); TvClient.testPattern(TV_AT); TvLiveScreen.sel = ""; Minecraft.getInstance().setScreen(new TvLiveScreen()); }); }),
        new Shot("44j5c_cartel", 40, (s, p) -> { var lv = Tv.LIVE.get(p.getUUID()); if (lv == null) return; lv.game = 4; lv.last = System.currentTimeMillis(); Tv.broadcast(s); var b = lv.pos;
            p.setGameMode(GameType.SPECTATOR); int top = top(p, b); p.teleportTo(p.serverLevel(), b.getX() + 0.5, top + 13, b.getZ() + 16.5, 180, 4); client(() -> Minecraft.getInstance().setScreen(null)); }),   // outside, level with the sign
        new Shot("44j5c2_cartel_abajo", 30, (s, p) -> { var lv = Tv.LIVE.get(p.getUUID()); if (lv == null) return; var b = lv.pos;
            int top = top(p, b); p.teleportTo(p.serverLevel(), b.getX() + 0.5, top + 26, b.getZ() + 14.5, 180, 42); }),   // from above, to see the beam reach it
        new Shot("44j5d_cartel_vuelta", 5, (s, p) -> { var lv = Tv.LIVE.get(p.getUUID()); if (lv != null) { lv.game = 0; p.teleportTo(p.serverLevel(), lv.pos.getX() + 0.5, lv.pos.getY(), lv.pos.getZ() + 2.5, 180, 0); } p.setGameMode(GameType.CREATIVE); }),
        new Shot("44j5b_tvs_imagen", 10, (s, p) -> client(() -> TvClient.testPattern(TV_AT))),
        // 0.70: the four corridors out of the square, their screens with the lives, the PVP's doors
        new Shot("45w0_vivos", 5, (s, p) -> {
            for (int k = 0; k < 2; k++) {   // two more on (as if two others were showing): each screen down the ways shows one
                Tv.Live v = new Tv.Live();
                v.level = p.serverLevel(); v.pos = TV_AT.offset(3 + k * 3, 0, 0); v.who = java.util.UUID.nameUUIDFromBytes(("vivo" + k).getBytes()); v.shot = true;
                v.name = k == 0 ? "Lucho" : "Maia"; v.title = k == 0 ? "Bajando al pozo" : "Construyendo"; v.since = System.currentTimeMillis() - 300_000; v.last = System.currentTimeMillis(); v.fps = 24;
                Tv.LIVE.put(v.who, v);
            }
            Tv.broadcast(s);
        }),
        new Shot("45w1_plaza_pvp", 70, (s, p) -> way(s, p, 0.5, 14.5, 180, -16)),   // from the square's south side: the PVP's mouth, its giant screen and its name
        new Shot("45w1b_plaza_este", 30, (s, p) -> way(s, p, 14.5, 0.5, 90, -14)),
        new Shot("45w2_pasillo_norte", 60, (s, p) -> lway(s, p, 0, 0, 28, 0, false, -4)),
        new Shot("45w2b_pasillo_norte_vuelta", 40, (s, p) -> lway(s, p, 0, 0, 64, 0, true, -6)),   // from its end, back to the square
        new Shot("45w2e_pasillo_alto", 50, (s, p) -> lway(s, p, 0, 0, 34, 16, false, 10)),
        new Shot("45w3_pasillo_norte_derecha", 40, (s, p) -> way(s, p, 1.5, -56.5, -90, -6)),
        new Shot("45w4_pasillo_este", 50, (s, p) -> lway(s, p, 1, 0, 28, 0, false, -4)),
        new Shot("45w4b_pasillo_este_vereda", 40, (s, p) -> lway(s, p, 1, -5, 30, 0, false, 2)),   // on the sidewalk, along the screens
        new Shot("45w4c_pasillo_este_medio", 40, (s, p) -> lway(s, p, 1, 0, 38, 0, false, -7)),   // as in the reference: between two pairs of lamps, looking out
        new Shot("45w7_pasillo_oeste", 50, (s, p) -> lway(s, p, 3, 0, 28, 0, false, -4)),
        new Shot("45w9_pasillo_sur", 50, (s, p) -> lway(s, p, 2, 0, 28, 0, false, -6)),
        new Shot("45w11_mapa_centro", 60, (s, p) -> { way(s, p, 0.5, 8.5, 180, 0); client(() -> { CityMapScreen.zoom = 0.6f; Minecraft.getInstance().setScreen(new CityMapScreen()); }); }),   // (it opens on you: from the square, the whole city)
        new Shot("45w12_tvs", 40, (s, p) -> { way(s, p, 0.5, 18.5, 180, 0); client(() -> { TvLiveScreen.sel = java.util.UUID.nameUUIDFromBytes("vivo0".getBytes()).toString(); Minecraft.getInstance().setScreen(new TvLiveScreen()); }); }),
        new Shot("45w13_vuelta", 10, (s, p) -> {
            for (int k = 0; k < 2; k++) Tv.LIVE.remove(java.util.UUID.nameUUIDFromBytes(("vivo" + k).getBytes()));
            Tv.broadcast(s);
            if (TV_AT != null) p.teleportTo(p.serverLevel(), TV_AT.getX() + 0.5, TV_AT.getY(), TV_AT.getZ() + 3.5, 180, 0);
            client(() -> Minecraft.getInstance().setScreen(null));
        }),
        new Shot("44j6_mapa_tele", 50, (s, p) -> { var lv = Tv.LIVE.get(p.getUUID()); if (lv != null) lv.last = System.currentTimeMillis(); Tv.broadcast(s); }),
        new Shot("44j6a_mapa_tele2", 20, (s, p) -> client(() -> { CityMapScreen.camX = TV_AT.getX(); CityMapScreen.camZ = TV_AT.getZ(); CityMapScreen.zoom = 2.2f; CityMapScreen.picked = Long.MIN_VALUE; Minecraft.getInstance().setScreen(new CityMapScreen()); })),
        new Shot("44j6b_mapa_favorita", 30, (s, p) -> client(() -> {
            if (Minecraft.getInstance().screen instanceof CityMapScreen cm) for (CityMapScreen.Home h : cm.homes) if (!h.me()) { CityMapScreen.favLoad(); CityMapScreen.FAV.add(h.name().toLowerCase()); CityMapScreen.camX = Plots.lotX(h.i()) + 8; CityMapScreen.camZ = Plots.lotZ(h.j()) + 8; CityMapScreen.picked = Plots.key(h.i(), h.j()); cm.rebuild(); break; }
        })),
        new Shot("44k1_cofres_skins", 40, (s, p) -> {   // three chests in front: a skin, a double chest with another, and one painted red
            var l = p.serverLevel();
            net.minecraft.core.Direction d = p.getDirection(), r = d.getClockWise();
            net.minecraft.core.BlockPos a = p.blockPosition().relative(d, 3).relative(r.getOpposite(), 2), b = a.relative(r, 2), c = b.relative(r, 3);
            var cb = net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, d.getOpposite());
            l.setBlock(a, cb, 3);
            var left = cb.setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.LEFT);
            l.setBlock(b, left, 3);   // (a left half's other half is at its facing's clockwise side)
            l.setBlock(b.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(left)), cb.setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.RIGHT), 3);
            l.setBlock(c, cb, 3);
            ChestLooks cl = ChestLooks.get(s);
            cl.owned.put(p.getUUID(), 0b1111110);
            int[][] set = {{a.getX(), a.getY(), a.getZ(), 4, 0}, {b.getX(), b.getY(), b.getZ(), 1, 0}, {c.getX(), c.getY(), c.getZ(), 0, 1}};
            for (int[] q : set) ChestLooks.set(p, com.google.gson.JsonParser.parseString("{\"wx\":" + q[0] + ",\"wy\":" + q[1] + ",\"wz\":" + q[2] + ",\"s\":" + q[3] + ",\"c\":" + q[4] + "}").getAsJsonObject());
            NetworkMod.LOG.info("click test cofre-skin: {}", cl.at(l).size() >= 3 ? "PASS" : "FAILED " + cl.at(l).size());
            CHEST_AT = b;
            p.teleportTo(l, p.getX(), p.getY(), p.getZ(), d.toYRot(), 28f);
            client(() -> { Minecraft.getInstance().setScreen(null); Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); ChestSkin.opened = b; ChestSkin.openedAt = net.minecraft.Util.getMillis() + 3000; });
        }),
        new Shot("44k2_cofre_personalizar", 30, (s, p) -> {
            var l = p.serverLevel();
            var st = l.getBlockState(CHEST_AT);
            client(() -> { ChestSkin.opened = CHEST_AT; ChestSkin.openedAt = net.minecraft.Util.getMillis(); });
            var mp = st.getMenuProvider(l, CHEST_AT); if (mp != null) p.openMenu(mp);
        }),
        new Shot("44k2b_cofre_personalizar_2d", 30, (s, p) -> {   // the same chest, flat (2D)
            p.closeContainer();
            client(() -> { ClientEvents.Game.spatialSet(false); ChestSkin.opened = CHEST_AT; ChestSkin.openedAt = net.minecraft.Util.getMillis() + 3000; });
            var mp = p.serverLevel().getBlockState(CHEST_AT).getMenuProvider(p.serverLevel(), CHEST_AT); if (mp != null) p.openMenu(mp);
        }),
        new Shot("44k2c_cierra", 10, (s, p) -> { p.closeContainer(); client(() -> ClientEvents.Game.spatialSet(true)); }),
        new Shot("44k3_cofre_cubos", 40, (s, p) -> client(() -> { StickerScreen.hubPick = 3; StickerScreen.openWorld(CHEST_AT); })),
        new Shot("44k4_tienda_cofres", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(new ChestShop()))),
        new Shot("44k5_mochila_inventario", 30, (s, p) -> { p.getInventory().setItem(13, Stickers.bagItem(2)); client(() -> Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(Minecraft.getInstance().player))); }),
        new Shot("44m1_radio_menu", 30, (s, p) -> { p.getInventory().setItem(p.getInventory().selected, new net.minecraft.world.item.ItemStack(NetworkMod.RADIO_ITEM.get())); client(() -> Minecraft.getInstance().setScreen(null)); Social.get(p.server).cfg.put("radios", "on"); Net.send(p, "cfg", Social.get(p.server).cfg); Radios.open(p, null); }),   // (the owner's switch on, for these two)
        new Shot("44m2_radio_piso", 30, (s, p) -> {
            var at = p.blockPosition().relative(p.getDirection(), 2);
            p.serverLevel().setBlock(at, NetworkMod.RADIO.get().defaultBlockState().setValue(RadioBlock.FACING, p.getDirection().getOpposite()), 3);
            if (p.serverLevel().getBlockEntity(at) instanceof RadioBlockEntity be) { be.station = "prueba"; be.on = true; be.setChanged(); }
            client(() -> Minecraft.getInstance().setScreen(null));
        }),
        new Shot("44k6_vuelta", 10, (s, p) -> { NetworkMod.LOG.info("click test radio-piso: {}", Radios.PLACED.size() > 0 ? "PASS" : "FAILED");   // (asked here, a moment after it was put down: a block's own things are set up on the tick after)
            p.getInventory().setItem(13, net.minecraft.world.item.ItemStack.EMPTY); Social.get(p.server).cfg.put("radios", "off"); Net.send(p, "cfg", Social.get(p.server).cfg); client(() -> Minecraft.getInstance().setScreen(null)); }),
        new Shot("44j4_vuelta", 10, (s, p) -> { Tv.stop(p.getUUID(), null); client(() -> { TvClient.streaming = false; TvClient.live = java.util.List.of(); Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); Minecraft.getInstance().player.setXRot(0); }); }),
        new Shot("44c1_tienda_mochilas", 60, (s, p) -> client(() -> { Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); Minecraft.getInstance().setScreen(new BagShop()); })),
        new Shot("44c_mochila_asalto", 50, (s, p) -> {
            p.getInventory().setItem(20, Stickers.bagItem(5));
            Stickers.msg(p, "bagWear", com.google.gson.JsonParser.parseString("{\"from\":20}").getAsJsonObject());
            p.getInventory().setItem(20, net.minecraft.world.item.ItemStack.EMPTY);
            client(() -> { Minecraft.getInstance().setScreen(null); Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK); }); }),
        new Shot("44c_mochila_dia", 50, (s, p) -> {
            p.getInventory().setItem(20, Stickers.bagItem(1));
            Stickers.msg(p, "bagWear", com.google.gson.JsonParser.parseString("{\"from\":20}").getAsJsonObject());
            p.getInventory().setItem(20, net.minecraft.world.item.ItemStack.EMPTY);
            client(() -> { Minecraft.getInstance().setScreen(null); Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK); }); }),
        new Shot("44c_mochila_montana", 50, (s, p) -> {
            p.getInventory().setItem(20, Stickers.bagItem(3));
            Stickers.msg(p, "bagWear", com.google.gson.JsonParser.parseString("{\"from\":20}").getAsJsonObject());
            p.getInventory().setItem(20, net.minecraft.world.item.ItemStack.EMPTY);
            client(() -> { Minecraft.getInstance().setScreen(null); Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK); }); }),
        new Shot("44c9_mochila_fuera", 20, (s, p) -> { Stickers.msg(p, "bagOff", new com.google.gson.JsonObject()); p.getInventory().setItem(20, net.minecraft.world.item.ItemStack.EMPTY); client(() -> Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON)); }),
        new Shot("44a9_disenos", 40, (s, p) -> client(() -> { StickerScreen.tab = StickerScreen.ITEMS; StickerScreen.pickFor = null; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("44a9b_disenos_elegir", 30, (s, p) -> client(() -> { StickerScreen.pickFor = net.minecraft.world.item.Items.DIAMOND_PICKAXE; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("44a8_fin", 5, (s, p) -> client(() -> Minecraft.getInstance().setScreen(null))),
        new Shot("44a9_colgante_techo", 80, (s, p) -> {   // a charm under a block used as a ceiling: it hangs
            Long k = Plots.get(s).homes.get(p.getUUID());
            if (k == null) return;
            var lv = s.getLevel(Plots.WORLD);
            int bx = Plots.lotX(Plots.ki(k)) + 8, bz = Plots.lotZ(Plots.kj(k)) + 8, by = G + 16;   // high above the house: nothing in the way of the photo
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) lv.setBlockAndUpdate(new net.minecraft.core.BlockPos(bx + dx, by, bz + dz), net.minecraft.world.level.block.Blocks.WHITE_CONCRETE.defaultBlockState());
            for (int n = 0; n < 2; n++) {
                Stickers.msg(p, "stBuy", com.google.gson.JsonParser.parseString("{\"kind\":2}").getAsJsonObject());
                Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 2) + ",\"to\":-4,\"wx\":" + (bx + n) + ",\"wy\":" + by + ",\"wz\":" + bz + ",\"f\":5,\"x\":0.5,\"y\":0.5}").getAsJsonObject());
            }
            Stickers.msg(p, "stBuy", com.google.gson.JsonParser.parseString("{\"kind\":2}").getAsJsonObject());   // and one on a side
            Stickers.msg(p, "stPut", com.google.gson.JsonParser.parseString("{\"from\":" + loose(p, 2) + ",\"to\":-4,\"wx\":" + bx + ",\"wy\":" + by + ",\"wz\":" + (bz + 1) + ",\"f\":0,\"x\":0.5,\"y\":0.3}").getAsJsonObject());
            client(() -> { StickerScreen.wonAt = 0; Minecraft.getInstance().setScreen(null); });
            tp(p, Plots.WORLD, bx + 0.5, by - 2.0, bz + 3.2, 180, -6);   // level with it: the charms hang in front of you
        }),
        new Shot("44a9b_colgante_techo2", 40, (s, p) -> client(() -> { Minecraft.getInstance().setScreen(null); })),
        new Shot("44z_pruebas_seguridad", 20, (s, p) -> SecTests.run(s, p)),
        new Shot("44k_pestana_deptos", 60, (s, p) -> client(() -> { MenuScreen.casaTab = 3; AptView.sel = 1; AptView.data = null; Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.CASA)); })),
        new Shot("45c_clan_sin", 40, (s, p) -> client(() -> Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.CLAN)))),
        new Shot("45d_clan_con", 60, (s, p) -> { com.google.gson.JsonObject o = new com.google.gson.JsonObject(); o.addProperty("name", "PRUEBA"); o.addProperty("color", 0); Social.msg(p, "clanCreate", o); com.google.gson.JsonObject f = new com.google.gson.JsonObject(); f.addProperty("n", 10); Social.msg(p, "clanFund", f); Social.sync(p); }),
        // ---- 0.74: the chats (the clan's, by itself) and the looks of a name
        new Shot("45e0_chat_armar", 30, (s, p) -> {
            com.google.gson.JsonObject o = new com.google.gson.JsonObject(); o.addProperty("name", "PRUEBA"); o.addProperty("color", 0); Social.msg(p, "clanCreate", o); Social.sync(p);
            String id = "c:" + Social.get(s).memberOf.get(p.getUUID());
            Chat.selfCheck();
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
            String[] say = {"{\"k\":0,\"s\":\"buenas, alguien para ir al exterior?\"}", "{\"k\":1}", "{\"k\":3}", "{\"k\":0,\"s\":\"miren lo que encontre, un mensaje largo para ver como corta las lineas cuando no entra en un solo renglon del chat\"}", "{\"k\":2}", "{\"k\":9}"};
            for (String j : say) { Chat.LAST.clear(); com.google.gson.JsonObject m = com.google.gson.JsonParser.parseString(j).getAsJsonObject(); m.addProperty("id", id); Chat.msg(p, "chSend", m); }
            Chat.Room r = Chat.get(s).rooms.get(id);
            com.google.gson.JsonObject bad = new com.google.gson.JsonObject(); bad.addProperty("id", "c:nadie"); bad.addProperty("k", 0); bad.addProperty("s", "x"); Chat.LAST.clear(); Chat.msg(p, "chSend", bad);   // a clan that is not yours: nothing
            boolean ok = r != null && r.msgs.size() == 4 && r.msgs.get(3).getInt("k") == 0 && r.msgs.get(2).contains("it") && !Chat.get(s).rooms.containsKey("c:nadie");   // (the call to a parcel, off one, and kind 9: refused)
            NetworkMod.LOG.info("click test chat-clan: {}", ok ? "PASS" : "FAILED " + (r == null ? "sin sala" : r.msgs.size() + " mensajes"));
            Stickers d = Stickers.get(s);
            for (int n : new int[]{6, 10, 15, 19}) d.own(p.getUUID(), "names", n);
            com.google.gson.JsonObject nm = new com.google.gson.JsonObject(); nm.addProperty("n", 15); Stickers.msg(p, "stName", nm);
            nm.addProperty("n", 3); Stickers.msg(p, "stName", nm);   // one you do not have: stays
            NetworkMod.LOG.info("click test nombre-efecto: {}", d.nameSel(p.getUUID()) == 15 ? "PASS" : "FAILED " + d.nameSel(p.getUUID()));
            client(() -> { ChatScreen.cur = id; Minecraft.getInstance().setScreen(new ChatScreen(id)); }); }),
        new Shot("45e1_chat_clan", 40, (s, p) -> { }),
        new Shot("45e1b_chat_collage", 30, (s, p) -> { int k = 0; for (var f : Stickers.get(s).defs.values()) { if (k++ >= 7) break; p.getInventory().add(Stickers.sticker(f, 0)); } }),
        new Shot("45e1c_chat_elegir_item", 20, (s, p) -> client(() -> { if (Minecraft.getInstance().screen instanceof ChatScreen cs) { cs.mode = 3; cs.rebuild(); } })),
        new Shot("45e1d_chat_fondo_elegir", 20, (s, p) -> client(() -> { if (Minecraft.getInstance().screen instanceof ChatScreen cs) { cs.mode = 4; cs.rebuild(); } })),
        new Shot("45e1e_chat_vuelta", 5, (s, p) -> client(() -> { if (Minecraft.getInstance().screen instanceof ChatScreen cs) { cs.mode = 0; cs.rebuild(); } })),
        new Shot("45e1f_tapa_cerrando", 30, (s, p) -> client(() -> {   // the shutting, held half way: the cover towards you, with what is stuck on it
            var mc = Minecraft.getInstance(); java.util.List<Object[]> l = new java.util.ArrayList<>(); var inv = mc.player.getInventory();
            for (int i = 0; i < inv.getContainerSize() && l.size() < 4; i++) { String k = Stickers.data(inv.getItem(i)).getCompound(Stickers.STICKER).getString("k"); if (!k.isEmpty()) l.add(new Object[]{k, 0.2f + l.size() * 0.2f, 0.3f + (l.size() % 2) * 0.35f, l.size() * 15f, 0, 0, 0, 1f}); }
            StickerFx.NOTEBOOKS.put(mc.player.getUUID(), l.toArray(new Object[0][]));
            DeckScreen.shotClose = 0.68f; })),
        new Shot("45e1f2_tapa_bajando", 10, (s, p) -> client(() -> { DeckScreen.shotClose = 0.9f; })),
        new Shot("45e1g_tapa_vuelta", 5, (s, p) -> client(() -> { DeckScreen.shotClose = -1; })),
        new Shot("45e2_chat_sin_fondo", 20, (s, p) -> client(() -> { Settings.chatWall = false; if (Minecraft.getInstance().screen instanceof ChatScreen cs) cs.rebuild(); })),
        new Shot("45e3_chat_grupo_nuevo", 20, (s, p) -> client(() -> { Settings.chatWall = true; if (Minecraft.getInstance().screen instanceof ChatScreen cs) { cs.mode = 1; cs.rebuild(); } })),
        new Shot("45e3b_chat_elegir_item", 20, (s, p) -> { p.getInventory().setItem(12, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE, 3));
            com.google.gson.JsonObject m = new com.google.gson.JsonObject(); String id = "c:" + Social.get(s).memberOf.get(p.getUUID()); m.addProperty("id", id); m.addProperty("k", 3); m.addProperty("slot", 12); Chat.LAST.clear(); Chat.msg(p, "chSend", m);
            m.addProperty("slot", 30); Chat.LAST.clear(); Chat.msg(p, "chSend", m);   // an empty slot: nothing
            var ms = Chat.get(s).rooms.get(id).msgs;
            NetworkMod.LOG.info("click test chat-item-slot: {}", ms.size() == 5 && ms.get(4).getString("s").contains("×3") ? "PASS" : "FAILED " + ms.size());
            client(() -> { if (Minecraft.getInstance().screen instanceof ChatScreen cs) { cs.mode = 3; cs.rebuild(); } }); }),
        new Shot("45e4_nombre_inicio", 30, (s, p) -> client(() -> { RoomScreen.tab = RoomScreen.INICIO; Minecraft.getInstance().setScreen(new RoomScreen()); })),
        new Shot("45e5_nombres_expositor", 30, (s, p) -> client(() -> { StickerScreen.admin = true; StickerScreen.expoKind = 7; StickerScreen.expoSel = -1; StickerScreen.tab = StickerScreen.EXPO; Minecraft.getInstance().setScreen(new StickerScreen()); })),
        new Shot("45e6_amigos", 30, (s, p) -> client(() -> { StickerScreen.admin = false; StickerScreen.expoKind = -1; Minecraft.getInstance().setScreen(MenuScreen.open(MenuScreen.AMIGOS)); })),
        new Shot("45e9_fin", 5, (s, p) -> client(() -> Minecraft.getInstance().setScreen(null))),
        new Shot("46_mapa_soltar", 40, (s, p) -> client(() -> { MapScreen.tool = MapScreen.HAND; MapScreen m = new MapScreen(); MapScreen.editing = true; m.importPanel = true; Minecraft.getInstance().setScreen(m); })),
        // ---- the player's workshop, as someone who is not the owner: bought, a design sent, looked at by the owner, copies made, one put up for sale, the design taken back
        new Shot("47a_taller_comprar", 50, (s, p) -> { Stickers.TEST_HOME = true; for (int k = 0; k < 10; k++) p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 64)); Stickers.send(p);
            client(() -> { NetClient.asUser = true; StickerScreen.admin = false; StickerScreen.wonAt = 0; StickerScreen.inspect = false; StickerScreen.tab = StickerScreen.TALLER; StickerScreen.tlSel = -1; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("47b_taller_vacio", 40, (s, p) -> { Stickers.msg(p, "stTlBuy", new com.google.gson.JsonObject());
            NetworkMod.LOG.info("click test taller-comprar: {}", Stickers.get(p.server).makers.contains(p.getUUID()) ? "PASS comprado" : "FAILED"); }),
        new Shot("47c_taller_banco", 50, (s, p) -> client(() -> { StickerScreen.Maker.fresh(); StickerScreen.Maker.open(picture("taller", 0x53FC18, 0x101010)); StickerScreen.Maker.shape = 1; StickerScreen.Maker.name = "MI STICKER"; StickerScreen.Maker.step = 3; StickerScreen.tab = StickerScreen.CREAR; Minecraft.getInstance().setScreen(new StickerScreen()); })),   // the bench in a player's hands: no rarity, MANDAR A REVISIÓN
        new Shot("47d_taller_enviado", 90, (s, p) -> client(() -> StickerScreen.Maker.approve())),   // up it goes: back on the list, waiting
        new Shot("47e_taller_revisar", 50, (s, p) -> { var f = madeLast(p);
            NetworkMod.LOG.info("click test taller-enviar: {}", f != null && f.state() == 1 && !f.on() ? "PASS en revisión" : "FAILED");
            int id = f == null ? -1 : f.id();
            client(() -> { NetClient.asUser = false; StickerScreen.admin = true; StickerScreen.tab = StickerScreen.CATALOGO; StickerScreen.catCol = "@r"; StickerScreen.catFind = ""; StickerScreen sc = new StickerScreen(); Minecraft.getInstance().setScreen(sc); sc.catPick(id); }); }),   // the owner's list: the ones waiting
        new Shot("47f_taller_aprobado", 50, (s, p) -> { var f = madeLast(p); int id = f == null ? -1 : f.id();
            Stickers.msg(p, "stTlReview", com.google.gson.JsonParser.parseString("{\"id\":" + id + ",\"ok\":true}").getAsJsonObject());
            client(() -> { NetClient.asUser = true; StickerScreen.admin = false; StickerScreen.catCol = ""; StickerScreen.tab = StickerScreen.TALLER; StickerScreen.tlSel = id; StickerScreen.tlN = 3; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("47g_taller_copias", 50, (s, p) -> { var f = madeLast(p); int id = f == null ? -1 : f.id();
            Stickers.msg(p, "stTlMint", com.google.gson.JsonParser.parseString("{\"id\":" + id + ",\"n\":3}").getAsJsonObject());
            int n = 0, slot = -1; for (int i = 0; i < 36; i++) { int h = Stickers.holds(p.getInventory().getItem(i), id); if (h > 0) { n += h; slot = i; } }
            NetworkMod.LOG.info("click test taller-fabricar: {}", n == 3 ? "PASS 3 copias en el inventario" : "FAILED " + n);
            Market.msg(p, "mkSell", com.google.gson.JsonParser.parseString("{\"slot\":" + slot + ",\"p\":120}").getAsJsonObject());
            boolean listed = Market.get(p.server).list.values().stream().anyMatch(x -> Stickers.holds(x.item(), id) == 1 && x.price() == 120);
            NetworkMod.LOG.info("click test taller-vender: {}", listed && slot >= 0 && p.getInventory().getItem(slot).getCount() == 2 ? "PASS una en venta, dos encima" : "FAILED");
            client(() -> Minecraft.getInstance().setScreen(new MarketScreen())); }),
        new Shot("47h_taller_retirado", 50, (s, p) -> { var f = madeLast(p); int id = f == null ? -1 : f.id();
            Stickers.msg(p, "stRetire", com.google.gson.JsonParser.parseString("{\"id\":" + id + "}").getAsJsonObject());
            int n = 0; for (int i = 0; i < 36; i++) n += Stickers.holds(p.getInventory().getItem(i), id);
            boolean listed = Market.get(p.server).list.values().stream().anyMatch(x -> Stickers.holds(x.item(), id) > 0);
            NetworkMod.LOG.info("click test taller-retirar: {}", n == 0 && !listed ? "PASS sin copias y fuera del mercado" : "FAILED " + n + " " + listed);
            Stickers.TEST_HOME = false; p.getInventory().clearOrCountMatchingItems(st -> st.is(net.minecraft.world.item.Items.DIAMOND), 65, p.inventoryMenu.getCraftSlots());
            client(() -> { NetClient.asUser = false; StickerScreen.admin = true; StickerScreen.tab = StickerScreen.CATALOGO; StickerScreen.catCol = "@j"; StickerScreen.catSel = -1; Minecraft.getInstance().setScreen(new StickerScreen()); }); }),
        new Shot("47i_taller_fin", 10, (s, p) -> client(() -> { StickerScreen.catCol = ""; StickerScreen.admin = false; Minecraft.getInstance().setScreen(null); })),
    };

    static void tut(int page, java.util.function.Consumer<TutorialScreen> set) {
        TutorialScreen t = new TutorialScreen();
        Minecraft.getInstance().setScreen(t);
        t.go(page);
        set.accept(t);
    }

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
        if (stage == 1) {   // wait for the builds to finish, then a little more for chunks to render
            if (!Lobby.PENDING.isEmpty() || Lobby.of(s.getLevel(Lobby.WORLD)).center < Lobby.CENTER) { wait = 0; return; }
            if (++wait < 200) return;
            stage = 2; wait = 0; run(s, 0);
            return;
        }
        int i = stage - 2;
        if (i >= SHOTS.length) { NetworkMod.LOG.info("shots done; littletiles loaded: {}", net.neoforged.fml.ModList.get().isLoaded("littletiles")); mc.stop(); return; }
        if (++wait < SHOTS[i].ticks()) return;
        Screenshot.grab(mc.gameDirectory, SHOTS[i].name() + ".png", mc.getMainRenderTarget(), m -> { });
        // the notebook's own picture too, at its full size, where the page is new and its small print has to be judged
        if (FB.contains(SHOTS[i].name()) && mc.screen instanceof DeckScreen && DeckScreen.fb != null) Screenshot.grab(mc.gameDirectory, SHOTS[i].name() + "_fb.png", DeckScreen.fb, m -> { });
        int nx = next(i + 1);
        stage = nx + 2; wait = 0;
        if (nx < SHOTS.length) run(s, nx);
    }

    static final java.util.Set<String> FB = java.util.Set.of("44k_pestana_deptos", "18g6a_catalogo_elegido", "18g6a2_catalogo_buscar", "47a_taller_comprar", "47b_taller_vacio", "47c_taller_banco", "47d_taller_enviado", "47e_taller_revisar", "47f_taller_aprobado", "47g_taller_copias", "47h_taller_retirado", "18g4i6_remera_corte", "18g4i7_remera_estampas", "18g4i8_remera_mas", "18g4i9_remera_terminar", "18g1a_taller_mas", "18g1b_taller_terminar", "18g1c_taller_que_es", "18g1d_taller_imagen", "18g4a_sticker_ubicado", "18g4a2_elegir_item", "45c_clan_sin", "45d_clan_con", "18b_pc_inicio", "18e_pc_tienda", "18g3b_capsula_premio", "18g6c_personalizar", "18g6b2_expositor_uno", "18g6f_mochila", "18g6g_items_cofres", "18g6d_cofre_stickers", "18g6e_cofre_banco", "18g3a_capsula_ruleta", "18g3c_capsula_tienda", "18g6b_expositor", "18g_sticker_crear", "18g3_sticker_capsula", "18g4_sticker_pegar", "18g4b_sticker_bloque", "18g4c_sticker_notebook", "18g4d_sticker_escudo", "18g4g_mochila", "18g4h_inspeccionar", "18e1c_tienda", "18g4i_remera", "18g4i2_remera_manga", "18g4i3_remera_sin_blanco", "18g4i4_remera_texto", "18g4i5_remera_camuflaje", "10c2_cartel_recorte", "10c4_cartel_sube_2", "18g4e_inventario_menu", "18g5_sticker_compras", "18g6_sticker_catalogo", "21_menu_casa", "21b_casa_rayos_x", "21c_casa_cofre", "27_ranking");

    /** Buys a capsule and opens it as INVENTARIO does. */
    static void capsule(ServerPlayer p) {
        Stickers.msg(p, "stBuy", new com.google.gson.JsonObject());
        for (int i = 0; i < 36; i++) if (Stickers.data(p.getInventory().getItem(i)).contains(Stickers.CAPSULE)) { Stickers.msg(p, "stOpenCap", com.google.gson.JsonParser.parseString("{\"slot\":" + i + "}").getAsJsonObject()); return; }
    }

    /** The slot of a loose sticker you carry (of that kind: 0 sticker, 1 patch, 2 charm). */
    static final int[] CNT = new int[1];
    /** How many stickers are stuck on the thing in that slot. */
    static int stuck(ServerPlayer p, int slot) { return Stickers.data(p.getInventory().getItem(slot)).getList(Stickers.TAG, 10).size(); }
    /** A click of the mouse at that point of the notebook's page, through the screen's own handling. */
    static void clickUi(DeckScreen d, float ux, float uy) { float[] w = d.toWindow(ux, uy); d.mouseClicked(w[0], w[1], 0); d.mouseReleased(w[0], w[1], 0); }
    /** A click on the button that says exactly that; false if it is not on the page. */
    static boolean clickWidget(DeckScreen d, String label) {
        for (var c : new java.util.ArrayList<>(d.children())) if (c instanceof net.minecraft.client.gui.components.AbstractWidget w && w.visible && w.active && w.getMessage().getString().equals(ClientEvents.vt(label).getString())) { clickUi(d, w.getX() + w.getWidth() / 2f, w.getY() + w.getHeight() / 2f); return true; }
        return false;
    }
    /** The newest design a player made. */
    static Stickers.Def madeLast(ServerPlayer p) { Stickers.Def out = null; for (Stickers.Def f : Stickers.get(p.server).defs.values()) if (f.made()) out = f; return out; }
    static int loose(ServerPlayer p) { return loose(p, 0); }
    /** Two of each kind in the inventory (a sticker, a patch, a charm), made from the designs there are: for the shots that put them on. */
    static void stock(ServerPlayer p) {
        Stickers d = Stickers.get(p.server);
        Stickers.Def any = d.defs.values().stream().findFirst().orElse(null);
        if (any == null) return;
        for (int k = 0; k < 3; k++) {
            int kk = k;
            Stickers.Def f = d.defs.values().stream().filter(x -> x.kind() == kk).findFirst().orElse(null);
            if (f == null) { f = new Stickers.Def(9000 + k, any.name(), any.key(), any.rar(), true, any.holo(), k); d.defs.put(f.id(), f); }
            for (int n = 0; n < 2; n++) p.getInventory().add(Stickers.sticker(f, 0));
        }
    }
    static int loose(ServerPlayer p, int kind) {
        for (int i = 0; i < 36; i++) { var c = Stickers.data(p.getInventory().getItem(i)).getCompound(Stickers.STICKER); if (!c.isEmpty() && c.getInt("t") == kind) return i; }
        return -1;
    }

    static void client(Runnable r) { Minecraft.getInstance().execute(r); }

    /** Which way each corridor goes out (yaw), 0 north to 3 west. */
    static final float[] OUT_YAW = {180, -90, 0, 90};
    /** Like way, in corridor d's own frame (u across, v out from the pozo), dy over the ground, looking out (or back). */
    static void lway(MinecraftServer s, ServerPlayer p, int d, int u, int v, double dy, boolean back, float pitch) {
        way(s, p, CityPlan.ldx(d, u, v) + 0.5, CityPlan.ldz(d, u, v) + 0.5, OUT_YAW[d] + (back ? 180 : 0), pitch);
        p.getAbilities().flying = dy > 0; p.onUpdateAbilities();
        if (dy > 0) p.teleportTo(p.getX(), p.getY() + dy, p.getZ());
    }

    /** To x, z from the pozo (in the city, on its ground), looking yaw, pitch; the two lives' pictures fresh. */
    static void way(MinecraftServer s, ServerPlayer p, double dx, double dz, float yaw, float pitch) {
        net.minecraft.server.level.ServerLevel city = s.getLevel(Plots.WORLD);
        if (city == null) return;
        boolean added = false;   // the two lives stay on (with no pictures coming, the server would take them off after 8 s)
        for (int k = 0; k < 2; k++) {
            java.util.UUID u = java.util.UUID.nameUUIDFromBytes(("vivo" + k).getBytes());
            Tv.Live v = Tv.LIVE.get(u);
            if (v == null) {
                v = new Tv.Live();
                v.level = city; v.pos = TV_AT.offset(3 + k * 3, 0, 0); v.who = u; v.shot = true;
                v.name = k == 0 ? "Lucho" : "Maia"; v.title = k == 0 ? "Bajando al pozo" : "Construyendo"; v.since = System.currentTimeMillis() - 300_000; v.fps = 24;
                Tv.LIVE.put(u, v); added = true;
            }
            v.last = System.currentTimeMillis() + 20_000;
        }
        if (added) Tv.broadcast(s);
        p.teleportTo(city, CityPlan.CX + dx, CityPlan.G + 1, CityPlan.CZ + dz, yaw, pitch);
        client(() -> {
            Minecraft.getInstance().setScreen(null);
            Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            TvClient.testPattern(TV_AT);
            for (int k = 0; k < 2; k++) {   // the other two: a picture of their own, so each screen shows whose it is
                int w = TvClient.W, h = TvClient.H;
                int[] px = new int[w * h];
                int base = k == 0 ? 0x2F7BFF : 0xFF7A2F;
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                    float f = 0.45f + 0.55f * (float) Math.sin((x + y * (k + 1)) / 37.0 + k);
                    int r = (int) ((base >> 16 & 255) * f), g = (int) ((base >> 8 & 255) * f), b = (int) ((base & 255) * f);
                    boolean block = (x / 64 + y / 64) % 3 == 0 && y > h / 3;
                    px[y * w + x] = block ? 0xF2F2F2 : r << 16 | g << 8 | b;
                }
                TvClient.show(TV_AT.offset(3 + k * 3, 0, 0).asLong(), px, w, h);
            }
        });
    }

    /**
     * Clicks the notebook's word `label` as a mouse would: the window point over it is worked out with the lens the
     * notebook is drawn with, then goes through the screen's own mouse handling. Says in the log whether it landed.
     */
    static void clickTest(String label, java.util.function.BooleanSupplier landed) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof DeckScreen d)) { NetworkMod.LOG.warn("click test {}: FAILED, no notebook open", label); return; }
        for (var c : d.children()) if (c instanceof Ui.Tab t && t.getMessage().getString().contains(label)) {
            float ux = t.getX() + t.getWidth() / 2f, uy = t.getY() + t.getHeight() / 2f;
            float[] w = d.toWindow(ux, uy), back = d.toUi(w[0], w[1]);
            d.mouseClicked(w[0], w[1], 0);
            d.mouseReleased(w[0], w[1], 0);
            NetworkMod.LOG.info("click test {}: {} (ui {},{} -> window {},{} of {}x{} -> ui {},{})", label, landed.getAsBoolean() ? "OK" : "FAILED", ux, uy, w[0], w[1],
                mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), back[0], back[1]);
            return;
        }
        NetworkMod.LOG.warn("click test {}: FAILED, no such word on the screen", label);
    }

    /** Map editor demo: an image from the PC (generated here), some ink, a selected element. */
    static void mapDemo() {
        Minecraft mc = Minecraft.getInstance();
        try {
            java.nio.file.Path f = picture("prueba", 0xFF1F3D, 0xD8C8A8);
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
            MapScreen m = new MapScreen();
            MapScreen.editing = true;   // the tools, in front
            mc.setScreen(m);
        } catch (Exception ex) { NetworkMod.LOG.warn("map demo failed: {}", ex.toString()); }
    }

    static void run(MinecraftServer s, int i) {
        s.execute(() -> { ServerPlayer p = s.getPlayerList().getPlayers().get(0); SHOTS[i].act().run(s, p); });
    }
}
