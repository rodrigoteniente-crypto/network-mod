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
        String name() { return "TORRE " + "ABCD".charAt(tower) + " · PISO " + k; }
        /** Its owner breaks and builds anything from the windows in (x0-2..x1+2 is the glass), but not the floor (y) nor the ceiling (y + 7). */
        boolean in(net.minecraft.core.BlockPos p) { return p.getX() >= x0 - 2 && p.getX() <= x1 + 2 && p.getZ() >= z0 - 2 && p.getZ() <= z1 + 2 && p.getY() > y && p.getY() <= y + 6; }
    }
    static final int[] TOWER = {0, 2, 4, 6};   // which of CityPlan.MASSES
    /** Per tower, which floors: all above the lower block beside it, so every window looks out over the city, not at a wall. */
    static final int[][] FLOORS = {{4, 8, 11}, {4, 9, 13}, {4, 7, 9}, {4, 8, 10}};   // one low (the square and its screens right outside), two high
    static final int[] PRICE = {1000, 2000, 3000};
    /** The only one who goes into any flat (and the top one): the server's owner. */
    static boolean boss(ServerPlayer p) { return "RodSquare_".equalsIgnoreCase(p.getGameProfile().getName()); }
    static final List<Apt> ALL = new ArrayList<>();
    static {
        int id = 0;
        for (int t = 0; t < 4; t++) for (int f = 0; f < 3; f++) {
            int[] m = CityPlan.MASSES[TOWER[t]];
            int k = FLOORS[t][f];
            if (9 * k + 9 > m[4] - 4) continue;
            ALL.add(new Apt(id++, t, k, CityPlan.CX + m[0] + 2, CityPlan.CZ + m[1] + 2, CityPlan.CX + m[2] - 2, CityPlan.CZ + m[3] - 2, CityPlan.G + 9 * k, PRICE[f]));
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
        for (int i = 0; i < 4; i++) { int[] m = CityPlan.MASSES[TOWER[i]]; towers.add(List.of(m[0], m[1], m[2], m[3], m[4])); }
        Net.send(p, "apts", Map.of("list", l, "towers", towers));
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
