package com.rodsquare.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Friends, clans and everything they share: positions, "here I am" pings, the clan's map layer
 * (images and ink) and, for admins, the city's screens and lobby settings. One SavedData, synced as JSON.
 */
public final class Social extends SavedData {
    static final int GROW = 100;   // diamonds, among all, for 5 more places
    /** 0.73: the owner switched this off in the shop (QUÉ SE VENDE): nobody buys it, whatever their game says. The capsules are on unless switched off; the rest, off unless switched on. Operators always can. */
    static boolean shopOff(ServerPlayer p, String id) {
        if (p.hasPermissions(2)) return false;
        String v = get(p.server).cfg.get("shop_" + id);
        boolean off = id.equals("capsulas") ? "off".equals(v) : !"on".equals(v);
        if (off) Fx.err(p, "TIENDA", "Eso no está a la venta ahora.");
        return off;
    }
    static final int[] CLAN_COLORS = {0xFF1F3D, 0xFFD23F, 0xD8C8A8, 0xF4F4F2, 0x00E5FF, 0xB06CFF, 0xFF8A3D, 0x53FC18};

    final Map<UUID, Set<UUID>> friends = new HashMap<>(), requests = new HashMap<>();
    final Map<String, Clan> clans = new LinkedHashMap<>();
    /** The admin's bank: every image or GIF uploaded for the city's screens, to pick from again. */
    final java.util.List<String> bank = new java.util.ArrayList<>();
    final Map<UUID, String> memberOf = new HashMap<>();
    final Map<UUID, Set<String>> invites = new HashMap<>();
    /** clan id -> map elements (JSON objects as strings) and ink tiles ("dim|cx|cz" -> 256 ARGB). */
    final Map<String, Map<String, String>> clanEls = new HashMap<>();
    final Map<String, Map<String, String>> clanInk = new HashMap<>();   // tile -> deflated, base64 pixels
    /** City screens replaced by an admin: screen index -> media key. Lobby settings. */
    final Map<Integer, String> screens = new HashMap<>();
    final Map<String, String> cfg = new HashMap<>();

    static final class Clan {
        String name; int color; UUID owner; final Set<UUID> members = new HashSet<>();
        /** How many it holds (5; 5 more for every 100 diamonds put together), and the diamonds put in towards the next 5. */
        int cap = 5, pool;
    }

