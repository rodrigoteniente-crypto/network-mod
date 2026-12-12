package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The chats (0.74): one with each friend ("d:a|b"), the groups you make ("g:…", as many as 8), and your clan's
 * ("c:clan", there by itself while the clan is: whoever is in the clan is in it). What is said is kept (the last 80
 * of each). A message is words (0), where you are (1), a call to your parcel (2) or the thing in your hand (3).
 */
final class Chat extends SavedData {
    static final int KEEP = 80, GROUPS = 8, PEOPLE = 12, TEXT = 200, CALL_MS = 5 * 60_000;

    static final class Room { String name = ""; final Set<UUID> members = new LinkedHashSet<>(); final List<CompoundTag> msgs = new ArrayList<>(); }
    final Map<String, Room> rooms = new LinkedHashMap<>();
    /** Until when each one has read each room. */
    final Map<UUID, Map<String, Long>> read = new HashMap<>();
    static final Map<UUID, Long> LAST = new HashMap<>();

    static Chat get(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Chat::new, Chat::load, null), "network_chat"); }

    static Chat load(CompoundTag t, net.minecraft.core.HolderLookup.Provider p) {
        Chat d = new Chat();
        CompoundTag rs = t.getCompound("rooms");
        for (String id : rs.getAllKeys()) {
            CompoundTag c = rs.getCompound(id);
            Room r = new Room();
            r.name = c.getString("name");
            for (Tag m : c.getList("members", Tag.TAG_STRING)) r.members.add(UUID.fromString(m.getAsString()));
            for (Tag m : c.getList("msgs", Tag.TAG_COMPOUND)) r.msgs.add((CompoundTag) m);
            d.rooms.put(id, r);
        }
        CompoundTag rd = t.getCompound("read");
        for (String u : rd.getAllKeys()) { Map<String, Long> m = new HashMap<>(); CompoundTag c = rd.getCompound(u); for (String id : c.getAllKeys()) m.put(id, c.getLong(id)); d.read.put(UUID.fromString(u), m); }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, net.minecraft.core.HolderLookup.Provider p) {
        CompoundTag rs = new CompoundTag();
        rooms.forEach((id, r) -> {
            CompoundTag c = new CompoundTag();
            c.putString("name", r.name);
            c.put("members", Social.list(r.members));
            ListTag l = new ListTag(); l.addAll(r.msgs); c.put("msgs", l);
            rs.put(id, c);
        });
        t.put("rooms", rs);
        CompoundTag rd = new CompoundTag();
        read.forEach((u, m) -> { CompoundTag c = new CompoundTag(); m.forEach(c::putLong); rd.put(u.toString(), c); });
        t.put("read", rd);
        return t;
    }

    static String dm(UUID a, UUID b) { return a.compareTo(b) < 0 ? "d:" + a + "|" + b : "d:" + b + "|" + a; }

    /** Who is in room id, as things stand now (a friend who is no friend any more: nobody; a clan: its members). */
    Set<UUID> members(MinecraftServer s, String id) {
        Social so = Social.get(s);
        if (id.startsWith("c:")) { Social.Clan c = so.clans.get(id.substring(2)); return c == null ? Set.of() : c.members; }
        if (id.startsWith("g:")) { Room r = rooms.get(id); return r == null ? Set.of() : r.members; }
        if (id.startsWith("d:")) {
            String[] w = id.substring(2).split("\\|");
            try {
                UUID a = UUID.fromString(w[0]), b = UUID.fromString(w[1]);
                if (w.length == 2 && id.equals(dm(a, b)) && (so.fr(a).contains(b) || Social.sameClan(so, a, b))) return Set.of(a, b);
            } catch (RuntimeException ignored) { }
        }
        return Set.of();
    }

    static Map<String, Object> plain(CompoundTag m) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("t", m.getLong("t")); o.put("u", m.getString("u")); o.put("n", m.getString("n")); o.put("k", m.getInt("k")); o.put("s", m.getString("s"));
        if (m.contains("dim")) { o.put("dim", m.getString("dim")); o.put("x", m.getInt("x")); o.put("y", m.getInt("y")); o.put("z", m.getInt("z")); }
        if (m.contains("it")) o.put("it", m.getString("it"));
        return o;
    }

    /** Your rooms: the clan's first, the groups, then each friend; with the last thing said and how many you have not read. */
    static void list(ServerPlayer p) {
        MinecraftServer s = p.server;
        Chat d = get(s);
        Social so = Social.get(s);
        UUID me = p.getUUID();
        List<Object> out = new ArrayList<>();
        String clan = so.memberOf.get(me);
        if (clan != null && so.clans.containsKey(clan)) out.add(d.row(s, me, "c:" + clan, 2, so.clans.get(clan).name, so.clans.get(clan).color, so.clans.get(clan).members.size(), ""));
        d.rooms.forEach((id, r) -> { if (id.startsWith("g:") && r.members.contains(me)) out.add(d.row(s, me, id, 1, r.name, 0, r.members.size(), "")); });
        Set<UUID> ppl = new LinkedHashSet<>(so.fr(me));
        if (clan != null && so.clans.containsKey(clan)) ppl.addAll(so.clans.get(clan).members);
        ppl.remove(me);
        for (UUID u : ppl) out.add(d.row(s, me, dm(me, u), 0, Social.name(s, u), Social.online(s, u) != null ? 1 : 0, 2, u.toString()));
        int[] lot = myLot(p);
        Net.send(p, "chList", Map.of("rooms", out, "onLot", lot != null, "open", Plots.get(s).open(me)));
    }

    Map<String, Object> row(MinecraftServer s, UUID me, String id, int kind, String name, int extra, int n, String other) {
        Room r = rooms.get(id);
        long seen = read.getOrDefault(me, Map.of()).getOrDefault(id, 0L);
        int unread = 0;
        if (r != null) for (CompoundTag m : r.msgs) if (m.getLong("t") > seen && !m.getString("u").equals(me.toString())) unread++;
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("id", id); o.put("kind", kind); o.put("name", name); o.put("x", extra); o.put("n", n); o.put("other", other); o.put("unread", unread);
        if (r != null && !r.msgs.isEmpty()) o.put("last", plain(r.msgs.get(r.msgs.size() - 1)));
        return o;
    }

    /** {i, j} of the lot of yours you stand on, or null. */
    static int[] myLot(ServerPlayer p) {
        if (p.level().dimension() != Plots.WORLD) return null;
        Plots pd = Plots.get(p.server);
        Long k = Plots.lotAt(p.blockPosition());
        return k != null && p.getUUID().equals(pd.lots.get(k)) ? new int[]{Plots.ki(k), Plots.kj(k)} : null;
    }

    static void msg(ServerPlayer p, String kind, JsonObject o) {
        MinecraftServer s = p.server;
        Chat d = get(s);
        Social so = Social.get(s);
        UUID me = p.getUUID();
        String id = Net.s(o, "id", "");
        switch (kind) {
            case "chList" -> list(p);
            case "chOpen" -> {
                if (!d.members(s, id).contains(me)) return;
                Room r = d.rooms.get(id);
                List<Object> l = new ArrayList<>();
                if (r != null) for (CompoundTag m : r.msgs) l.add(plain(m));
                List<Object> who = new ArrayList<>();
                for (UUID u : d.members(s, id)) who.add(Map.of("uuid", u.toString(), "name", Social.name(s, u), "online", Social.online(s, u) != null));
                d.read.computeIfAbsent(me, k -> new HashMap<>()).put(id, System.currentTimeMillis()); d.setDirty();
                Net.send(p, "chHist", Map.of("id", id, "msgs", l, "who", who));
            }
            case "chSeen" -> { if (d.members(s, id).contains(me)) { d.read.computeIfAbsent(me, k -> new HashMap<>()).put(id, System.currentTimeMillis()); d.setDirty(); } }
            case "chSend" -> {
                Set<UUID> to = d.members(s, id);
                if (!to.contains(me)) { Fx.err(p, "CHAT", "Ya no estás en ese chat."); return; }
                long now = System.currentTimeMillis();
                if (now - LAST.getOrDefault(me, 0L) < 500) return;   // (not a flood)
                LAST.put(me, now);
                int k = Net.i(o, "k", 0);
                CompoundTag m = new CompoundTag();
                m.putLong("t", now); m.putString("u", me.toString()); m.putString("n", p.getGameProfile().getName()); m.putInt("k", k);
                switch (k) {
                    case 0 -> {
                        String t = Net.s(o, "s", "").replaceAll("[\\p{Cntrl}§]", " ").trim();
                        if (t.isEmpty()) return;
                        m.putString("s", t.length() > TEXT ? t.substring(0, TEXT) : t);
                    }
                    case 1 -> { m.putString("dim", p.level().dimension().location().toString()); m.putInt("x", p.getBlockX()); m.putInt("y", p.getBlockY()); m.putInt("z", p.getBlockZ()); }
                    case 2 -> {   // "come to my parcel": only standing on it; a house shut to everyone opens to friends
                        int[] lot = myLot(p);
                        if (lot == null) { Fx.err(p, "CHAT", "Parate en tu parcela para invitar."); return; }
                        Plots pd = Plots.get(s);
                        if (pd.open(me) == 0) { pd.open.put(me, 1); pd.setDirty(); Plots.sync(p); Fx.toast(p, Fx.YELLOW, "TU CASA", "Pasó de NADIE a AMIGOS para que puedan entrar."); }
                        m.putInt("x", lot[0]); m.putInt("z", lot[1]); m.putInt("y", 0); m.putString("dim", "lot");
                    }
                    case 3 -> {
                        int slot = Net.i(o, "slot", -1);   // (0.74.2) the one chosen in your inventory (0-8 the bar, 9-35 the rest); none: the one in your hand
                        ItemStack st = slot >= 0 && slot < 36 ? p.getInventory().getItem(slot) : p.getMainHandItem();
                        if (st.isEmpty()) { Fx.err(p, "CHAT", "Ahí no hay nada para mostrar."); return; }
                        String snbt = st.save(p.registryAccess()).toString();
                        if (snbt.length() > 6000) snbt = new ItemStack(st.getItem(), st.getCount()).save(p.registryAccess()).toString();   // (a full backpack: only what it is)
                        m.putString("it", snbt);
                        m.putString("s", st.getHoverName().getString() + (st.getCount() > 1 ? " ×" + st.getCount() : ""));
                    }
                    default -> { return; }
                }
                Room r = d.rooms.computeIfAbsent(id, x -> new Room());
                r.msgs.add(m);
                while (r.msgs.size() > KEEP) r.msgs.remove(0);
                d.read.computeIfAbsent(me, x -> new HashMap<>()).put(id, now);
                d.setDirty();
                String title = id.startsWith("c:") ? "CLAN" : id.startsWith("g:") ? r.name : "";
                for (UUID u : to) { ServerPlayer t = Social.online(s, u); if (t != null) Net.send(t, "chMsg", Map.of("id", id, "m", plain(m), "room", title)); }
            }
            case "chGo" -> {   // a call to a parcel, taken: you appear in front of it (it lasts 5 minutes, and its owner still has to let you in)
                Room r = d.rooms.get(id);
                long t = Net.l(o, "t", 0);
                if (r == null || !d.members(s, id).contains(me)) return;
                for (CompoundTag m : r.msgs) {
                    if (m.getLong("t") != t || m.getInt("k") != 2) continue;
                    UUID host = UUID.fromString(m.getString("u"));
                    Plots pd = Plots.get(s);
                    long k = Plots.key(m.getInt("x"), m.getInt("z"));
                    if (System.currentTimeMillis() - t > CALL_MS) { Fx.err(p, "CHAT", "Esa invitación ya venció."); return; }
                    if (!host.equals(pd.lots.get(k)) || pd.open(host) == 0) { Fx.err(p, "CHAT", "Esa parcela ya no recibe visitas."); return; }
                    if (Loot.inPozo(p.level())) { Fx.err(p, "CHAT", "Desde el exterior no: volvé primero."); return; }
                    if (!host.equals(me) && !pd.lets(s, host, me) && pd.guestsOf(host).size() < pd.limit(host)) { pd.guestsOf(host).add(me); pd.setDirty(); }   // (0.75) called by its owner: a guest, so the house lets you in
                    front(p, host, k);
                    ServerPlayer h = Social.online(s, host);
                    if (h != null && h != p) Fx.toast(h, Fx.YELLOW, "TU CASA", p.getGameProfile().getName() + " llegó a tu parcela.");
                    return;
                }
            }
            case "chNew" -> {
                String nm = Net.s(o, "name", "").replaceAll("[\\p{Cntrl}§]", " ").trim();
                if (nm.length() < 2 || nm.length() > 18) { Fx.err(p, "CHAT", "Nombre del grupo: de 2 a 18 letras."); return; }
                long mine = d.rooms.entrySet().stream().filter(e -> e.getKey().startsWith("g:") && e.getValue().members.contains(me)).count();
                if (mine >= GROUPS) { Fx.err(p, "CHAT", "Estás en " + GROUPS + " grupos: salí de uno primero."); return; }
                Room r = new Room();
                r.name = nm.toUpperCase(); r.members.add(me);
                if (o.has("who") && o.get("who").isJsonArray()) for (var e : o.getAsJsonArray("who")) { try { UUID u = UUID.fromString(e.getAsString()); if (r.members.size() < PEOPLE && (so.fr(me).contains(u) || Social.sameClan(so, me, u))) r.members.add(u); } catch (RuntimeException ignored) { } }
                String gid = "g:" + UUID.randomUUID().toString().substring(0, 8);
                d.rooms.put(gid, r); d.setDirty();
                for (UUID u : r.members) { ServerPlayer t = Social.online(s, u); if (t != null) { list(t); if (t != p) Fx.toast(t, Fx.BONE, "CHAT", p.getGameProfile().getName() + " te sumó al grupo " + r.name + "."); } }
                Net.send(p, "chMade", Map.of("id", gid));
            }
            case "chAdd" -> {
                Room r = d.rooms.get(id);
                if (r == null || !id.startsWith("g:") || !r.members.contains(me)) return;
                try {
                    UUID u = UUID.fromString(Net.s(o, "uuid", ""));
                    if (!so.fr(me).contains(u) && !Social.sameClan(so, me, u)) return;
                    if (r.members.size() >= PEOPLE) { Fx.err(p, "CHAT", "El grupo está lleno (" + PEOPLE + ")."); return; }
                    if (r.members.add(u)) { d.setDirty(); for (UUID w : r.members) { ServerPlayer t = Social.online(s, w); if (t != null) list(t); } }
                } catch (IllegalArgumentException ignored) { }
            }
            case "chLeave" -> {
                Room r = d.rooms.get(id);
                if (r == null || !id.startsWith("g:") || !r.members.remove(me)) return;
                if (r.members.isEmpty()) d.rooms.remove(id);
                d.setDirty();
                list(p);
            }
            default -> { }
        }
    }

    /** In front of lot k, on the street nearest its build square, looking at it. */
    static void front(ServerPlayer p, UUID owner, long k) {
        var l = p.server.getLevel(Plots.WORLD);
        if (l == null) return;
        Plots d = Plots.get(p.server);
        d.ensureBuilt(l, k);
        int[] q = d.square(owner, k);
        int cx = Plots.lotX(Plots.ki(k)) + q[0] + q[2] / 2, cz = Plots.lotZ(Plots.kj(k)) + q[1] + q[2] / 2;
        int[][] dirs = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};
        int best = -1, bd = 999;
        for (int i = 0; i < 4; i++) for (int n = 1; n < 80; n++) if (Plots.lotAt(new BlockPos(cx + dirs[i][0] * n, Plots.GROUND, cz + dirs[i][1] * n)) == null) { if (n < bd) { bd = n; best = i; } break; }
        if (best < 0) { Plots.tp(p, owner, k); return; }
        Fx.travel(p);
        float yaw = (float) Math.toDegrees(Math.atan2(dirs[best][0], -dirs[best][1]));   // back towards the lot
        p.teleportTo(l, cx + dirs[best][0] * (bd + 1) + 0.5, Plots.GROUND + 1, cz + dirs[best][1] * (bd + 1) + 0.5, yaw, 0);
    }

    /** What a chat's self-check holds to: a room's id is the same from either side, and only its two can be in it. */
    static void selfCheck() {
        UUID a = new UUID(0, 1), b = new UUID(0, 2);
        if (!dm(a, b).equals(dm(b, a)) || !dm(a, b).startsWith("d:")) throw new IllegalStateException("chat dm id");
    }
}
