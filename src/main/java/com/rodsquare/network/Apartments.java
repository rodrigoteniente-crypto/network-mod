package com.rodsquare.network;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The flat at the top of the tallest tower (CityPlan.flat) and its private lift: stand on the lit pad in the hall and, if
 * the flat is yours, it takes you up; the pad up there brings you down. Anybody else is put back in the hall.
 * Whose it is: the first operator to stand on the pad (kept in the city's settings as "flat1").
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = "network")
public final class Apartments {
    /** One for sale: a whole floor (k: the floor, every 9 blocks) of one of the four towers around the square; its inside (x, z), its floor's height, its price. */
    record Apt(int id, int tower, int k, int x0, int z0, int x1, int z1, int y, int price) {
        String name() { return (tower < 4 ? "TORRE " + "ABCD".charAt(tower) : "TORRE " + new String[]{"NO", "NE", "SO", "SE"}[tower - 4]) + " · PISO " + k; }
        /** Its owner breaks and builds anything from the windows in (x0-2..x1+2 is the glass), but not the floor (y) nor the ceiling (y + 7). */
        boolean in(net.minecraft.core.BlockPos p) { return p.getX() >= x0 - 2 && p.getX() <= x1 + 2 && p.getZ() >= z0 - 2 && p.getZ() <= z1 + 2 && p.getY() > y && p.getY() <= y + 6; }
    }
    static final int[] TOWER = {0, 2, 4, 6, 8, 9, 10, 11};   // which of CityPlan.MASSES: the four round the square, then the four out in the lots (NO, NE, SO, SE)
    /** Per tower, which floors: all above the lower block beside it, so every window looks out over the city, not at a wall. */
    static final int[][] FLOORS = {{7, 9, 11, 13}, {7, 9, 11, 13}, {7, 9, 11, 13}, {7, 9, 11, 13}, {5, 7, 9}, {5, 7, 9}, {5, 7, 9}, {5, 7, 9}};   // 0.72: the same in the four towers, all above the giant screens and the wings: the square on one side, the lots on the others
    static final int[] PRICE = {1000, 1500, 2000, 3000}, PRICE_OUT = {600, 900, 1200};   // (the outer ones are smaller: 26 by 26 inside)
    /** What the flats sold before 0.72 cost, by their old number (they are gone: their owners get it back). */
    static int oldPrice(int id) { return new int[]{1000, 2000, 3000}[id % 3]; }