    static Social get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Social::new, Social::load, null), "network_social");
    }

    static Set<UUID> uuids(ListTag l) { Set<UUID> s = new HashSet<>(); for (Tag t : l) s.add(UUID.fromString(t.getAsString())); return s; }
    static ListTag list(Set<UUID> s) { ListTag l = new ListTag(); s.forEach(u -> l.add(StringTag.valueOf(u.toString()))); return l; }

    static Social load(CompoundTag t, net.minecraft.core.HolderLookup.Provider p) {
        Social d = new Social();
        CompoundTag f = t.getCompound("friends"), r = t.getCompound("requests"), c = t.getCompound("clans"), el = t.getCompound("els"), ink = t.getCompound("ink"), sc = t.getCompound("screens"), cf = t.getCompound("cfg");
        for (Tag e : t.getList("bank", Tag.TAG_STRING)) d.bank.add(e.getAsString());
        for (String k : f.getAllKeys()) d.friends.put(UUID.fromString(k), uuids(f.getList(k, Tag.TAG_STRING)));
        for (String k : r.getAllKeys()) d.requests.put(UUID.fromString(k), uuids(r.getList(k, Tag.TAG_STRING)));
        for (String k : c.getAllKeys()) {
            CompoundTag ct = c.getCompound(k);
            Clan cl = new Clan();
            cl.name = ct.getString("name"); cl.color = ct.getInt("color"); if (cl.color == 0xFF0000) cl.color = 0xFF1F3D; /* 0.72: back to the house red (0.70 and 0.71 had made it pure red) */ cl.owner = ct.getUUID("owner");
            cl.members.addAll(uuids(ct.getList("members", Tag.TAG_STRING)));
            cl.cap = Math.max(5, ct.getInt("cap")); cl.pool = ct.getInt("pool");
            d.clans.put(k, cl);
            cl.members.forEach(m -> d.memberOf.put(m, k));
        }
        for (String k : el.getAllKeys()) { CompoundTag e = el.getCompound(k); Map<String, String> m = new LinkedHashMap<>(); for (String id : e.getAllKeys()) m.put(id, e.getString(id)); d.clanEls.put(k, m); }
        for (String k : ink.getAllKeys()) { CompoundTag e = ink.getCompound(k); Map<String, String> m = new HashMap<>(); for (String id : e.getAllKeys()) m.put(id, e.getString(id)); d.clanInk.put(k, m); }
        for (String k : sc.getAllKeys()) d.screens.put(Integer.parseInt(k), sc.getString(k));
        for (String k : cf.getAllKeys()) d.cfg.put(k, cf.getString(k));
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, net.minecraft.core.HolderLookup.Provider p) {
        CompoundTag f = new CompoundTag(), r = new CompoundTag(), c = new CompoundTag(), el = new CompoundTag(), ink = new CompoundTag(), sc = new CompoundTag(), cf = new CompoundTag();
        friends.forEach((k, v) -> f.put(k.toString(), list(v)));
        requests.forEach((k, v) -> r.put(k.toString(), list(v)));
        clans.forEach((k, cl) -> {
            CompoundTag ct = new CompoundTag();
            ct.putString("name", cl.name); ct.putInt("color", cl.color); ct.putUUID("owner", cl.owner); ct.put("members", list(cl.members)); ct.putInt("cap", cl.cap); ct.putInt("pool", cl.pool);
            c.put(k, ct);
        });
        clanEls.forEach((k, m) -> { CompoundTag e = new CompoundTag(); m.forEach(e::putString); el.put(k, e); });
        clanInk.forEach((k, m) -> { CompoundTag e = new CompoundTag(); m.forEach(e::putString); ink.put(k, e); });
        screens.forEach((k, v) -> sc.putString(k.toString(), v));
        cfg.forEach(cf::putString);
        net.minecraft.nbt.ListTag bk = new net.minecraft.nbt.ListTag();
        bank.forEach(key -> bk.add(net.minecraft.nbt.StringTag.valueOf(key)));
        t.put("bank", bk);
        t.put("friends", f); t.put("requests", r); t.put("clans", c); t.put("els", el); t.put("ink", ink); t.put("screens", sc); t.put("cfg", cf);
        return t;
    }

    Set<UUID> fr(UUID u) { return friends.computeIfAbsent(u, k -> new HashSet<>()); }
    Set<UUID> rq(UUID u) { return requests.computeIfAbsent(u, k -> new HashSet<>()); }
    Clan clanOf(UUID u) { String id = memberOf.get(u); return id == null ? null : clans.get(id); }

    static String name(MinecraftServer s, UUID u) { return Plots.name(s, u); }
    static ServerPlayer online(MinecraftServer s, UUID u) { return s.getPlayerList().getPlayer(u); }

    // ------------------------------------------------------------------ messages

    static void msg(ServerPlayer p, String kind, JsonObject o) {
        MinecraftServer s = p.server;
        Social d = get(s);
        UUID me = p.getUUID();
        switch (kind) {
            case "friendAdd" -> {
                ServerPlayer t = s.getPlayerList().getPlayerByName(Net.s(o, "name", ""));
                if (t == null || t == p) { Fx.err(p, "AMIGOS", "Ese jugador no está conectado."); return; }
                if (d.fr(me).contains(t.getUUID())) { Fx.err(p, "AMIGOS", "Ya son amigos."); return; }
                if (d.rq(me).remove(t.getUUID())) { befriend(d, me, t.getUUID()); Fx.toast(p, Fx.BONE, "AMIGOS", "Ahora sos amigo de " + t.getGameProfile().getName() + "."); Fx.toast(t, Fx.BONE, "AMIGOS", p.getGameProfile().getName() + " aceptó tu solicitud."); }
                else { d.rq(t.getUUID()).add(me); Fx.toast(p, Fx.BONE, "AMIGOS", "Solicitud enviada a " + t.getGameProfile().getName() + "."); Fx.toast(t, Fx.BONE, "AMIGOS · SOLICITUD", p.getGameProfile().getName() + "|Te quiere agregar. Aceptá en N → AMIGOS."); }
                d.setDirty();
            }
            case "friendAccept" -> {
                UUID u = UUID.fromString(Net.s(o, "uuid", me.toString()));
                if (!d.rq(me).remove(u)) return;
                befriend(d, me, u);
                ServerPlayer t = online(s, u);
                if (t != null) Fx.toast(t, Fx.BONE, "AMIGOS", p.getGameProfile().getName() + " aceptó tu solicitud.");
                d.setDirty();
            }
            case "friendDeny" -> { d.rq(me).remove(UUID.fromString(Net.s(o, "uuid", me.toString()))); d.setDirty(); }
            case "friendRemove" -> {
                UUID u = UUID.fromString(Net.s(o, "uuid", me.toString()));
                d.fr(me).remove(u); d.fr(u).remove(me); d.setDirty();
            }
            case "sendLoc" -> {
                UUID u = UUID.fromString(Net.s(o, "uuid", me.toString()));
                ServerPlayer t = online(s, u);
                if (!d.fr(me).contains(u) && !sameClan(d, me, u)) { Fx.err(p, "UBICACIÓN", "Solo a amigos o a tu clan."); return; }
                if (t == null) { Fx.err(p, "UBICACIÓN", "No está conectado."); return; }
                Net.send(t, "locPing", Map.of("uuid", me.toString(), "name", p.getGameProfile().getName(), "dim", p.level().dimension().location().toString(),
                    "x", p.getBlockX(), "y", p.getBlockY(), "z", p.getBlockZ()));
                Fx.toast(p, Fx.BONE, "UBICACIÓN", "Le mandaste tu ubicación a " + t.getGameProfile().getName() + ".");
            }
            case "clanCreate" -> {
                if (d.clanOf(me) != null) { Fx.err(p, "CLAN", "Ya estás en un clan."); return; }
                String nm = Net.s(o, "name", "").trim().toUpperCase();
                if (nm.length() < 3 || nm.length() > 14 || !nm.matches("[A-Z0-9 _ÁÉÍÓÚÑ]+")) { Fx.err(p, "CLAN", "Nombre de 3 a 14 letras o números."); return; }
                if (d.clans.values().stream().anyMatch(c -> c.name.equals(nm))) { Fx.err(p, "CLAN", "Ese nombre ya existe."); return; }
                Clan c = new Clan();
                c.name = nm; c.color = CLAN_COLORS[Math.floorMod(Net.i(o, "color", 0), CLAN_COLORS.length)]; c.owner = me; c.members.add(me);
                String id = UUID.randomUUID().toString().substring(0, 8);
                d.clans.put(id, c); d.memberOf.put(me, id); d.setDirty();
                Fx.toast(p, c.color, "CLAN", "Fundaste " + nm + "|Invitá gente desde N → CLAN. Comparten mapa y marcas.");
            }
            case "clanInvite" -> {
                Clan c = d.clanOf(me);
                ServerPlayer t = s.getPlayerList().getPlayerByName(Net.s(o, "name", ""));
                UUID tu = t != null ? t.getUUID() : null;
                try { if (tu == null && !Net.s(o, "uuid", "").isEmpty()) tu = UUID.fromString(Net.s(o, "uuid", "")); } catch (IllegalArgumentException ignored) { }
                if (c == null || tu == null || tu.equals(me)) return;
                if (t == null && !d.fr(me).contains(tu)) return;   // someone not online: only a friend of yours (the invite waits for them)
                if (d.memberOf.containsKey(tu)) { Fx.err(p, "CLAN", "Ya está en un clan."); return; }
                if (c.members.size() >= c.cap) { Fx.err(p, "CLAN", "El clan está lleno (" + c.cap + "). Junten " + GROW + " diamantes entre todos en N → CLAN para 5 lugares más."); return; }
                d.invites.computeIfAbsent(tu, k -> new HashSet<>()).add(d.memberOf.get(me));
                d.setDirty();
                if (t != null) { Fx.toast(t, c.color, "CLAN · INVITACIÓN", c.name + "|" + p.getGameProfile().getName() + " te invitó. Aceptá en N → CLAN."); sync(t); }
                Fx.toast(p, c.color, "CLAN", "Invitaste a " + name(s, tu) + (t == null ? ". Lo ve cuando entre." : "."));
            }
            case "clanJoin" -> {
                String id = Net.s(o, "id", "");
                Set<String> inv = d.invites.getOrDefault(me, Set.of());
                if (!inv.contains(id) || !d.clans.containsKey(id) || d.memberOf.containsKey(me)) return;
                if (d.clans.get(id).members.size() >= d.clans.get(id).cap) { Fx.err(p, "CLAN", "Ese clan está lleno."); return; }
                d.invites.remove(me);
                d.clans.get(id).members.add(me); d.memberOf.put(me, id); d.setDirty();
                for (UUID m : d.clans.get(id).members) { ServerPlayer t = online(s, m); if (t != null) Fx.toast(t, d.clans.get(id).color, "CLAN", p.getGameProfile().getName() + " se unió."); }
                sendMap(p);
            }
            case "clanLeave" -> {
                String id = d.memberOf.remove(me);
                if (id == null) return;
                Clan c = d.clans.get(id);
                c.members.remove(me);
                if (c.members.isEmpty()) { d.clans.remove(id); d.clanEls.remove(id); d.clanInk.remove(id); }
                else if (c.owner.equals(me)) c.owner = c.members.iterator().next();
                d.setDirty();
                Net.send(p, "mapClan", Map.of("els", List.of(), "ink", List.of()));
            }
            case "clanFund" -> {   // diamonds from what you carry, towards 5 more places
                Clan c = d.clanOf(me);
                int n = Math.max(1, Math.min(GROW, Net.i(o, "n", 10)));
                if (c == null) return;
                n = Math.min(n, GROW - c.pool);
                if (!Plots.pay(p, n)) { Fx.err(p, "CLAN", "No llevás " + n + " diamantes encima."); return; }
                c.pool += n;
                boolean grew = c.pool >= GROW;
                if (grew) { c.pool -= GROW; c.cap += 5; }
                d.setDirty();
                for (UUID m : c.members) { ServerPlayer t = online(s, m); if (t != null) { Fx.toast(t, c.color, "CLAN", grew ? "EL CLAN CRECIÓ|Ahora entran " + c.cap + " personas." : p.getGameProfile().getName() + " puso " + n + " ◆|Van " + c.pool + " de " + GROW + " para 5 lugares más."); if (t != p) sync(t); } }
            }
            case "clanGuest", "clanUnguest" -> {   // who may come into the clan's parcel: any member says
                UUID cu = Plots.clanOf(s, me);
                Plots pd = Plots.get(s);
                if (cu == null || !pd.homes.containsKey(cu)) { Fx.err(p, "CLAN", "El clan todavía no tiene parcela."); return; }
                String nm = Net.s(o, "name", "");
                if (kind.equals("clanUnguest")) pd.guestsOf(cu).removeIf(u -> name(s, u).equalsIgnoreCase(nm));
                else {
                    ServerPlayer t = s.getPlayerList().getPlayerByName(nm);
                    if (t == null || d.clanOf(me).members.contains(t.getUUID())) return;
                    if (pd.guestsOf(cu).size() >= 10) { Fx.err(p, "CLAN", "La parcela del clan ya tiene 10 invitados."); return; }
                    pd.guestsOf(cu).add(t.getUUID());
                    Fx.toast(t, d.clanOf(me).color, "CLAN " + d.clanOf(me).name, p.getGameProfile().getName() + " te invitó a la parcela del clan.");
                }
                pd.setDirty();
            }
            case "clanKick" -> {
                Clan c = d.clanOf(me);
                UUID u = UUID.fromString(Net.s(o, "uuid", me.toString()));
                if (c == null || !c.owner.equals(me) || u.equals(me) || !c.members.remove(u)) return;
                d.memberOf.remove(u); d.setDirty();
            }
            case "mapPut" -> {   // a shared element (image / mark) for the clan layer
                String id = d.memberOf.get(me);
                if (id == null || !o.has("el") || !o.get("el").isJsonObject() || o.get("el").toString().length() > 2000) return;
                JsonObject el = o.getAsJsonObject("el");
                if (!Net.s(el, "type", "img").equals("mark") && !Media.valid(Net.s(el, "media", ""))) return;
                el.addProperty("author", p.getGameProfile().getName());
                Map<String, String> m = d.clanEls.computeIfAbsent(id, k -> new LinkedHashMap<>());
                if (m.size() >= 200 && !m.containsKey(Net.s(el, "id", ""))) { Fx.err(p, "MAPA", "El mapa del clan está lleno (200 elementos)."); return; }
                m.put(Net.s(el, "id", "?"), el.toString());
                d.setDirty();
                toClan(s, d, id, "mapEl", el.toString(), me);
            }
            case "mapDel" -> {
                String id = d.memberOf.get(me);
                if (id == null) return;
                Map<String, String> m = d.clanEls.get(id);
                if (m != null && m.remove(Net.s(o, "id", "")) != null) { d.setDirty(); toClan(s, d, id, "mapDelEl", o.toString(), me); }
            }
            case "ink" -> {   // one 16x16-block tile of clan ink (64x64 px, deflated + base64)
                String id = d.memberOf.get(me);
                if (id == null) return;
                String data = Net.s(o, "data", "");
                String dim = Net.s(o, "dim", "");
                if (data.length() > 120_000 || dim.length() > 80) return;
                String key = dim + "|" + Net.i(o, "cx", 0) + "|" + Net.i(o, "cz", 0);
                Map<String, String> m = d.clanInk.computeIfAbsent(id, k -> new HashMap<>());
                if (data.isEmpty()) m.remove(key);
                else {
                    long total = m.values().stream().mapToLong(String::length).sum() - m.getOrDefault(key, "").length() + data.length();
                    if (total > 12_000_000 || m.size() >= 4000 && !m.containsKey(key)) { Fx.err(p, "MAPA", "La tinta del clan llegó al límite."); return; }
                    m.put(key, data);
                }
                d.setDirty();
                toClan(s, d, id, "inkTile", o.toString(), me);
            }
            case "adminScreen" -> {
                if (!p.hasPermissions(2)) return;
                int idx = Net.i(o, "idx", -1);
                String key = Net.s(o, "media", "");
                if (key.isEmpty()) d.screens.remove(idx);
                else if (Media.exists(s, key)) {   // one more image on that screen: they take turns
                    CityPlan.Spec sp = CityPlan.Spec.parse(d.screens.get(idx));
                    if (!sp.keys().contains(key) && sp.keys().size() < 8) sp.keys().add(key);
                    d.screens.put(idx, sp.str());
                    if (!d.bank.contains(key)) { d.bank.add(key); for (ServerPlayer t : s.getPlayerList().getPlayers()) Net.send(t, "bank", d.bank); }
                } else return;
                d.setDirty();
                for (ServerPlayer t : s.getPlayerList().getPlayers()) sendScreens(t);
                Fx.toast(p, Fx.RED, "ADMIN", "Cartel " + idx + (key.isEmpty() ? " restaurado." : " actualizado para todos."));
            }
            case "adminBank" -> {
                if (!p.hasPermissions(2)) return;
                String key = Net.s(o, "media", "");
                if (Net.i(o, "del", 0) == 1) d.bank.remove(key);
                else if (Media.exists(s, key) && !d.bank.contains(key)) d.bank.add(key);
                d.setDirty();
                for (ServerPlayer t : s.getPlayerList().getPlayers()) Net.send(t, "bank", d.bank);
            }
            case "adminScreenOpt" -> {
                if (!p.hasPermissions(2)) return;
                int idx = Net.i(o, "idx", -1);
                CityPlan.Spec sp = CityPlan.Spec.parse(d.screens.get(idx));
                switch (Net.s(o, "k", "")) {
                    case "fx" -> sp = sp.with((sp.fx() + 1) % CityPlan.FX.length, sp.chat(), sp.rand());
                    case "chat" -> sp = sp.with(sp.fx(), !sp.chat(), sp.rand());
                    case "rand" -> sp = sp.with(sp.fx(), sp.chat(), !sp.rand());
                    case "del" -> sp.keys().remove(Net.s(o, "media", ""));
                    case "fit" -> sp = sp.fit(1 - sp.fit());
                    case "crop" -> {   // which part of that image this screen shows
                        String key = Net.s(o, "media", "");
                        if (!sp.keys().contains(key)) return;
                        if (Net.i(o, "reset", 0) == 1) sp.crop().remove(key);
                        else { float cx = Float.parseFloat(Net.s(o, "cx", "0.5")), cy = Float.parseFloat(Net.s(o, "cy", "0.5")), z = Float.parseFloat(Net.s(o, "z", "1"));
                            if (Float.isFinite(cx) && Float.isFinite(cy) && Float.isFinite(z)) sp.crop().put(key, new float[]{Math.max(0, Math.min(1, cx)), Math.max(0, Math.min(1, cy)), Math.max(1, Math.min(8, z))}); }
                    }
                    default -> { }
                }
                if (sp.empty()) d.screens.remove(idx); else d.screens.put(idx, sp.str());
                d.setDirty();
                for (ServerPlayer t : s.getPlayerList().getPlayers()) sendScreens(t);
            }
            case "adminGo" -> {   // stand in front of that screen
                if (!p.hasPermissions(2)) return;
                if (CityPlan.SCREENS.isEmpty()) CityPlan.layout();
                int idx = Net.i(o, "idx", -1);
                net.minecraft.server.level.ServerLevel city = s.getLevel(Plots.WORLD);
                if (idx < 0 || idx >= CityPlan.SCREENS.size() || city == null) return;
                CityPlan.Screen sc = CityPlan.SCREENS.get(idx);
                double dist = Math.max(5, sc.h() * 0.9), mid = sc.x0() + sc.w() / 2.0, x, z;
                float yaw;
                switch (sc.face()) {
                    case 'S' -> { x = mid; z = sc.z0() + 1 + dist; yaw = 180; }
                    case 'N' -> { x = mid; z = sc.z0() - dist; yaw = 0; }
                    case 'E' -> { x = sc.z0() + 1 + dist; z = mid; yaw = 90; }
                    default -> { x = sc.z0() - dist; z = mid; yaw = -90; }
                }
                double y = CityPlan.G + 1;
                float pitch = (float) -Math.toDegrees(Math.atan2(sc.y0() + sc.h() / 2.0 - (y + 1.6), dist));
                p.setNoGravity(false);
                p.teleportTo(city, x, y, z, yaw, pitch);
            }
            case "adminFly" -> {   // editing the screens you fly through walls: spectator, and back to what you were
                if (!p.hasPermissions(2)) return;
                if (Net.i(o, "on", 0) == 1) { FLY.computeIfAbsent(p.getUUID(), k -> p.gameMode.getGameModeForPlayer()); p.setGameMode(net.minecraft.world.level.GameType.SPECTATOR); }
                else { var prev = FLY.remove(p.getUUID()); if (prev != null) p.setGameMode(prev); else if (p.isSpectator()) p.setGameMode(s.getDefaultGameType() == net.minecraft.world.level.GameType.SPECTATOR ? net.minecraft.world.level.GameType.SURVIVAL : s.getDefaultGameType()); }
            }
            case "adminAdd" -> {   // a new screen between two corners, on a wall or in the air (a black backing where there is nothing)
                if (!p.hasPermissions(2)) return;
                int x0 = Net.i(o, "x0", 0), y0 = Net.i(o, "y0", 0), z0 = Net.i(o, "z0", 0), w = Net.i(o, "w", 0), h = Net.i(o, "h", 0);
                String fc = Net.s(o, "face", "S");
                if (w < 1 || h < 1 || w > 48 || h > 48 || fc.length() != 1 || "SNEW".indexOf(fc.charAt(0)) < 0) return;
                if (d.cfg.getOrDefault("extras", "").split(";").length > 60) return;
                net.minecraft.server.level.ServerLevel city = s.getLevel(Plots.WORLD);
                if (city == null) return;
                boolean ns = fc.charAt(0) == 'S' || fc.charAt(0) == 'N';
                for (int u = 0; u < w; u++) for (int v = 0; v < h; v++) {
                    var bp = new net.minecraft.core.BlockPos(ns ? x0 + u : z0, y0 + v, ns ? z0 : x0 + u);
                    if (city.getBlockState(bp).isAir()) city.setBlock(bp, net.minecraft.world.level.block.Blocks.BLACK_CONCRETE.defaultBlockState(), 3);
                }
                String old = d.cfg.getOrDefault("extras", "");
                d.cfg.put("extras", (old.isEmpty() ? "" : old + ";") + x0 + "," + y0 + "," + z0 + "," + w + "," + h + "," + fc);
                d.setDirty();
                CityPlan.setExtras(d.cfg.get("extras"));
                for (ServerPlayer t : s.getPlayerList().getPlayers()) Net.send(t, "cfg", d.cfg);
                Fx.toast(p, Fx.RED, "ADMIN", "Cartel " + (CityPlan.SCREENS.size() - 1) + " creado.");
            }
            case "adminDelLast" -> {   // only the last hand-made screen goes: the numbers of the rest stay where they are
                if (!p.hasPermissions(2)) return;
                String old = d.cfg.getOrDefault("extras", "");
                if (old.isEmpty()) return;
                int cut = old.lastIndexOf(';');
                if (cut < 0) d.cfg.remove("extras"); else d.cfg.put("extras", old.substring(0, cut));
                d.screens.remove(CityPlan.SCREENS.size() - 1);
                d.setDirty();
                CityPlan.setExtras(d.cfg.getOrDefault("extras", ""));
                for (ServerPlayer t : s.getPlayerList().getPlayers()) { Net.send(t, "cfg", d.cfg); sendScreens(t); }
            }
            case "adminFresh" -> { if (p.hasPermissions(2)) Plots.wipe(p); }
            case "adminDiamonds" -> {
                if (!p.hasPermissions(2)) return;
                net.minecraft.world.item.ItemStack st = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 64);
                int before = Loot.safeDiamonds(p);
                Ledger.record(p, "admin", 64, before, before + 64, "ok", "el admin se dio 64 diamantes");
                Loot.mark(st, Loot.SAFE, Loot.RISK);
                if (!p.getInventory().add(st)) p.drop(st, false);
                Fx.toast(p, Fx.CYAN, "ADMIN", "+64 DIAMANTES GUARDADOS");
                Plots.sync(p);
            }
            case "adminFakes" -> { if (p.hasPermissions(2)) { Plots.FAKES = !Plots.FAKES; Fx.toast(p, Fx.RED, "ADMIN", Plots.FAKES ? "8 jugadores falsos en el mapa de la ciudad." : "Jugadores falsos apagados."); } }
            case "adminStaff" -> { if (p.hasPermissions(2)) { Plots.AS_PLAYER.remove(p.getUUID()); Plots.get(s).setDirty(); Fx.toast(p, Fx.RED, "ADMIN", "Volviste a modo admin: construís y comprás sin pagar."); } }
            case "adminCfg" -> {
                if (!p.hasPermissions(2)) return;
                d.cfg.put(Net.s(o, "k", "?"), Net.s(o, "v", ""));
                d.setDirty();
                for (ServerPlayer t : s.getPlayerList().getPlayers()) Net.send(t, "cfg", d.cfg);
            }
            default -> { }
        }
        sync(p);
    }

    static boolean sameClan(Social d, UUID a, UUID b) { String x = d.memberOf.get(a); return x != null && x.equals(d.memberOf.get(b)); }

    static void befriend(Social d, UUID a, UUID b) { d.fr(a).add(b); d.fr(b).add(a); d.rq(a).remove(b); d.rq(b).remove(a); }

    static void toClan(MinecraftServer s, Social d, String clan, String kind, String json, UUID except) {
        Clan c = d.clans.get(clan);
        if (c == null) return;
        for (UUID m : c.members) { if (m.equals(except)) continue; ServerPlayer t = online(s, m); if (t != null) Net.send(t, kind, json); }
    }

    static Map<String, Object> who(MinecraftServer s, UUID u) {
        Map<String, Object> m = new LinkedHashMap<>();
        ServerPlayer t = online(s, u);
        m.put("uuid", u.toString());
        m.put("name", name(s, u));
        m.put("online", t != null);
        if (t != null) {
            m.put("dim", t.level().dimension().location().toString());
            m.put("x", t.getBlockX()); m.put("z", t.getBlockZ());
        }
        return m;
    }

    /** Lists, positions and clan for one player. Positions are only ever sent to friends and clan mates. */
    static void sync(ServerPlayer p) {
        MinecraftServer s = p.server;
        Social d = get(s);
        UUID me = p.getUUID();
        List<Object> fl = new ArrayList<>(), rl = new ArrayList<>(), il = new ArrayList<>();
        for (UUID u : d.fr(me)) fl.add(who(s, u));
        for (UUID u : d.rq(me)) rl.add(Map.of("uuid", u.toString(), "name", name(s, u)));
        for (String id : d.invites.getOrDefault(me, Set.of())) { Clan c = d.clans.get(id); if (c != null) il.add(Map.of("id", id, "name", c.name)); }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("friends", fl); out.put("requests", rl); out.put("invites", il);
        Clan c = d.clanOf(me);
        if (c != null) {
            List<Object> ml = new ArrayList<>();
            for (UUID u : c.members) ml.add(who(s, u));
            UUID cu = Plots.clanOf(s, me);
            List<String> gl = new ArrayList<>();
            for (UUID u : Plots.get(s).guestsOf(cu)) gl.add(name(s, u));
            out.put("clan", Map.of("id", d.memberOf.get(me), "name", c.name, "color", c.color, "owner", c.owner.toString(), "members", ml, "cap", c.cap, "pool", c.pool, "grow", GROW, "guests", gl));
        }
        Net.send(p, "social", out);
    }

    static void sendMap(ServerPlayer p) {
        Social d = get(p.server);
        String id = d.memberOf.get(p.getUUID());
        List<Object> els = new ArrayList<>(), ink = new ArrayList<>();
        if (id != null) {
            for (String e : d.clanEls.getOrDefault(id, Map.of()).values()) els.add(JsonParser.parseString(e));
            for (var en : d.clanInk.getOrDefault(id, Map.of()).entrySet()) {
                String[] k = en.getKey().split("\\|");
                ink.add(Map.of("dim", k[0], "cx", Integer.parseInt(k[1]), "cz", Integer.parseInt(k[2]), "data", en.getValue()));
            }
        }
        Net.send(p, "mapClan", Map.of("els", els, "ink", ink));
    }

    static void sendScreens(ServerPlayer p) {
        Map<String, String> m = new HashMap<>();
        get(p.server).screens.forEach((k, v) -> m.put(k.toString(), v));
        Net.send(p, "screens", m);
        Net.send(p, "bank", get(p.server).bank);
    }

    /** Achievements arrive as our own toasts (vanilla's covered the HUD). */
    @SubscribeEvent
    public static void advancement(net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementEarnEvent e) {
        if (true) return;   // Minecraft's achievements are off in NETWORK (asked): no toast of ours either
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        e.getAdvancement().value().display().ifPresent(d -> {
            if (!d.shouldShowToast()) return;
            Fx.toast(p, Fx.YELLOW, "LOGRO DESBLOQUEADO", d.getTitle().getString().toUpperCase() + "|" + d.getDescription().getString());
        });
    }

    static final Map<UUID, net.minecraft.world.level.GameType> FLY = new HashMap<>();

    /** Who has the notebook open: the others see them holding it. Kept while the server runs. */
    static final Set<UUID> NOTEBOOKS = new HashSet<>();
    static void notebook(ServerPlayer p, boolean on) {
        if (on ? !NOTEBOOKS.add(p.getUUID()) : !NOTEBOOKS.remove(p.getUUID())) return;
        for (ServerPlayer t : p.server.getPlayerList().getPlayers()) if (t != p) Net.send(t, "nb", Map.of("u", p.getUUID().toString(), "on", on));
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) notebook(p, false);
        if (e.getEntity() instanceof ServerPlayer p) { var prev = FLY.remove(p.getUUID()); if (prev != null) p.setGameMode(prev); }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        p.server.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_ANNOUNCE_ADVANCEMENTS).set(false, p.server);
        for (ServerPlayer t : p.server.getPlayerList().getPlayers()) {   // who the operators are: they keep their own skin, the rest wear the uniform
            if (t != p && t.hasPermissions(2)) Net.send(p, "op", Map.of("u", t.getUUID().toString(), "on", true));
            if (t != p) Net.send(t, "op", Map.of("u", p.getUUID().toString(), "on", p.hasPermissions(2)));
        }
        Stickers.login(p);
        Market.login(p);
        for (UUID u : NOTEBOOKS) if (!u.equals(p.getUUID())) Net.send(p, "nb", Map.of("u", u.toString(), "on", true));
        if (!CityPlan.EXTRAS.equals(get(p.server).cfg.getOrDefault("extras", ""))) CityPlan.setExtras(get(p.server).cfg.getOrDefault("extras", ""));
        sync(p);
        sendMap(p);
        sendScreens(p);
        Net.send(p, "cfg", get(p.server).cfg);
    }

    /** Every 2 s: fresh positions for everyone who has friends or a clan online. */
    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 40 != 11) return;
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            Social d = get(e.getServer());
            if (!d.fr(p.getUUID()).isEmpty() || d.clanOf(p.getUUID()) != null || !d.rq(p.getUUID()).isEmpty()) sync(p);
        }
    }
}
