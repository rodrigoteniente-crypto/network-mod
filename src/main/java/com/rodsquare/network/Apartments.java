package com.rodsquare.network;

import java.util.HashMap;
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
            boolean down = pad(p, CityPlan.G), up = pad(p, CityPlan.FLAT_Y);
            UUID u = p.getUUID();
            if (!down && !up) { ON.remove(u); ARRIVED.remove(u); continue; }
            if (ARRIVED.contains(u) || ON.merge(u, 1, Integer::sum) < 4) continue;   // a second on the pad
            ON.remove(u);
            Social d = Social.get(s);
            String owner = d.cfg.getOrDefault("flat1", "");
            if (owner.isEmpty() && p.hasPermissions(2)) { owner = u.toString(); d.cfg.put("flat1", owner); d.cfg.put("flat1name", p.getGameProfile().getName()); d.setDirty(); }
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