    /** Diamonds owed to a player (a flat that is gone): given as they fit in the inventory, the rest stays owed. */
    static void refund(ServerPlayer p) {
        Social d = Social.get(p.server);
        String key = "aptRefund" + p.getUUID();
        int owed = 0;
        try { owed = Integer.parseInt(d.cfg.getOrDefault(key, "0")); } catch (NumberFormatException ignored) { }
        if (owed <= 0) return;
        int given = 0;
        while (owed > 0 && p.getInventory().getFreeSlot() >= 0) {
            int n = Math.min(64, owed);
            var st = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, n);
            Loot.mark(st, Loot.SAFE, Loot.RISK);
            if (!p.getInventory().add(st)) break;
            owed -= n; given += n;
        }
        if (given == 0) return;
        if (owed > 0) d.cfg.put(key, Integer.toString(owed)); else d.cfg.remove(key);
        d.setDirty();
        Fx.toast(p, Fx.RED, "DEPARTAMENTOS", "TE DEVOLVIMOS " + given + " DIAMANTES|Las torres se hicieron de nuevo." + (owed > 0 ? " Faltan " + owed + ": hacé lugar en el inventario." : ""));
    }
    /** What a flat is finished in, chosen when it is bought: its floor, and its walls (the columns between the windows). */
    static final String[] FLOOR_B = {"smooth_quartz", "dark_oak_planks", "birch_planks", "light_gray_concrete", "polished_blackstone", "terracotta"};
    static final String[] FLOOR_N = {"MÁRMOL BLANCO", "MADERA OSCURA", "MADERA CLARA", "HORMIGÓN", "NEGRO", "TERRACOTA"};
    static final String[] WALL_B = {"white_concrete", "gray_concrete", "black_concrete", "smooth_sandstone", "green_terracotta", "red_terracotta"};
    static final String[] WALL_N = {"BLANCO", "GRIS", "NEGRO", "CREMA", "VERDE OSCURO", "BORDÓ"};
    static net.minecraft.world.level.block.state.BlockState block(String id) { return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(id)).defaultBlockState(); }

    /** A flat made empty: one floor all over, glass all round with columns in the chosen colour, a lit ceiling, and the red pad in the middle (to go down). */
    static void empty(ServerLevel l, Apt a, int fl, int wl) {
        int[] m = CityPlan.MASSES[TOWER[a.tower()]];
        int x0 = CityPlan.CX + m[0], z0 = CityPlan.CZ + m[1], x1 = CityPlan.CX + m[2], z1 = CityPlan.CZ + m[3], f = a.y(), c = f + 7;
        var floor = block(FLOOR_B[Math.floorMod(fl, FLOOR_B.length)]); var wall = block(WALL_B[Math.floorMod(wl, WALL_B.length)]);
        var glass = block("glass"); var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(); var ceil = block("smooth_quartz"); var lamp = block("pearlescent_froglight");
        var at = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
            int along = z == z0 || z == z1 ? x : z;
            boolean rib = (x == x0 || x == x1) && (z == z0 || z == z1) || (z == z0 || z == z1 ? CityPlan.fin(x, x0, x1) : CityPlan.fin(z, z0, z1));
            for (int h = f + 1; h <= f + 6; h++) l.setBlock(at.set(x, h, z), edge ? (rib ? wall : glass) : air, 2);
            if (!edge) { l.setBlock(at.set(x, f, z), floor, 2); l.setBlock(at.set(x, c, z), Math.floorMod(x - x0, 5) == 2 && Math.floorMod(z - z0, 5) == 2 ? lamp : ceil, 2); }
        }
        int cx = (a.x0() + a.x1()) / 2, cz = (a.z0() + a.z1()) / 2;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) l.setBlock(at.set(cx + dx, f, cz + dz), dx == 0 && dz == 0 ? block("sea_lantern") : block("red_concrete"), 2);
    }

    /** 0.61.4: the flats not sold yet are emptied, one a second (the sold ones are left as their owners have them). */
    static final java.util.ArrayDeque<Integer> EMPTY = new java.util.ArrayDeque<>();
    static boolean queued;
    @SubscribeEvent
    public static void emptying(ServerTickEvent.Post e) {
        var s = e.getServer();
        if (!queued && s.getTickCount() > 200 && Lobby.PENDING.isEmpty()) { /* (after the city is built: the flats are built furnished) */ queued = true; Social d = Social.get(s); for (Apt a : ALL) if (owner(s, a).isEmpty() && !"1".equals(d.cfg.get("aptEmpty" + a.id()))) EMPTY.add(a.id()); }
        if (EMPTY.isEmpty() || s.getTickCount() % 20 != 0) return;
        ServerLevel city = s.getLevel(Plots.WORLD);
        if (city == null) return;
        Apt a = ALL.get(EMPTY.poll());
        if (!owner(s, a).isEmpty()) return;
        empty(city, a, 0, 0);
        Social d = Social.get(s); d.cfg.put("aptEmpty" + a.id(), "1"); d.setDirty();
    }
    /** The only one who goes into any flat (and the top one): the server's owner. */
    static boolean boss(ServerPlayer p) { return "RodSquare_".equalsIgnoreCase(p.getGameProfile().getName()); }
    static final List<Apt> ALL = new ArrayList<>();
    static {
        int id = 0;
        for (int t = 0; t < TOWER.length; t++) for (int f = 0; f < FLOORS[t].length; f++) {
            int[] m = CityPlan.MASSES[TOWER[t]];
            int k = FLOORS[t][f];
            if (9 * k + 9 > m[4] - 4) continue;
            ALL.add(new Apt(id++, t, k, CityPlan.CX + m[0] + 2, CityPlan.CZ + m[1] + 2, CityPlan.CX + m[2] - 2, CityPlan.CZ + m[3] - 2, CityPlan.G + 9 * k, t < 4 ? PRICE[f] : PRICE_OUT[f]));
        }
    }

    static Map<String, Object> m(Object... kv) { Map<String, Object> r = new java.util.LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], kv[i + 1]); return r; }

    static Apt at(net.minecraft.core.BlockPos p) { for (Apt a : ALL) if (a.in(p)) return a; return null; }
    static String owner(net.minecraft.server.MinecraftServer s, Apt a) { return Social.get(s).cfg.getOrDefault("apt" + a.id(), ""); }

    /** Every one, for the CASA → DEPARTAMENTOS page: where it is, its price, whose. And the top flat (not for sale). */
    static void send(ServerPlayer p) {
        Social d = Social.get(p.server);
        List<Map<String, Object>> l = new ArrayList<>();
        for (Apt a : ALL) {
            String o = d.cfg.getOrDefault("apt" + a.id(), "");
            l.add(m("id", a.id(), "t", a.tower(), "k", a.k(), "x0", a.x0() - CityPlan.CX, "z0", a.z0() - CityPlan.CZ, "x1", a.x1() - CityPlan.CX, "z1", a.z1() - CityPlan.CZ, "y", a.y() - CityPlan.G,
                "price", a.price(), "owner", o.isEmpty() ? "" : d.cfg.getOrDefault("apt" + a.id() + "n", "?"), "mine", o.equals(p.getUUID().toString()), "boss", boss(p)));
        }
        String fo = d.cfg.getOrDefault("flat1", "");
        l.add(m("id", -1, "t", 1, "k", 14, "x0", 6, "z0", -66, "x1", 65, "z1", -27, "y", CityPlan.FLAT_Y - CityPlan.G, "price", 0, "owner", d.cfg.getOrDefault("flat1name", "RODSQUARE_"), "mine", boss(p), "boss", boss(p)));
        int[][] t = new int[4][];
        List<List<Integer>> towers = new ArrayList<>();
        for (int i = 0; i < TOWER.length; i++) { int[] m = CityPlan.MASSES[TOWER[i]]; towers.add(List.of(m[0], m[1], m[2], m[3], m[4])); }
        Net.send(p, "apts", Map.of("list", l, "towers", towers, "floors", List.of(FLOOR_N), "walls", List.of(WALL_N), "floorB", List.of(FLOOR_B), "wallB", List.of(WALL_B)));
    }

    static void msg(ServerPlayer p, String kind, com.google.gson.JsonObject o) {
        var s = p.server;
        Social d = Social.get(s);
        int id = Net.i(o, "id", -2);
        switch (kind) {
            case "aptList" -> send(p);
            case "aptBuy" -> {
                if (id < 0 || id >= ALL.size()) return;
                Apt a = ALL.get(id);
                if (!owner(s, a).isEmpty()) { Fx.err(p, "DEPARTAMENTO", "Ya tiene dueño."); return; }
                for (Apt b : ALL) if (owner(s, b).equals(p.getUUID().toString())) { Fx.err(p, "DEPARTAMENTO", "Ya tenés uno: " + b.name() + "."); return; }
                if (!Loot.paySafe(p, a.price())) { Fx.err(p, "DEPARTAMENTO", "Cuesta " + a.price() + " diamantes guardados (en tu inventario o en los cofres de tu parcela). Tenés " + Loot.safeDiamonds(p) + "."); return; }
                d.cfg.put("apt" + id, p.getUUID().toString()); d.cfg.put("apt" + id + "n", p.getGameProfile().getName()); d.setDirty();
                int fl = Math.floorMod(Net.i(o, "fl", 0), FLOOR_B.length), wl = Math.floorMod(Net.i(o, "wl", 0), WALL_B.length);
                ServerLevel cityL = s.getLevel(Plots.WORLD);
                if (cityL != null) empty(cityL, a, fl, wl);   // empty, in the floor and walls chosen
                d.cfg.put("aptF" + id, fl + "," + wl);
                Fx.toast(p, Fx.RED, "DEPARTAMENTO", "ES TUYO|" + a.name() + ". Entrás desde CASA → DEPARTAMENTOS → IR.");
                for (ServerPlayer t : s.getPlayerList().getPlayers()) if (t != p) Fx.toast(t, Fx.RED, "DEPARTAMENTOS", p.getGameProfile().getName() + " compró " + a.name());
                send(p);
            }
            case "aptGo" -> {
                ServerLevel city = s.getLevel(Plots.WORLD);
                if (city == null) return;
                if (id == -1) {
                    String fo = d.cfg.getOrDefault("flat1", "");
                    if (!boss(p)) return;
                    Fx.travel(p);
                    p.teleportTo(city, CityPlan.LIFT_X + 0.5, CityPlan.FLAT_Y + 1.02, CityPlan.LIFT_Z + 2.5, 180, 0);
                    return;
                }
                if (id < 0 || id >= ALL.size()) return;
                Apt a = ALL.get(id);
                if (!owner(s, a).equals(p.getUUID().toString()) && !boss(p)) return;
                Fx.travel(p);
                p.teleportTo(city, (a.x0() + a.x1()) / 2 + 0.5, a.y() + 1.02, (a.z0() + a.z1()) / 2 + 0.5, 0, 0);
                p.fallDistance = 0;
                ARRIVED.add(p.getUUID());   // (it does not take you down again until you step off)
                Fx.toast(p, Fx.BONE, a.name(), "Para bajar, parate un segundo en la luz del medio.");
            }
            default -> { }
        }
    }

    static final Map<UUID, Integer> ON = new HashMap<>();
    static final Set<UUID> ARRIVED = new HashSet<>();   // just came out of the lift: it does not take them again until they step off

    static boolean pad(ServerPlayer p, double floor) {
        return Math.abs(p.getX() - (CityPlan.LIFT_X + 0.5)) < 1.5 && Math.abs(p.getZ() - (CityPlan.LIFT_Z + 0.5)) < 1.5 && p.getY() > floor + 0.5 && p.getY() < floor + 3.5;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        var s = e.getServer();
        if (s.getTickCount() % 5 != 0) return;
        ServerLevel city = s.getLevel(Plots.WORLD);
        if (city == null) return;
        if (s.getTickCount() % 200 == 0) for (ServerPlayer p : s.getPlayerList().getPlayers()) refund(p);
        for (ServerPlayer p : city.players()) {
            Apt in = null;   // on the lit block in the middle of a flat: a second there and you are taken down to the square
            for (Apt a : ALL) if (Math.abs(p.getX() - ((a.x0() + a.x1()) / 2 + 0.5)) < 1.2 && Math.abs(p.getZ() - ((a.z0() + a.z1()) / 2 + 0.5)) < 1.2 && p.getY() > a.y() + 0.5 && p.getY() < a.y() + 2) in = a;
            if (in != null) {
                if (ARRIVED.contains(p.getUUID()) || ON.merge(p.getUUID(), 1, Integer::sum) < 4) continue;
                ON.remove(p.getUUID());
                Fx.travel(p);
                p.teleportTo(city, CityPlan.HALL_X + 0.5, CityPlan.G + 1, CityPlan.CZ - 24.5, 180, 0);
                ARRIVED.add(p.getUUID());
                continue;
            }
            boolean down = pad(p, CityPlan.G), up = pad(p, CityPlan.FLAT_Y);
            UUID u = p.getUUID();
            if (!down && !up) { ON.remove(u); ARRIVED.remove(u); continue; }
            if (ARRIVED.contains(u) || ON.merge(u, 1, Integer::sum) < 4) continue;   // a second on the pad
            ON.remove(u);
            Social d = Social.get(s);
            String owner = d.cfg.getOrDefault("flat1", "");
            if (owner.isEmpty() && boss(p)) { owner = u.toString(); d.cfg.put("flat1", owner); d.cfg.put("flat1name", p.getGameProfile().getName()); d.setDirty(); }
            if (!owner.equals(u.toString())) {
                p.teleportTo(CityPlan.HALL_X + 0.5, CityPlan.G + 1, CityPlan.HALL_Z + 0.5);
                Fx.err(p, "ASCENSOR PRIVADO", "Sube sólo " + d.cfg.getOrDefault("flat1name", "el dueño del departamento") + ".");
                continue;
            }
            Fx.travel(p);
            p.teleportTo(city, CityPlan.LIFT_X + 0.5, (down ? CityPlan.FLAT_Y : CityPlan.G) + 1.02, CityPlan.LIFT_Z + 0.5, 0, 0);   // (it faces the way out: south)
            p.fallDistance = 0;
            ARRIVED.add(u);
        }
    }
}
