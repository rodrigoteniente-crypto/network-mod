package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Stickers, as in CS2: the admin makes them, capsules give one at random by rarity, you stick up to five on a kind of
 * thing you make (every one you craft comes out with them) or on your notebook, you can hand loose ones to someone,
 * peeling one loses it, and the admin can refund a purchase: the sticker goes, stuck or not, and the diamonds come back.
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = "network")
public final class Stickers extends SavedData {
    static final String TAG = "network_st", NOTEBOOK = "notebook", BAG = "backpack", SHIRT = "shirt", PANTS = "pants", CAPSULE = "network_capsule", STICKER = "network_sticker";
    static final String BAGSKIN = "network_bag";
    static final int[] BAG_PRICE = {20, 40, 40, 60, 60};
    static final String[] BAG_NAME = {"DE DÍA", "MILITAR MEDIANA", "DE MONTAÑA", "MILITAR GRANDE", "DE ASALTO"};
    static ItemStack bagItem(int m) {
        ItemStack st = new ItemStack(Items.LEATHER);
        CustomData.update(DataComponents.CUSTOM_DATA, st, t -> t.putInt(BAGSKIN, m));
        st.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("MOCHILA · " + BAG_NAME[Math.max(1, Math.min(BAG_NAME.length, m)) - 1]).withStyle(x -> x.withItalic(false)));
        st.set(DataComponents.MAX_STACK_SIZE, 1);
        return st;
    }
    static final String UNLOCK = "network_unlock";
    /** A backpack taken out to the inventory: its five setups (patches and charms), to sell or keep. */
    static final String BAGDATA = "network_bagdata", TEEDATA = "network_tee";
    /** Backpack m of yours out to a thing: off you if on, its setups inside it. */
    ItemStack packBag(ServerPlayer p, int m) {
        UUID u = p.getUUID();
        if (bagOn(u) == m) switchBag(p, 0, presetOf(u, 0));
        CompoundTag bd = new CompoundTag();
        var mine = designs.computeIfAbsent(u, k -> new HashMap<>());
        for (int q = 1; q <= 5; q++) { ListTag l = mine.remove("bag/" + m + "/" + q); if (l != null && !l.isEmpty()) bd.put("p" + q, l.copy()); }
        bd.putInt("sel", presetOf(u, m));
        ListTag bl = design(u, "bags");
        for (int i = bl.size() - 1; i >= 0; i--) if (bl.getCompound(i).getInt("m") == m) bl.remove(i);
        setDirty();
        ItemStack st = bagItem(m);
        CustomData.update(DataComponents.CUSTOM_DATA, st, t -> t.put(BAGDATA, bd));
        return st;
    }
    /** A backpack thing in slot i back among yours, with its setups. False if it is none or you have that one. */
    boolean unpackBag(ServerPlayer p, int i) {
        ItemStack st = p.getInventory().getItem(i);
        int m = data(st).getInt(BAGSKIN);
        UUID u = p.getUUID();
        if (m < 1 || m > BAG_PRICE.length) return false;
        if (bagsOf(u).contains(m)) { say(p, false, "Ya tenés esa mochila: esta la podés vender en el MERCADO."); return false; }
        CompoundTag bd = data(st).getCompound(BAGDATA);
        p.getInventory().setItem(i, ItemStack.EMPTY);
        CompoundTag c = new CompoundTag(); c.putInt("m", m); design(u, "bags").add(c);
        var mine = designs.computeIfAbsent(u, k -> new HashMap<>());
        for (int q = 1; q <= 5; q++) if (bd.contains("p" + q)) mine.put("bag/" + m + "/" + q, bd.getList("p" + q, 10).copy());
        if (bd.contains("sel")) { ListTag sl = design(u, "bagsel"); if (sl.isEmpty()) sl.add(new CompoundTag()); sl.getCompound(0).putInt("p" + m, bd.getInt("sel")); }
        setDirty();
        return true;
    }
    /** A notebook shell or keyboard you already had, out of a capsule again: a thing in the inventory, to sell or give (whoever lacks it gets it as soon as it is theirs). */
    static ItemStack unlockItem(String what, String name) {
        ItemStack st = new ItemStack(Items.PAPER);
        CustomData.update(DataComponents.CUSTOM_DATA, st, t -> t.putString(UNLOCK, what));
        st.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name).withStyle(x -> x.withItalic(false)));
        st.set(DataComponents.MAX_STACK_SIZE, 1);
        return st;
    }
    java.util.List<Integer> ownList(UUID u, String key) { java.util.List<Integer> out = new ArrayList<>(java.util.List.of(0)); for (var e : design(u, key)) { int n = ((CompoundTag) e).getInt("n"); if (!out.contains(n)) out.add(n); } return out; }
    java.util.List<Integer> shellsOf(UUID u) { return ownList(u, "shells"); }
    java.util.List<Integer> keysOf(UUID u) { return ownList(u, "keyst"); }
    /** The notebook's shell and keyboard in use. */
    java.util.List<Integer> nbStyle(UUID u) { ListTag l = design(u, "nbsel"); return l.isEmpty() ? java.util.List.of(0, 0) : java.util.List.of(l.getCompound(0).getInt("s"), l.getCompound(0).getInt("k")); }
    /** The look of your name in use (0: plain). */
    int nameSel(UUID u) { ListTag l = design(u, "namesel"); return l.isEmpty() ? 0 : l.getCompound(0).getInt("n"); }
    void own(UUID u, String key, int n) { CompoundTag c = new CompoundTag(); c.putInt("n", n); design(u, key).add(c); setDirty(); }
    java.util.List<Integer> skinOf(UUID u) { ListTag l = design(u, "skin"); return l.isEmpty() ? java.util.List.of(-1, 0) : java.util.List.of(l.getCompound(0).getInt("rgb"), l.getCompound(0).getInt("tex")); }
    int bagOn(UUID u) { ListTag l = design(u, BAGSKIN); return l.isEmpty() ? 0 : l.getCompound(0).getInt("m"); }
    /** The shop's backpacks you own (they are not things in the inventory: they show up beside it, and one is worn at a time). */
    java.util.List<Integer> bagsOf(UUID u) { java.util.List<Integer> out = new ArrayList<>(); for (var e : design(u, "bags")) out.add(((CompoundTag) e).getInt("m")); return out; }
    /** Which of its five setups each backpack has on (1..5). */
    int presetOf(UUID u, int m) { ListTag l = design(u, "bagsel"); int p = l.isEmpty() ? 1 : l.getCompound(0).getInt("p" + m); return p < 1 || p > 5 ? 1 : p; }
    /** Put on backpack m with its setup p: what the one on now has goes back to its own place, and that one's comes out. Patches and charms stay where they were saved. */
    void switchBag(ServerPlayer p, int m, int pre) {
        UUID u = p.getUUID();
        int m0 = bagOn(u), p0 = presetOf(u, m0);
        ListTag cur = design(u, BAG);
        strip(cur);
        designs.computeIfAbsent(u, k -> new HashMap<>()).put("bag/" + m0 + "/" + p0, cur.copy());
        cur.clear();
        for (var e : design(u, "bag/" + m + "/" + pre)) cur.add(e.copy());
        ListTag on = design(u, BAGSKIN);
        on.clear();
        if (m > 0) { CompoundTag c = new CompoundTag(); c.putInt("m", m); on.add(c); }
        ListTag sel = design(u, "bagsel");
        if (sel.isEmpty()) sel.add(new CompoundTag());
        sel.getCompound(0).putInt("p" + m, pre);
        setDirty();
        Fx.sound(p, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.8f, 1.1f);
        for (ServerPlayer t : p.server.getPlayerList().getPlayers()) tellNotebook(p, t);
        send(p);
    }
    /** A backpack bought before they stopped being things: from the inventory to the ones you own. */
    void unpackBags(ServerPlayer p) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            int m = data(p.getInventory().getItem(i)).getInt(BAGSKIN);
            String un = data(p.getInventory().getItem(i)).getString(UNLOCK);
            if (!un.isEmpty()) {   // a shell or a keyboard: yours as soon as you lack it; one you have stays a thing (to sell)
                String[] w = un.split(":");
                int n = w.length == 2 ? Integer.parseInt(w[1]) : -1;
                String key = w[0].equals("shell") ? "shells" : w[0].equals("keys") ? "keyst" : w[0].equals("name") ? "names" : null;
                if (key == null || n < 1 || ownList(p.getUUID(), key).contains(n)) continue;
                p.getInventory().setItem(i, ItemStack.EMPTY);
                own(p.getUUID(), key, n);
                continue;
            }
            if (m < 1 || m > BAG_PRICE.length) continue;
            if (bagsOf(p.getUUID()).contains(m) || data(p.getInventory().getItem(i)).contains(BAGDATA)) continue;   // one you already have, or one you took out, stays a thing in your inventory (to sell, or give)
            p.getInventory().setItem(i, ItemStack.EMPTY);
            CompoundTag c = new CompoundTag(); c.putInt("m", m); design(p.getUUID(), "bags").add(c); setDirty();
        }
    }
    static final int MAX = 5, NB_MAX = 10;   // (the notebook's cover takes more: they can be small)

    /** kind: 0 a sticker, 1 a patch (for the backpack and, later, clothes), 2 a charm (it hangs). */
    record Def(int id, String name, String key, int rar, boolean on, boolean holo, int kind, String col, String maker, String makerId, int state, int buy, String lk) {
        Def(int id, String name, String key, int rar, boolean on, boolean holo, int kind) { this(id, name, key, rar, on, holo, kind, "", "", "", 0, 0, ""); }
        /** A player's, from the workshop at home: never out of a capsule, green instead of a rarity; its copies all carry one purchase number (buy), so taking it back takes them all. */
        boolean made() { return !maker.isEmpty(); }
        Def set(String name, String key, int rar, boolean on, boolean holo, String col, int state, int buy) { return new Def(id, name, key, rar, on, holo, kind, col, maker, makerId, state, buy, lk); }
        /** lk: where it shines, for a holographic one (a picture of the same size: white where the brush went), or "". */
        Def lit(String l) { return new Def(id, name, key, rar, on, holo, kind, col, maker, makerId, state, buy, l); }
    }
    /** The workshop: what it costs once, what each copy costs, how many designs each may have (not counting the turned down), how many waiting at once. */
    static final int TALLER = 500, COPY = 25, MAX_MADE = 12, MAX_WAIT = 3;
    /** state: 0 in use, 1 waiting for the owner to look at it, 2 turned down. */
    static final int GREEN = 0x53FC18;
    /** Who bought the workshop. */
    final Set<UUID> makers = new HashSet<>();
    /** Copies made of each player's design. */
    final Map<Integer, Integer> minted = new HashMap<>();
    static final String[] KIND = {"STICKER", "PARCHE", "COLGANTE", "REMERA"};

    final Map<Integer, Def> defs = new LinkedHashMap<>();
    final Map<UUID, List<int[]>> owned = new HashMap<>();              // loose ones: {sticker, purchase}
    final Map<UUID, Map<String, ListTag>> designs = new HashMap<>();   // what you stuck, by kind of thing (or the notebook)
    final List<CompoundTag> log = new ArrayList<>();                   // purchases
    final Set<Integer> gone = new HashSet<>();                         // designs the admin deleted: off the catalog and the capsule; the ones already out keep working
    final Set<Integer> revoked = new HashSet<>();                      // refunded purchases: their stickers show nowhere
    final Map<UUID, Integer> owed = new HashMap<>();
    /** Stickers on blocks out in the world, by dimension and place. Each: where on which face, how worn (peeling), and whether it came with the block. */
    final Map<String, Map<Long, ListTag>> world = new HashMap<>();                   // diamonds to hand back to someone who was away
    /** A chest's half while it is part of a double chest: what the double carries there (its own stickers hide meanwhile, and these go when it is split). */
    final Map<String, Map<Long, ListTag>> dbl = new HashMap<>();
    int price = 1, nextId = 1, nextBuy = 1;
    int[] odds = {80, 16, 3, 1};
    /** The capsules the owner made for the shop: {id, name, price, pill, sign, font, groups, on}. */
    final ListTag caps = new ListTag();
    int nextCap = 3;
    {   // the first two (a new world, or one from before capsules): blue for things to stick and the notebook, red for clothes and backpacks
        caps.add(cap(1, "CÁPSULA AZUL", 10, 0x2F7BFF, 0x2F7BFF, 0, 1 | 2 | 4 | 8 | 16));
        caps.add(cap(2, "CÁPSULA ROJA", 10, 0xFF1F3D, 0xFF1F3D, 0, 32 | 64 | 128 | 256 | 512));
    }
    static CompoundTag cap(int id, String name, int price, int pill, int sign, int font, int groups) {
        CompoundTag c = new CompoundTag();
        c.putInt("id", id); c.putString("name", name); c.putInt("price", price); c.putInt("pill", pill); c.putInt("sign", sign); c.putInt("font", font); c.putInt("groups", groups); c.putBoolean("on", true);
        return c;
    }
    CompoundTag capOf(int id) { for (var e : caps) if (((CompoundTag) e).getInt("id") == id) return (CompoundTag) e; return null; }
    /** What each kind costs (sticker, patch, charm, shirt), and in what: the admin sets both. */
    int[] prices = {1, 1, 1, 1};
    String[] coins = {"minecraft:diamond", "minecraft:diamond", "minecraft:diamond", "minecraft:diamond"};

    net.minecraft.world.item.Item coin(int kind) { return BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(coins[kind])); }

    static Stickers get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Stickers::new, Stickers::load, null), "network_stickers");
    }

    static Stickers load(CompoundTag t, HolderLookup.Provider pr) {
        Stickers d = new Stickers();
        d.price = Math.max(0, t.getInt("price")); d.nextId = Math.max(1, t.getInt("nextId")); d.nextBuy = Math.max(1, t.getInt("nextBuy"));
        if (t.getIntArray("odds").length == 4) d.odds = t.getIntArray("odds");
        if (t.getIntArray("prices").length == 4) d.prices = t.getIntArray("prices"); else java.util.Arrays.fill(d.prices, d.price);
        for (int i = 0; i < 4; i++) if (!t.getString("coin" + i).isEmpty()) d.coins[i] = t.getString("coin" + i);
        for (var e : t.getList("defs", 10)) { CompoundTag c = (CompoundTag) e; d.defs.put(c.getInt("id"), new Def(c.getInt("id"), c.getString("name"), c.getString("key"), c.getInt("rar"), c.getBoolean("on"), c.getBoolean("holo"), c.getInt("kind"), c.getString("col"), c.getString("maker"), c.getString("makerId"), c.getInt("state"), c.getInt("buy"), c.getString("lk"))); }
        for (var e : t.getList("makers", 8)) try { d.makers.add(UUID.fromString(e.getAsString())); } catch (Exception ex) { }
        CompoundTag mt = t.getCompound("minted");
        for (String k : mt.getAllKeys()) try { d.minted.put(Integer.parseInt(k), mt.getInt(k)); } catch (Exception ex) { }
        CompoundTag o = t.getCompound("owned");
        for (String k : o.getAllKeys()) { int[] a = o.getIntArray(k); List<int[]> l = new ArrayList<>(); for (int i = 0; i + 1 < a.length; i += 2) l.add(new int[]{a[i], a[i + 1]}); d.owned.put(UUID.fromString(k), l); }
        CompoundTag ds = t.getCompound("designs");
        for (String k : ds.getAllKeys()) { CompoundTag c = ds.getCompound(k); Map<String, ListTag> m = new HashMap<>(); for (String it : c.getAllKeys()) m.put(it, c.getList(it, 10)); d.designs.put(UUID.fromString(k), m); }
        for (var e : t.getList("log", 10)) d.log.add((CompoundTag) e);
        if (t.contains("caps")) { d.caps.clear(); d.caps.addAll(t.getList("caps", 10)); d.nextCap = Math.max(1, t.getInt("nextCap")); }
        for (int n : t.getIntArray("revoked")) d.revoked.add(n);
        for (int n : t.getIntArray("gone")) d.gone.add(n);
        CompoundTag wd = t.getCompound("world");
        for (String dim : wd.getAllKeys()) { CompoundTag c = wd.getCompound(dim); Map<Long, ListTag> m = new HashMap<>(); for (String k : c.getAllKeys()) m.put(Long.parseLong(k), c.getList(k, 10)); d.world.put(dim, m); }
        CompoundTag ow = t.getCompound("owed");
        for (String k : ow.getAllKeys()) d.owed.put(UUID.fromString(k), ow.getInt(k));
        CompoundTag db = t.getCompound("dbl");
        for (String dim : db.getAllKeys()) { CompoundTag c = db.getCompound(dim); Map<Long, ListTag> m = new HashMap<>(); for (String k : c.getAllKeys()) m.put(Long.parseLong(k), c.getList(k, 10)); d.dbl.put(dim, m); }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider pr) {
        t.putInt("price", price); t.putInt("nextId", nextId); t.putInt("nextBuy", nextBuy); t.putIntArray("odds", odds); t.putIntArray("prices", prices);
        for (int i = 0; i < 4; i++) t.putString("coin" + i, coins[i]);
        ListTag dl = new ListTag();
        for (Def f : defs.values()) { CompoundTag c = new CompoundTag(); c.putInt("id", f.id); c.putString("name", f.name); c.putString("key", f.key); c.putInt("rar", f.rar); c.putBoolean("on", f.on); c.putBoolean("holo", f.holo); c.putInt("kind", f.kind);
            if (!f.col.isEmpty()) c.putString("col", f.col);
            if (!f.lk.isEmpty()) c.putString("lk", f.lk);
            if (f.made()) { c.putString("maker", f.maker); c.putString("makerId", f.makerId); c.putInt("state", f.state); c.putInt("buy", f.buy); }
            dl.add(c); }
        t.put("defs", dl);
        ListTag mk = new ListTag(); for (UUID u : makers) mk.add(net.minecraft.nbt.StringTag.valueOf(u.toString())); t.put("makers", mk);
        CompoundTag mt = new CompoundTag(); minted.forEach((k, v) -> mt.putInt(String.valueOf(k), v)); t.put("minted", mt);
        CompoundTag o = new CompoundTag();
        owned.forEach((u, l) -> { int[] a = new int[l.size() * 2]; for (int i = 0; i < l.size(); i++) { a[i * 2] = l.get(i)[0]; a[i * 2 + 1] = l.get(i)[1]; } o.putIntArray(u.toString(), a); });
        t.put("owned", o);
        CompoundTag ds = new CompoundTag();
        designs.forEach((u, m) -> { CompoundTag c = new CompoundTag(); m.forEach(c::put); ds.put(u.toString(), c); });
        t.put("designs", ds);
        ListTag lg = new ListTag(); lg.addAll(log); t.put("log", lg);
        t.put("caps", caps.copy()); t.putInt("nextCap", nextCap);
        t.putIntArray("revoked", revoked.stream().mapToInt(Integer::intValue).toArray());
        t.putIntArray("gone", gone.stream().mapToInt(Integer::intValue).toArray());
        CompoundTag wd = new CompoundTag();
        world.forEach((dim, m) -> { CompoundTag c = new CompoundTag(); m.forEach((k, l) -> { if (!l.isEmpty()) c.put(Long.toString(k), l); }); wd.put(dim, c); });
        t.put("world", wd);
        CompoundTag db = new CompoundTag();
        dbl.forEach((dim, m) -> { CompoundTag c = new CompoundTag(); m.forEach((k, l) -> { if (!l.isEmpty()) c.put(Long.toString(k), l); }); db.put(dim, c); });
        t.put("dbl", db);
        CompoundTag ow = new CompoundTag(); owed.forEach((u, n) -> ow.putInt(u.toString(), n)); t.put("owed", ow);
        return t;
    }

    List<int[]> mine(UUID u) { return owned.computeIfAbsent(u, k -> new ArrayList<>()); }
    ListTag design(UUID u, String what) { return designs.computeIfAbsent(u, k -> new HashMap<>()).computeIfAbsent(what, k -> new ListTag()); }

    /** How many of design id that thing is or carries (loose, or stuck on it). */
    static int holds(ItemStack st, int id) {
        if (st.isEmpty()) return 0;
        CompoundTag t = data(st);
        int n = t.contains(STICKER) && t.getCompound(STICKER).getInt("i") == id ? st.getCount() : 0;
        for (var e : t.getList(TAG, 10)) if (((CompoundTag) e).getInt("i") == id) n++;
        return n;
    }

    /** A design of a player's that was just approved: its first copy, free, to its maker's inventory (to stick, give or sell). */
    void firstCopy(ServerPlayer p, Def f) {
        if (f == null) return;
        hand(p, sticker(f, f.buy));
        minted.merge(f.id, 1, Integer::sum);
        setDirty();
        Persist.soon(p);
    }

    /** Purchase n is void: its stickers go from everywhere they are, stuck or loose, and from the market. */
    void revoke(MinecraftServer s, int n) {
        revoked.add(n);
        owned.values().forEach(l -> l.removeIf(a -> a[1] == n));
        designs.values().forEach(m -> m.values().forEach(this::strip));
        world.values().forEach(m -> m.values().forEach(this::strip));
        for (ServerPlayer t : s.getPlayerList().getPlayers()) {   // off what they carry now; anything put away stops showing it and cannot be used
            for (int i = 0; i < t.getInventory().getContainerSize(); i++) {
                ItemStack st = t.getInventory().getItem(i);
                CompoundTag td = data(st);
                if (td.getInt(CAPSULE) == n && td.contains(CAPSULE) || td.getCompound(STICKER).getInt("p") == n && td.contains(STICKER)) { t.getInventory().setItem(i, ItemStack.EMPTY); continue; }
                if (!td.contains(TAG)) continue;
                ListTag l = td.getList(TAG, 10);
                if (strip(l)) write(st, l);
            }
        }
        Market mk = Market.get(s);
        if (mk.list.values().removeIf(x -> { CompoundTag td = data(x.item()); return td.contains(STICKER) && td.getCompound(STICKER).getInt("p") == n; })) mk.setDirty();
        setDirty();
    }

    /** A purchase handed back: what it gave goes, what was paid returns (now, or when they come back). */
    void refund(MinecraftServer s, CompoundTag c) {
        c.putBoolean("back", true);
        revoke(s, c.getInt("n"));
        UUID buyer = c.getUUID("u");
        ServerPlayer b = s.getPlayerList().getPlayer(buyer);
        var paid = c.getString("coin").isEmpty() ? Items.DIAMOND : BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(c.getString("coin")));
        if (b != null && paid != Items.DIAMOND) { for (int left = c.getInt("price"); left > 0; left -= 64) hand(b, new ItemStack(paid, Math.min(64, left))); Fx.toast(b, Fx.CYAN, "TIENDA", "REEMBOLSO|Te devolvieron lo que pagaste."); }
        else if (b != null) { give(b, c.getInt("price")); Fx.toast(b, Fx.CYAN, "STICKERS", "REEMBOLSO|Te devolvieron " + c.getInt("price") + " diamantes."); }
        else owed.merge(buyer, c.getInt("price"), Integer::sum);   // shortcut: someone away gets it back in diamonds whatever they paid in; keep the coin when shops sell in many
        setDirty();
    }

    /** After taking things back: everyone sees the world, the notebooks and the lists as they are now. */
    void told(MinecraftServer s) {
        for (ServerPlayer t : s.getPlayerList().getPlayers()) sendWorld(t);
        for (ServerPlayer t : s.getPlayerList().getPlayers()) for (ServerPlayer w : s.getPlayerList().getPlayers()) tellNotebook(t, w);
        all(s);
    }

    /** Takes the refunded ones off a list; true if any went. */
    boolean strip(ListTag l) { return l.removeIf(e -> revoked.contains(((CompoundTag) e).getInt("p"))); }

    static void write(ItemStack st, ListTag l) {
        CustomData.update(DataComponents.CUSTOM_DATA, st, t -> { if (l.isEmpty()) t.remove(TAG); else t.put(TAG, l.copy()); });
        st.set(DataComponents.MAX_STACK_SIZE, l.isEmpty() ? st.getItem().getDefaultMaxStackSize() : 1);   // with stickers it is one of a kind: it does not stack with others
    }

    static CompoundTag data(ItemStack st) {
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        return cd == null ? new CompoundTag() : cd.copyTag();
    }

    /** A capsule you carry: right click opens it. It remembers the purchase it came from. */
    static ItemStack capsule(int n) {
        ItemStack st = new ItemStack(Items.PAPER);
        CustomData.update(DataComponents.CUSTOM_DATA, st, t -> t.putInt(CAPSULE, n));
        st.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("CÁPSULA DE STICKERS").withStyle(x -> x.withItalic(false).withColor(0xFF1F3D)));
        st.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(net.minecraft.network.chat.Component.literal("Contiene: 1 sticker al azar").withStyle(x -> x.withItalic(false).withColor(0xC9C9C4)))));
        return st;
    }

    static final int[] RAR = {0x9A9A96, 0x3B82F6, 0x9B4DFF, 0xFF8A1F};

    /** A loose sticker you carry: right click chooses what to stick it on. */
    static ItemStack sticker(Def f, int n) {
        ItemStack st = new ItemStack(Items.PAPER);
        CustomData.update(DataComponents.CUSTOM_DATA, st, t -> { CompoundTag c = new CompoundTag(); c.putInt("i", f.id); c.putString("k", f.key); c.putInt("p", n); c.putInt("t", f.kind); t.put(STICKER, c); });
        st.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(KIND[Math.max(0, Math.min(3, f.kind))] + " · " + f.name).withStyle(x -> x.withItalic(false).withColor(f.made() ? GREEN : RAR[Math.max(0, Math.min(3, f.rar))])));
        if (f.made()) st.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(net.minecraft.network.chat.Component.literal("HECHO POR " + f.maker.toUpperCase()).withStyle(x -> x.withItalic(false).withColor(GREEN)))));
        return st;
    }

    /** The answer to what you just tried, written on the notebook's page itself (a toast does not show over it). */
    static void say(ServerPlayer p, boolean ok, String text) { Net.send(p, "stSay", Map.of("ok", ok, "text", text)); if (ok) Fx.toast(p, Fx.CYAN, "STICKERS", text); else Fx.err(p, "STICKERS", text); }

    static boolean full(net.minecraft.world.level.block.state.BlockState b) { return b.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO); }

    /** What takes stickers: weapons, tools, armour, the elytra; and a whole block, when it is the only one of its stack. */
    static boolean allowed(ItemStack st) {
        var it = st.getItem();
        if (it instanceof net.minecraft.world.item.MinecartItem) return false;   // (minecarts: not personalized)
        if (it instanceof net.minecraft.world.item.BlockItem bi) return st.getCount() == 1 && (full(bi.getBlock().defaultBlockState()) || bi.getBlock() instanceof net.minecraft.world.level.block.ChestBlock);
        return it instanceof net.minecraft.world.item.SwordItem || it instanceof net.minecraft.world.item.ProjectileWeaponItem || it instanceof net.minecraft.world.item.TridentItem || it instanceof net.minecraft.world.item.ShieldItem
            || it instanceof net.minecraft.world.item.MaceItem || it instanceof net.minecraft.world.item.DiggerItem || it instanceof net.minecraft.world.item.ArmorItem || it instanceof net.minecraft.world.item.ElytraItem
            || it instanceof net.minecraft.world.item.FishingRodItem || it instanceof net.minecraft.world.item.BoatItem || it instanceof net.minecraft.world.item.MinecartItem;   // (DISEÑOS has slots for these too)
    }

    // a block's faces as StickerFx draws them: south, north, east, west, up, down; each with its top-left corner, its right and its down
    public static final float[][] FO = {{0, 1, 1}, {1, 1, 0}, {1, 1, 1}, {0, 1, 0}, {0, 1, 0}, {0, 0, 1}}, FU = {{1, 0, 0}, {-1, 0, 0}, {0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {1, 0, 0}}, FV = {{0, -1, 0}, {0, -1, 0}, {0, -1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    static int face(net.minecraft.core.Direction d) { return switch (d) { case SOUTH -> 0; case NORTH -> 1; case EAST -> 2; case WEST -> 3; case UP -> 4; default -> 5; }; }
    static final Map<UUID, Object[]> PLACING = new HashMap<>();   // the stickers of the block you are putting down this tick

    Map<Long, ListTag> at(net.minecraft.world.level.Level l) { return world.computeIfAbsent(l.dimension().location().toString(), k -> new HashMap<>()); }
    Map<Long, ListTag> dblAt(net.minecraft.world.level.Level l) { return dbl.computeIfAbsent(l.dimension().location().toString(), k -> new HashMap<>()); }

    static boolean chest(net.minecraft.world.level.block.state.BlockState b) { return b.getBlock() instanceof net.minecraft.world.level.block.ChestBlock; }
    static boolean dbl(net.minecraft.world.level.block.state.BlockState b) { return chest(b) && b.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE; }
    /** The list a sticker goes to on that block now: a double chest's own, or the block's. */
    ListTag listAt(net.minecraft.world.level.Level l, net.minecraft.core.BlockPos pos) { return (dbl(l.getBlockState(pos)) ? dblAt(l) : at(l)).computeIfAbsent(pos.asLong(), k -> new ListTag()); }

    static Map<String, Object> spot(net.minecraft.core.BlockPos pos, ListTag l, ListTag dl) { return Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "l", plain(l), "d", plain(dl == null ? new ListTag() : dl)); }

    /** Everyone in that world sees what is on that block now. */
    static void tell(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos pos, ListTag list) {
        Stickers d = get(l.getServer());
        ListTag own = d.at(l).getOrDefault(pos.asLong(), new ListTag()), dl = d.dblAt(l).get(pos.asLong());
        for (ServerPlayer t : l.players()) Net.send(t, "stW", spot(pos, own, dl));
    }

    /** All the stickers of the world you are in. shortcut: the whole dimension at once, send by region when there are thousands. */
    static void sendWorld(ServerPlayer p) {
        Stickers d = get(p.server);
        List<Object> out = new ArrayList<>();
        Map<Long, ListTag> db = d.dblAt(p.level());
        java.util.Set<Long> keys = new java.util.HashSet<>(d.at(p.level()).keySet()); keys.addAll(db.keySet());
        for (long k : keys) { ListTag l = d.at(p.level()).get(k), dl = db.get(k); if ((l != null && !l.isEmpty()) || (dl != null && !dl.isEmpty())) out.add(spot(net.minecraft.core.BlockPos.of(k), l == null ? new ListTag() : l, dl)); }
        Net.send(p, "stWAll", Map.of("list", out));
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void moved(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e) { if (e.getEntity() instanceof ServerPlayer p) sendWorld(p); }
    @net.neoforged.bus.api.SubscribeEvent
    public static void back(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent e) { if (e.getEntity() instanceof ServerPlayer p) sendWorld(p); }

    /**
     * On a block: a sticker in your hand goes on the face you click (where you may build); a block that carries stickers
     * takes them along when you put it down; and crouching, with an empty hand, holding the click peels the top one off
     * little by little: it wears, and it is lost when it comes off.
     */
    @net.neoforged.bus.api.SubscribeEvent
    public static void useOn(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND || e.getFace() == null) return;
        ItemStack st = e.getItemStack();
        CompoundTag t = data(st);
        var pos = e.getPos();
        var level = p.serverLevel();
        Stickers d = get(p.server);
        int f = face(e.getFace());
        if (t.contains(CAPSULE)) { e.setCanceled(true); e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS); return; }
        if (t.contains(STICKER)) {
            if (!p.isShiftKeyDown()) { e.setUseBlock(net.neoforged.neoforge.common.util.TriState.FALSE); return; }   // without shift: the notebook opens to choose where it goes (and a chest does not open)
            e.setCanceled(true);
            e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            CompoundTag sc = t.getCompound(STICKER);
            if (d.revoked.contains(sc.getInt("p"))) { st.shrink(1); return; }
            if (sc.getInt("t") != 0) { say(p, false, "Los parches y los colgantes van en la mochila."); return; }
            if (!full(level.getBlockState(pos)) && !chest(level.getBlockState(pos))) { say(p, false, "Solo sobre bloques enteros y cofres."); return; }
            if (Plots.access(p, level, pos) != Plots.Access.OWNER) { say(p, false, "Acá no podés pegar: no es tu lugar."); return; }
            ListTag l = d.listAt(level, pos);
            d.strip(l);
            if (l.size() >= MAX) { say(p, false, "Entran " + MAX + " por bloque."); return; }
            var h = e.getHitVec().getLocation();
            float hx = (float) (h.x - pos.getX()) - FO[f][0], hy = (float) (h.y - pos.getY()) - FO[f][1], hz = (float) (h.z - pos.getZ()) - FO[f][2];
            CompoundTag c = new CompoundTag();
            c.putInt("i", sc.getInt("i")); c.putString("k", sc.getString("k")); c.putInt("p", sc.getInt("p")); c.putInt("f", f);
            c.putFloat("x", Math.max(0.02f, Math.min(0.98f, hx * FU[f][0] + hy * FU[f][1] + hz * FU[f][2]))); c.putFloat("y", Math.max(0.02f, Math.min(0.98f, hx * FV[f][0] + hy * FV[f][1] + hz * FV[f][2])));
            c.putFloat("r", p.getRandom().nextInt(21) - 10);   // by hand: never quite straight
            l.add(c);
            st.shrink(1);
            d.setDirty();
            tell(level, pos, l);
            Fx.sound(p, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_PLACE, 0.7f, 1.5f);
            return;
        }
        if (st.getItem() instanceof net.minecraft.world.item.BlockItem && t.contains(TAG)) { PLACING.put(p.getUUID(), new Object[]{t.getList(TAG, 10), p.server.getTickCount()}); return; }
        ListTag l = (dbl(level.getBlockState(pos)) ? d.dblAt(level) : d.at(level)).get(pos.asLong());
        if (!st.isEmpty() || !p.isShiftKeyDown() || l == null) return;
        for (int i = l.size() - 1; i >= 0; i--) {
            CompoundTag c = l.getCompound(i);
            if (c.getInt("f") != f) continue;
            e.setCanceled(true);
            e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            if (Plots.access(p, level, pos) != Plots.Access.OWNER) return;
            c.putFloat("w", c.getFloat("w") + 0.04f);   // about five seconds of holding
            if (c.getFloat("w") >= 1) { l.remove(i); Fx.sound(p, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_BREAK, 0.7f, 1.3f); }
            else if (p.server.getTickCount() % 8 < 4) Fx.sound(p, net.minecraft.sounds.SoundEvents.WOOL_BREAK, 0.4f, 1.6f);
            d.setDirty();
            tell(level, pos, l);
            return;
        }
    }

    @net.neoforged.bus.api.SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void placed(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e) {
        if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer p)) return;
        Object[] pl = PLACING.remove(p.getUUID());
        if (pl == null || p.server.getTickCount() - (Integer) pl[1] > 1) return;
        Stickers d = get(p.server);
        ListTag l = ((ListTag) pl[0]).copy();
        d.strip(l);
        for (var c : l) ((CompoundTag) c).putBoolean("b", true);   // they are the block's: breaking it gives it back with them
        d.at(p.level()).put(e.getPos().asLong(), l);
        d.setDirty();
        tell(p.serverLevel(), e.getPos(), l);
    }

    /** A block with its own stickers comes back to your inventory with them; the ones stuck on it afterwards are lost with it. */
    @net.neoforged.bus.api.SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void broken(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) {
        if (e.isCanceled() || !(e.getPlayer() instanceof ServerPlayer p)) return;
        Stickers d = get(p.server);
        if (dbl(e.getState())) {   // a double chest split: what the double carried goes, from both halves
            var other = e.getPos().relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(e.getState()));
            boolean had = d.dblAt(p.level()).remove(e.getPos().asLong()) != null | d.dblAt(p.level()).remove(other.asLong()) != null;
            if (had) { d.setDirty(); tell(p.serverLevel(), other, null); }
        }
        ListTag l = d.at(p.level()).remove(e.getPos().asLong());
        if (l == null) { tell(p.serverLevel(), e.getPos(), null); return; }
        d.setDirty();
        var pos = e.getPos().immutable();
        tell(p.serverLevel(), pos, new ListTag());
        ListTag own = new ListTag();
        for (var c : l) if (((CompoundTag) c).getBoolean("b") && !d.revoked.contains(((CompoundTag) c).getInt("p"))) { CompoundTag k = ((CompoundTag) c).copy(); k.remove("b"); k.remove("w"); own.add(k); }
        if (own.isEmpty()) return;
        ItemStack it = new ItemStack(e.getState().getBlock().asItem());
        if (it.isEmpty()) return;
        if (e.getLevel().getBlockEntity(pos) instanceof RadioBlockEntity rb) CustomData.update(DataComponents.CUSTOM_DATA, it, t -> { CompoundTag c = new CompoundTag(); c.putString("s", rb.station); c.putBoolean("on", rb.on); t.put(Radios.TAG, c); });   // (a radio keeps its station)
        write(it, own);
        e.setCanceled(true);   // (no loose drop: it goes to your hands)
        hand(p, it);
        p.server.execute(() -> p.serverLevel().destroyBlock(pos, false));
    }

    /** The paintings mod's things are bought in the shop only: their recipes go. shortcut: on start only, a /reload brings them back until the next start. */
    @net.neoforged.bus.api.SubscribeEvent
    public static void started(net.neoforged.neoforge.event.server.ServerStartedEvent e) {
        var rm = e.getServer().getRecipeManager();
        var keep = rm.getRecipes().stream().filter(h -> !BuiltInRegistries.ITEM.getKey(h.value().getResultItem(e.getServer().registryAccess()).getItem()).getNamespace().equals("immersive_paintings")).toList();
        if (keep.size() != rm.getRecipes().size()) rm.replaceRecipes(keep);
    }

    /**
     * The server's performance recording (debug/*.jfr) was left running on the real server: 25 GB in a week filled its disk (12/2026).
     * At start: any recording running is stopped, and only the three newest files are kept.
     */
    @net.neoforged.bus.api.SubscribeEvent
    public static void noRecording(net.neoforged.neoforge.event.server.ServerStartedEvent e) {
        try {   // 0.73.3, once (asked): with two capsules, one gives stickers, patches and charms and the other everything else; each with a line saying so
            Social so = Social.get(e.getServer()); Stickers sd = get(e.getServer());
            if (!so.cfg.containsKey("capsSplit") && sd.caps.size() == 2) {
                int first = ((CompoundTag) sd.caps.get(1)).getString("name").toUpperCase(java.util.Locale.ROOT).contains("AZUL") ? 1 : 0;
                CompoundTag a = (CompoundTag) sd.caps.get(first), b = (CompoundTag) sd.caps.get(1 - first);
                a.putInt("groups", 7); a.putString("desc", "STICKERS · PARCHES · COLGANTES");
                b.putInt("groups", 1023 & ~7); b.putString("desc", "CARCASAS · TECLADOS · MOCHILAS · ROPA");
                sd.setDirty();
            }
            if (!so.cfg.containsKey("capsSplit")) { so.cfg.put("capsSplit", "1"); so.setDirty(); }
            if (!so.cfg.containsKey("capsNames")) {   // 0.74, once: the names' looks come out of whichever capsule gives the keyboards
                for (var ce : sd.caps) { CompoundTag cc = (CompoundTag) ce; if ((cc.getInt("groups") & 16) != 0) cc.putInt("groups", cc.getInt("groups") | 1024); }
                so.cfg.put("capsNames", "1"); so.setDirty(); sd.setDirty();
            }
        } catch (Exception ex) { NetworkMod.LOG.warn("capsules split: {}", ex.toString()); }
        try { if (net.minecraft.util.profiling.jfr.JvmProfiler.INSTANCE.isRunning()) { net.minecraft.util.profiling.jfr.JvmProfiler.INSTANCE.stop(); NetworkMod.LOG.info("[limpieza] grabación de rendimiento cortada"); } } catch (Throwable t) { NetworkMod.LOG.warn("[limpieza] jfr: {}", t.toString()); }
        java.nio.file.Path dir = e.getServer().getServerDirectory().resolve("debug");
        try (var st = java.nio.file.Files.list(dir)) {
            var old = st.filter(p -> p.getFileName().toString().endsWith(".jfr")).sorted(java.util.Comparator.comparing((java.nio.file.Path p) -> { try { return java.nio.file.Files.getLastModifiedTime(p).toMillis(); } catch (Exception x) { return 0L; } }).reversed()).skip(3).toList();
            for (var p : old) java.nio.file.Files.deleteIfExists(p);
            if (!old.isEmpty()) NetworkMod.LOG.info("[limpieza] {} grabaciones viejas borradas de debug/", old.size());
        } catch (java.nio.file.NoSuchFileException x) { } catch (Exception x) { NetworkMod.LOG.warn("[limpieza] debug: {}", x.toString()); }
    }

    /** From the notebook's inventory: armour goes on (what was on comes back to that slot); anything else comes to your hand. */
    static void equip(ServerPlayer p, int slot) {
        var inv = p.getInventory();
        if (slot < 0 || slot >= 36) return;
        ItemStack st = inv.getItem(slot);
        if (st.isEmpty()) return;
        var es = p.getEquipmentSlotForItem(st);
        if (es.isArmor()) { ItemStack was = p.getItemBySlot(es); p.setItemSlot(es, st); inv.setItem(slot, was); }
        else if (slot < 9) inv.selected = slot;
        else { ItemStack was = inv.getItem(inv.selected); inv.setItem(inv.selected, st); inv.setItem(slot, was); }
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(inv.selected));
        p.inventoryMenu.broadcastChanges();
    }

    /** PERSONALIZAR → COFRES (or a block): a sticker from your inventory onto a chest or block of yours out there, chosen in the x-ray view.
     *  A single chest keeps it (it comes back with the chest); on a double chest it is the double's. */
    static void putWorld(ServerPlayer p, Stickers d, JsonObject o, int from, int size) {
        if (from < 0 || from >= size) return;
        var level = city(p);
        var pos = canon(level, new net.minecraft.core.BlockPos(Net.i(o, "wx", 0), Net.i(o, "wy", 0), Net.i(o, "wz", 0)));
        var bs = level.getBlockState(pos);
        if (!full(bs) && !chest(bs)) { say(p, false, "Solo bloques enteros y cofres."); return; }
        if (Plots.access(p, level, pos) != Plots.Access.OWNER) { say(p, false, "Eso no es tuyo."); return; }
        ItemStack sk = p.getInventory().getItem(from);
        CompoundTag sc = data(sk).getCompound(STICKER);
        Def f = d.defs.get(sc.getInt("i"));
        if (sc.isEmpty() || f == null || d.revoked.contains(sc.getInt("p"))) return;
        int t = sc.getInt("t");
        if (t == 1 || t == 2 && chest(bs)) { say(p, false, t == 2 ? "Los colgantes van en bloques enteros." : "En cofres y bloques van stickers."); return; }
        ListTag l = d.listAt(level, pos);
        d.strip(l);
        int same = 0;
        for (var e : l) if (((CompoundTag) e).getInt("t") == t) same++;
        if (t == 2 ? same >= 3 : l.size() >= MAX) { say(p, false, "Entran " + (t == 2 ? 3 : MAX) + ". Sacá uno antes."); return; }
        CompoundTag c = new CompoundTag();
        c.putInt("i", f.id); c.putString("k", f.key); c.putInt("p", sc.getInt("p")); c.putInt("t", t); c.putInt("f", Math.max(0, Math.min(5, Net.i(o, "f", 0))));
        c.putFloat("x", clamp(o, "x", 0, 1, 0.5f)); c.putFloat("y", clamp(o, "y", 0, 1, 0.5f)); c.putFloat("r", clamp(o, "r", -360, 360, 0));
        if (!dbl(bs)) c.putBoolean("b", true);   // the chest's (or block's) own now: it is unique, and comes back with it
        c.putFloat("s", clamp(o, "s", 0.3f, 1.5f, 1));   // (0.73: its size, as on things)
        l.add(c);
        sk.shrink(1);
        d.setDirty();
        tell(level, pos, null);
        sendOne(p, level, pos);
        Fx.sound(p, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_PLACE, 0.7f, 1.5f);
    }

    /** Chests and blocks of yours are in the city, wherever your notebook is open (your room, the pozo). */
    static net.minecraft.server.level.ServerLevel city(ServerPlayer p) { var l = p.server.getLevel(Plots.WORLD); return l == null ? p.serverLevel() : l; }

    /** For the bench: what that chest (or block) out in the city is, and what it carries now. */
    /** A double chest is one thing: its stickers are kept on its RIGHT half (from there the long side runs on to the other). */
    static net.minecraft.core.BlockPos canon(net.minecraft.world.level.Level l, net.minecraft.core.BlockPos pos) {
        var bs = l.getBlockState(pos);
        return dbl(bs) && bs.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.LEFT ? pos.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(bs)) : pos;
    }

    static void sendOne(ServerPlayer p, net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos pos) {
        pos = canon(l, pos);
        var bs = l.getBlockState(pos);
        ListTag list = (dbl(bs) ? get(p.server).dblAt(l) : get(p.server).at(l)).getOrDefault(pos.asLong(), new ListTag());
        var o = dbl(bs) ? pos.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(bs)) : pos;
        Map<String, Object> m = new java.util.HashMap<>(Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "b", BuiltInRegistries.BLOCK.getKey(bs.getBlock()).toString(), "dbl", dbl(bs), "l", plain(list)));
        m.put("ox", o.getX()); m.put("oy", o.getY()); m.put("oz", o.getZ());
        Net.send(p, "stWOne", m);
    }

    /** A thing whose stickers can be the design of its kind: one of a kind, with stickers. */
    static boolean designable(ItemStack st) { return !st.isEmpty() && (st.getMaxStackSize() == 1 || st.is(Items.CRAFTING_TABLE) && st.getCount() == 1) && !data(st).getList(TAG, 10).isEmpty(); }   // (the crafting table too: one, with stickers)

    /** Standing on a lot of yours in the city: home. */
    /** (the automatic test's: as if on a lot of its own) */
    static boolean TEST_HOME;
    static boolean atHome(ServerPlayer p) {
        if (TEST_HOME) return true;
        if (p.level().dimension() != Plots.WORLD) return false;
        Long k = Plots.lotAt(p.blockPosition());
        return k != null && Plots.access(p, p.serverLevel(), p.blockPosition()) == Plots.Access.OWNER;
    }

    /** A chest of yours, at home, at pos. */
    static net.minecraft.world.Container homeChest(ServerPlayer p, net.minecraft.core.BlockPos pos) {
        if (!atHome(p)) return null;
        net.minecraft.world.Container[] out = {null};
        Loot.eachChest(p, false, (k, c) -> { if (c instanceof net.minecraft.world.level.block.entity.BlockEntity be && be.getBlockPos().equals(pos)) out[0] = c; });
        return out[0];
    }

    /** DISEÑOS: what is in your chests at home that can be a design (with stickers, one of a kind). */
    static void sendHome(ServerPlayer p) {
        List<Object> out = new ArrayList<>();
        boolean home = atHome(p);
        if (home) Loot.eachChest(p, false, (k, c) -> {
            if (!(c instanceof net.minecraft.world.level.block.entity.BlockEntity be)) return;
            for (int i = 0; i < c.getContainerSize() && out.size() < 72; i++) {
                ItemStack it = c.getItem(i);
                if (!designable(it)) continue;
                out.add(Map.of("x", be.getBlockPos().getX(), "y", be.getBlockPos().getY(), "z", be.getBlockPos().getZ(), "cs", i, "id", BuiltInRegistries.ITEM.getKey(it.getItem()).toString(), "l", data(it).getList(TAG, 10).toString()));
            }
        });
        Net.send(p, "stHome", Map.of("home", home, "l", out));
    }

    static void hand(ServerPlayer p, ItemStack st) { if (!p.getInventory().add(st)) p.drop(st, false); }

    /** What you craft comes out with the stickers you chose for that kind of thing. */
    static void dress(ServerPlayer p, ItemStack st) {
        Stickers d = get(p.server);
        Map<String, ListTag> m = d.designs.get(p.getUUID());
        ListTag l = m == null ? null : m.get(BuiltInRegistries.ITEM.getKey(st.getItem()).toString());
        if (l == null) return;
        if (d.strip(l)) d.setDirty();
        if (!l.isEmpty()) { write(st, l); CustomData.update(DataComponents.CUSTOM_DATA, st, t -> t.putString("network_owner", p.getGameProfile().getName())); }   // its maker's: others can use it, not change it
    }

    static List<Map<String, Object>> plain(ListTag l) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (var e : l) { CompoundTag c = (CompoundTag) e; out.add(Map.of("i", c.getInt("i"), "k", c.getString("k"), "x", c.getFloat("x"), "y", c.getFloat("y"), "r", c.getFloat("r"), "f", c.getInt("f"), "p", c.getInt("p"), "w", c.getFloat("w"), "t", c.getInt("t"), "s", c.contains("s") ? c.getFloat("s") : 1f)); }
        return out;
    }

    static void send(ServerPlayer p) {
        Stickers d = get(p.server);
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> dl = new ArrayList<>();
        boolean boss = p.hasPermissions(2);
        for (Def f : d.defs.values()) {
            if (f.made() && f.state != 0 && !boss && !f.makerId.equals(p.getStringUUID())) continue;   // one not looked at yet (or turned down): its maker and the owner only
            Map<String, Object> fm = new LinkedHashMap<>(Map.of("id", f.id, "name", f.name, "key", f.key, "rar", f.rar, "on", f.on, "holo", f.holo, "kind", f.kind, "gone", d.gone.contains(f.id)));
            if (!f.col.isEmpty()) fm.put("col", f.col);
            if (!f.lk.isEmpty()) fm.put("lk", f.lk);
            if (f.made()) { fm.put("maker", f.maker); fm.put("mine", f.makerId.equals(p.getStringUUID())); fm.put("state", d.revoked.contains(f.buy) && f.buy > 0 ? 3 : f.state); fm.put("made", d.minted.getOrDefault(f.id, 0)); }
            dl.add(fm);
        }
        m.put("defs", dl);
        m.put("taller", d.makers.contains(p.getUUID())); m.put("tlPrice", TALLER); m.put("tlCopy", COPY); m.put("tlHome", atHome(p) || boss);
        m.put("price", d.price); m.put("prices", d.prices); m.put("coins", d.coins); m.put("odds", d.odds); m.put("revoked", d.revoked);
        ListTag nb = d.design(p.getUUID(), NOTEBOOK);
        d.strip(nb);
        m.put("nb", plain(nb));
        ListTag bag = d.design(p.getUUID(), BAG);
        d.strip(bag);
        m.put("bag", plain(bag));
        ListTag shirt = d.design(p.getUUID(), SHIRT);
        d.strip(shirt);
        m.put("shirt", plain(shirt));
        ListTag pants = d.design(p.getUUID(), PANTS);
        d.strip(pants);
        m.put("pants", plain(pants));
        m.put("look", d.look(p.getUUID()));
        d.unpackBags(p);
        m.put("bagm", d.bagOn(p.getUUID()));
        m.put("bags", d.bagsOf(p.getUUID()));
        Map<String, Object> bl = new java.util.HashMap<>();   // what each one you are not wearing has on (its chosen setup)
        java.util.List<Integer> mm = new ArrayList<>(d.bagsOf(p.getUUID())); mm.add(0);
        for (int bm : mm) if (bm != d.bagOn(p.getUUID())) bl.put(String.valueOf(bm), plain(d.design(p.getUUID(), "bag/" + bm + "/" + d.presetOf(p.getUUID(), bm))));
        m.put("baglooks", bl);
        m.put("bagp", d.presetOf(p.getUUID(), d.bagOn(p.getUUID())));
        m.put("skin", d.skinOf(p.getUUID()));
        m.put("shells", d.shellsOf(p.getUUID())); m.put("keyst", d.keysOf(p.getUUID())); m.put("nbs", d.nbStyle(p.getUUID()));
        m.put("names", d.ownList(p.getUUID(), "names")); m.put("nmsel", d.nameSel(p.getUUID()));
        List<Object> cl = new ArrayList<>();
        for (var e : d.caps) { CompoundTag c = (CompoundTag) e; Map<String, Object> cm = new LinkedHashMap<>(Map.of("id", c.getInt("id"), "name", c.getString("name"), "price", c.getInt("price"), "pill", c.getInt("pill"), "sign", c.getInt("sign"), "font", c.getInt("font"), "groups", c.getInt("groups"), "on", c.getBoolean("on")));
            cm.put("desc", c.getString("desc"));
            cm.put("img", c.getString("img")); cm.put("ix", c.getInt("ix")); cm.put("iy", c.getInt("iy")); cm.put("iz", c.contains("iz") ? c.getInt("iz") : 1000); cm.put("vig", c.getInt("vig"));
            cl.add(cm); }
        m.put("caps", cl);
        Map<String, String> items = new LinkedHashMap<>();   // what you gave stickers to, by kind of thing: the next ones you make come out like that
        d.designs.getOrDefault(p.getUUID(), Map.of()).forEach((k, l) -> { if (k.contains(":") && !l.isEmpty()) items.put(k, l.toString()); });
        m.put("items", items);
        if (p.hasPermissions(2)) {
            List<Object> lg = new ArrayList<>();
            for (int i = d.log.size() - 1; i >= 0 && lg.size() < 80; i--) { CompoundTag c = d.log.get(i); lg.add(Map.of("n", c.getInt("n"), "who", c.getString("who"), "id", c.getInt("id"), "price", c.getInt("price"), "at", c.getLong("at"), "back", c.getBoolean("back"), "prize", c.getString("prize"))); }
            m.put("log", lg);
        }
        Net.send(p, "st", m);
    }

    /** How you look under a shirt: bits 0-2 the tone of your arms (0 lightest .. 4 darkest), bit 3 the hood up. */
    int look(UUID u) { ListTag l = design(u, "look"); return l.isEmpty() ? 1 : l.getCompound(0).getInt("v"); }

    /** Everyone sees the stickers on your notebook, and the patches and charms on your backpack. */
    static void tellNotebook(ServerPlayer owner, ServerPlayer to) {
        Stickers d = get(owner.server);
        ListTag nb = d.design(owner.getUUID(), NOTEBOOK), bag = d.design(owner.getUUID(), BAG);
        ListTag shirt = d.design(owner.getUUID(), SHIRT), pants = d.design(owner.getUUID(), PANTS);
        d.strip(nb); d.strip(bag); d.strip(shirt); d.strip(pants);
        Net.send(to, "stNb", Map.of("u", owner.getUUID().toString(), "list", plain(nb), "bag", plain(bag), "shirt", plain(shirt), "pants", plain(pants), "look", d.look(owner.getUUID()), "bagm", d.bagOn(owner.getUUID()), "skin", d.skinOf(owner.getUUID()), "nbs", d.nbStyle(owner.getUUID()), "nm", d.nameSel(owner.getUUID())));
    }

    static void login(ServerPlayer p) {
        Stickers d = get(p.server);
        Integer back = d.owed.remove(p.getUUID());
        if (back != null && back > 0) { give(p, back); d.setDirty(); Fx.toast(p, Fx.CYAN, "STICKERS", "REEMBOLSO|Te devolvieron " + back + " diamantes."); }
        List<int[]> old = d.owned.remove(p.getUUID());   // the loose ones from before stickers were things you carry
        if (old != null) { for (int[] a : old) { Def f = d.defs.get(a[0]); if (f != null && !d.revoked.contains(a[1])) hand(p, sticker(f, a[1])); } d.setDirty(); }
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            CompoundTag t = data(st);
            if (t.contains(CAPSULE)) {   // capsules are no longer things you carry: the ones still kept open now
                int n = t.getInt(CAPSULE), count = st.getCount();
                inv.setItem(i, ItemStack.EMPTY);
                for (int k = 0; k < count; k++) if (!d.revoked.contains(n)) d.open(p, n, 0, false);
            } else if (t.contains(TAG) && st.getCount() > 1) {   // a pile that took stickers before they were one of a kind: they stay on one
                ItemStack rest = st.copy();
                rest.setCount(st.getCount() - 1);
                write(rest, new ListTag());
                st.setCount(1);
                write(st, t.getList(TAG, 10));
                hand(p, rest);
            }
        }
        for (ServerPlayer t : p.server.getPlayerList().getPlayers()) { tellNotebook(t, p); if (t != p) tellNotebook(p, t); }
        send(p);
        sendWorld(p);
    }

    static void give(ServerPlayer p, int n) {
        int before = Loot.safeDiamonds(p);
        Ledger.record(p, "reembolso-sticker", n, before, before + n, "ok", "compra devuelta por el admin");
        for (int left = n; left > 0; left -= 64) hand(p, new ItemStack(Items.DIAMOND, Math.min(64, left)));
    }

    static void all(MinecraftServer s) { for (ServerPlayer t : s.getPlayerList().getPlayers()) send(t); }

    /** Right click in the air with a sticker: the notebook asks what to stick it on. (A capsule opens from INVENTARIO.) */
    @net.neoforged.bus.api.SubscribeEvent
    public static void use(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem e) {
        CompoundTag t = data(e.getItemStack());
        if (!t.contains(CAPSULE) && !t.contains(STICKER)) return;
        e.setCanceled(true);
        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Stickers d = get(p.server);
        if (t.contains(STICKER)) { Net.send(p, "stOpen", Map.of("slot", e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND ? p.getInventory().selected : 40)); return; }
        say(p, true, "La cápsula se abre desde INVENTARIO, en tu notebook (N): tocala ahí.");
    }

    /** The capsule bought (purchase n) opens at once: a sticker (or patch, or charm) at random, by rarity, into your inventory. */
    boolean open(ServerPlayer p, int n, int kind, boolean show) {
        List<Def> pool = new ArrayList<>();
        int total = 0;
        for (int w : odds) total += Math.max(0, w);
        int roll = total <= 0 ? 0 : p.getRandom().nextInt(total), rar = 0;
        for (int i = 0; i < 4; i++) { roll -= Math.max(0, odds[i]); if (roll < 0) { rar = i; break; } }
        for (int r = rar; r >= 0 && pool.isEmpty(); r--) for (Def f : defs.values()) if (f.on && f.kind == kind && f.rar == r) pool.add(f);   // nothing of that rarity yet: the one below it
        if (pool.isEmpty()) for (Def f : defs.values()) if (f.on && f.kind == kind) pool.add(f);
        if (pool.isEmpty()) return false;
        Def won = pool.get(p.getRandom().nextInt(pool.size()));
        hand(p, sticker(won, n));
        for (CompoundTag c : log) if (c.getInt("n") == n) c.putInt("id", won.id);
        setDirty();
        if (show) { Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.6f, 1.6f); Net.send(p, "stWon", Map.of("id", won.id)); }
        send(p);
        return true;
    }

    /** What a capsule can give at rarity r: {type, id}: 0 a sticker, patch, charm or shirt; 1 a notebook shell; 2 a keyboard; 3 a backpack. */
    List<int[]> pool(int groups, int r) {
        List<int[]> out = new ArrayList<>();
        int[] kindOf = {0, 1, 2, -1, -1, -1, -1, 3, -1, -1};   // which group is which kind of sticker (TORSO: the shirts)
        for (Def f : defs.values()) for (int g = 0; g < kindOf.length; g++) if ((groups >> g & 1) == 1 && kindOf[g] == f.kind && f.on && (r < 0 || f.rar == r)) out.add(new int[]{0, f.id});
        if ((groups & 8) != 0) for (int n = 1; n < NbStyle.SHELL.length; n++) if (!NbStyle.gone(n) && (r < 0 || NbStyle.SHELL_RAR[n] == r)) out.add(new int[]{1, n});
        if ((groups & 16) != 0) for (int n = 1; n < NbStyle.KEYS.length; n++) if (r < 0 || NbStyle.KEYS_RAR[n] == r) out.add(new int[]{2, n});
        if ((groups & 32) != 0) for (int n = 1; n <= BAG_PRICE.length; n++) if (r < 0 || NbStyle.BAG_RAR[n - 1] == r) out.add(new int[]{3, n});
        if ((groups & 1024) != 0) for (int n = 1; n < NameStyle.NAMES.length; n++) if (r < 0 || NameStyle.RAR[n] == r) out.add(new int[]{4, n});   // (0.74) looks for your name
        return out;   // (CABEZA, PIERNAS, PIES: nothing yet)
    }

    /** A capsule from the shop, bought: one thing of its groups, at random by rarity. A backpack, shell or keyboard you already had comes as a thing in your inventory. */
    void openCap(ServerPlayer p, int n, CompoundTag cap) {
        int groups = cap.getInt("groups"), total = 0;
        for (int w : odds) total += Math.max(0, w);
        int roll = total <= 0 ? 0 : p.getRandom().nextInt(total), rar = 0;
        for (int i = 0; i < 4; i++) { roll -= Math.max(0, odds[i]); if (roll < 0) { rar = i; break; } }
        List<int[]> l = List.of();
        for (int r = rar; r >= 0 && l.isEmpty(); r--) l = pool(groups, r);   // nothing of that rarity: the one below
        if (l.isEmpty()) l = pool(groups, -1);
        int[] won = l.get(p.getRandom().nextInt(l.size()));
        UUID u = p.getUUID();
        CompoundTag logged = null;
        for (CompoundTag c : log) if (c.getInt("n") == n) logged = c;
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("cap", cap.getInt("id"));
        if (won[0] == 0) {
            Def f = defs.get(won[1]);
            hand(p, sticker(f, n));
            if (logged != null) logged.putInt("id", f.id);
            msg.put("id", f.id);
        } else {
            String name, key = won[0] == 1 ? "shells" : won[0] == 2 ? "keyst" : won[0] == 4 ? "names" : null;
            int rr;
            boolean had;
            if (won[0] == 3) { name = "MOCHILA " + BAG_NAME[won[1] - 1]; rr = NbStyle.BAG_RAR[won[1] - 1]; had = bagsOf(u).contains(won[1]); if (had) hand(p, bagItem(won[1])); else { CompoundTag c = new CompoundTag(); c.putInt("m", won[1]); design(u, "bags").add(c); } }
            else {
                name = won[0] == 1 ? "CARCASA " + NbStyle.SHELL[won[1]] : won[0] == 4 ? "NOMBRE " + NameStyle.NAMES[won[1]] : "TECLADO " + NbStyle.KEYS[won[1]];
                rr = won[0] == 1 ? NbStyle.SHELL_RAR[won[1]] : won[0] == 4 ? NameStyle.RAR[won[1]] : NbStyle.KEYS_RAR[won[1]];
                had = ownList(u, key).contains(won[1]);
                if (had) hand(p, unlockItem((won[0] == 1 ? "shell:" : won[0] == 4 ? "name:" : "keys:") + won[1], name + (won[0] == 4 ? " (REPETIDO)" : " (REPETIDA)"))); else own(u, key, won[1]);
            }
            if (logged != null) { logged.putInt("id", -1); logged.putString("prize", name + (had ? " (repetida)" : "")); }
            msg.put("id", 0);
            msg.put("x", Map.of("name", name, "rar", rr, "t", won[0], "n", won[1], "had", had));
        }
        setDirty();
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.6f, 1.6f);
        Net.send(p, "stWon", msg);
        send(p);
    }

    /** Slot `to` of your inventory, your notebook (-1) or your backpack (-2): the list of what is stuck there. */
    ListTag listOf(ServerPlayer p, int to) {
        if (to == -2) return design(p.getUUID(), BAG);
        if (to == -5) return design(p.getUUID(), SHIRT);   // the shirt you wear: it first, its patches after it
        if (to == -6) return design(p.getUUID(), PANTS);   // the trousers: stickers and charms
        if (to < 0) return design(p.getUUID(), NOTEBOOK);
        return data(p.getInventory().getItem(to)).getList(TAG, 10);
    }

    void store(ServerPlayer p, int to, ListTag l) {
        setDirty();
        if (to < 0) { for (ServerPlayer t : p.server.getPlayerList().getPlayers()) tellNotebook(p, t); return; }
        ItemStack st = p.getInventory().getItem(to);
        write(st, l);
        if (st.getItem().getDefaultMaxStackSize() == 1) designs.computeIfAbsent(p.getUUID(), k -> new HashMap<>()).put(BuiltInRegistries.ITEM.getKey(st.getItem()).toString(), l.copy());   // every one you make comes out the same
    }

    static void msg(ServerPlayer p, String kind, JsonObject o) {
        MinecraftServer s = p.server;
        Stickers d = get(s);
        UUID me = p.getUUID();
        boolean op = p.hasPermissions(2);
        int size = p.getInventory().getContainerSize();
        switch (kind) {
            case "stGet" -> send(p);
            case "stHome" -> sendHome(p);
            case "stDesign" -> {   // DISEÑOS: this one is how the next ones of its kind come out; from a chest at home it also changes places with yours
                ItemStack pick;
                if (o.has("slot")) {
                    int sl = Net.i(o, "slot", -1);
                    if (sl < 0 || sl >= 36) return;
                    pick = p.getInventory().getItem(sl);
                } else {
                    var c = homeChest(p, new net.minecraft.core.BlockPos(Net.i(o, "x", 0), Net.i(o, "y", 0), Net.i(o, "z", 0)));
                    int cs = Net.i(o, "cs", -1);
                    if (c == null || cs < 0 || cs >= c.getContainerSize()) return;
                    pick = c.getItem(cs);
                    // (from a chest at home it stays in the chest: only how it looks is taken, as a skin)
                }
                if (!designable(pick)) return;
                String maker = data(pick).getString("network_owner");
                if (!maker.isEmpty() && !maker.equals(p.getGameProfile().getName())) { say(p, false, "Eso lo hizo " + maker + ": podés usarlo, pero el diseño es suyo."); return; }
                Fx.sound(p, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.8f, 1.2f);
                d.designs.computeIfAbsent(p.getUUID(), k -> new HashMap<>()).put(BuiltInRegistries.ITEM.getKey(pick.getItem()).toString(), data(pick).getList(TAG, 10).copy());
                d.setDirty();
                p.inventoryMenu.broadcastChanges();
                send(p);
                sendHome(p);
            }
            case "stDesignDel" -> {   // DISEÑOS: that kind comes out plain again
                String id = o.has("id") ? o.get("id").getAsString() : "";
                var m = d.designs.get(p.getUUID());
                if (m != null && id.contains(":") && m.remove(id) != null) { d.setDirty(); send(p); }
            }
            case "stChests" -> {   // your chests on your lots, for PERSONALIZAR → ITEMS: one per double chest
                List<Object> out = new ArrayList<>();
                var cl = city(p);
                Loot.eachChest(p, true, (k, c) -> {
                    if (!(c instanceof net.minecraft.world.level.block.entity.ChestBlockEntity be) || out.size() >= 24) return;
                    var bs = cl.getBlockState(be.getBlockPos());
                    if (dbl(bs) && bs.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.RIGHT) return;
                    out.add(Map.of("x", be.getBlockPos().getX(), "y", be.getBlockPos().getY(), "z", be.getBlockPos().getZ(), "d", dbl(bs)));
                });
                Net.send(p, "stChests", Map.of("l", out));
            }
            case "stWGet" -> { var pos = new net.minecraft.core.BlockPos(Net.i(o, "wx", 0), Net.i(o, "wy", 0), Net.i(o, "wz", 0)); if (Plots.access(p, city(p), pos) == Plots.Access.OWNER) sendOne(p, city(p), pos); }
            case "stEquip" -> equip(p, Net.i(o, "slot", -1));
            case "stBuy" -> {
                { int bk = Net.i(o, "kind", 0); if (Social.shopOff(p, bk == 1 ? "parches" : bk == 2 ? "colgantes" : bk == 3 ? "torso" : "stickers")) return; }
                int sort = Math.max(0, Math.min(3, Net.i(o, "kind", 0)));
                if (d.defs.values().stream().noneMatch(f -> f.on && f.kind == sort)) { say(p, false, "Todavía no hay " + (sort == 0 ? "stickers" : sort == 1 ? "parches" : sort == 2 ? "colgantes" : "remeras") + " para que salgan."); return; }
                var coin = d.coin(sort);
                int cost = d.prices[sort], have = p.getInventory().countItem(coin) + (coin == net.minecraft.world.item.Items.DIAMOND ? Loot.chestDiamonds(p, true) : 0);
                if (p.getInventory().getFreeSlot() < 0) { say(p, false, "Tenés el inventario lleno: hacé lugar y volvé a comprar (no se te cobró nada)."); return; }
                if (have < cost) { say(p, false, "Cuesta " + cost + " de " + coin.getDescription().getString() + " y tenés " + have + (coin == net.minecraft.world.item.Items.DIAMOND ? " (encima y en los cofres de tu parcela)." : " encima.")); return; }
                int fromInv = Math.min(cost, p.getInventory().countItem(coin)), beforeD = have;
                int took = p.getInventory().clearOrCountMatchingItems(st -> st.is(coin), fromInv, p.inventoryMenu.getCraftSlots());
                if (cost > took && coin == net.minecraft.world.item.Items.DIAMOND) took += Loot.takeChests(p, cost - took);
                if (coin == net.minecraft.world.item.Items.DIAMOND) {
                    Loot.spent(p, cost);
                    Loot.tell(p);
                    Ledger.record(p, "pago", -cost, beforeD, beforeD - took, took == cost ? "ok" : "incompleto", "cápsula de " + KIND[sort].toLowerCase());
                    if (took != cost) Audit.alert(p, 3, "cobro-incompleto", "cápsula: se cobraron " + took + " de " + cost);
                }
                int n = d.nextBuy++;
                CompoundTag c = new CompoundTag();
                c.putInt("n", n); c.putUUID("u", me); c.putString("who", p.getGameProfile().getName()); c.putInt("id", 0); c.putInt("price", cost); c.putString("coin", d.coins[sort]); c.putLong("at", System.currentTimeMillis());
                d.log.add(c);
                d.open(p, n, sort, true);
            }
            case "stOpenCap" -> {   // (an old capsule still in a chest that came back to the inventory)
                int slot = Net.i(o, "slot", -1);
                if (slot < 0 || slot >= size) return;
                ItemStack cap = p.getInventory().getItem(slot);
                CompoundTag t = data(cap);
                if (!t.contains(CAPSULE)) return;
                int n = t.getInt(CAPSULE);
                CompoundTag bought = null;
                for (CompoundTag c : d.log) if (c.getInt("n") == n) bought = c;
                if (bought == null || bought.getInt("id") != 0) {   // a purchase opens once: a second capsule of the same one is a copy
                    Audit.alert(p, 3, "capsula-repetida", "intentó abrir la cápsula de la compra #" + n + (bought == null ? ", que no existe" : ", que ya se abrió") + ": se la quita y no da premio");
                    cap.shrink(1);
                    return;
                }
                cap.shrink(1);
                if (!d.revoked.contains(n)) d.open(p, n, 0, true);
            }
            case "stPut" -> {
                int from = Net.i(o, "from", -1), to = Net.i(o, "to", -1);
                if (to == -4) { putWorld(p, d, o, from, size); return; }
                if (from < 0 || from >= size || to >= size || to < -2 && to != -5 && to != -6 || to == from) return;
                ItemStack sk = p.getInventory().getItem(from);
                CompoundTag sc = data(sk).getCompound(STICKER);
                Def f = d.defs.get(sc.getInt("i"));
                if (sc.isEmpty() || f == null || d.revoked.contains(sc.getInt("p"))) return;
                int sort = sc.getInt("t");
                if (sort == 3) { say(p, false, "La remera se pone desde INVENTARIO: tocala y elegí PONÉRMELA."); return; }
                if (to == -5) {   // a patch on the shirt you wear: small, in one of its six places, one each
                    if (sort != 1) { say(p, false, "En la remera van parches."); return; }
                    ListTag l = d.design(me, SHIRT);
                    d.strip(l);
                    if (l.isEmpty() || l.getCompound(0).getInt("t") != 3) { say(p, false, "Primero ponete una remera: INVENTARIO, tocala y PONÉRMELA."); return; }
                    boolean free = o.has("x");   // placed by hand on the shirt: its face (+ 10) and where on it; older clients pick one of six places
                    int spot = free ? 10 + Math.max(0, Math.min(7, Net.i(o, "f", 0))) : Math.max(0, Math.min(5, Net.i(o, "f", 0))), n = 0;
                    for (int k = 1; k < l.size(); k++) { n++; if (!free && l.getCompound(k).getInt("f") == spot) { say(p, false, "Ese lugar ya tiene un parche."); return; } }
                    if (n >= 4) { say(p, false, "Entran 4 parches en la remera. Sacá uno antes."); return; }
                    CompoundTag c = new CompoundTag();
                    c.putInt("i", f.id); c.putString("k", f.key); c.putInt("p", sc.getInt("p")); c.putInt("t", 1); c.putInt("f", spot);
                    c.putFloat("s", clamp(o, "s", 0.3f, 1, 1));
                    c.putFloat("x", free ? clamp(o, "x", 0, 1, 0.5f) : 0.5f); c.putFloat("y", free ? clamp(o, "y", 0, 1, 0.5f) : 0.5f); c.putFloat("r", free ? clamp(o, "r", -360, 360, 0) : 0);
                    l.add(c);
                    sk.shrink(1);
                    d.store(p, -5, l);
                    Fx.sound(p, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_PLACE, 0.7f, 1.5f);
                    send(p);
                    return;
                }
                boolean cubeCharm = sort == 2 && to >= 0 && p.getInventory().getItem(to).getItem() instanceof net.minecraft.world.item.BlockItem;   // a charm on a cube: it hangs from it once built
                if (!cubeCharm && to != -6 && (to == -2) != (sort != 0)) { say(p, false, to == -2 ? "En la mochila van parches y colgantes." : "Los parches y los colgantes van en la mochila."); return; }   // (a charm hangs from the trousers too)
                if (to == -6 && sort != 1) { say(p, false, "En el pantalón van parches."); return; }
                if (to >= 0) {
                    ItemStack st = p.getInventory().getItem(to);
                    CompoundTag td = data(st);
                    if (st.isEmpty() || td.contains(STICKER) || td.contains(CAPSULE)) return;
                    if (!allowed(st)) { say(p, false, st.getItem() instanceof net.minecraft.world.item.BlockItem ? "Un bloque entero y uno solo: separá uno del montón." : "Eso no lleva stickers."); return; }
                    String owner = td.getString("network_owner");
                    if (st.getMaxStackSize() == 1 && !owner.isEmpty() && !owner.equals(p.getGameProfile().getName())) { say(p, false, "Eso lo hizo " + owner + ": solo se personaliza lo tuyo."); return; }
                    if (st.getMaxStackSize() == 1 && owner.isEmpty()) CustomData.update(DataComponents.CUSTOM_DATA, st, t -> t.putString("network_owner", p.getGameProfile().getName()));
                }
                ListTag l = d.listOf(p, to);
                d.strip(l);
                int max = (sort == 2 ? 3 : to == -1 ? NB_MAX : MAX) + (to == -2 && sort > 0 && d.bagOn(me) != 0 ? 3 : 0), same = 0;   // a bag from the shop takes 3 more patches and 3 more charms
                for (var e : l) if (((CompoundTag) e).getInt("t") == sort) same++;
                if (same >= max) { say(p, false, "Entran " + max + (sort == 2 ? " colgantes" : sort == 1 ? " parches" : "") + ". Sacá uno antes."); return; }
                CompoundTag c = new CompoundTag();
                c.putInt("i", f.id); c.putString("k", f.key); c.putInt("p", sc.getInt("p")); c.putInt("t", sort); c.putInt("f", Math.max(0, Math.min(5, Net.i(o, "f", 0))));
                c.putFloat("x", clamp(o, "x", 0, 1, 0.5f)); c.putFloat("y", clamp(o, "y", 0, 1, 0.5f)); c.putFloat("r", clamp(o, "r", -360, 360, 0));
                if (to == -1 || to == -2 || to == -6) c.putFloat("s", clamp(o, "s", 0.3f, 1, 1));   // on the notebook, the backpack, the trousers: how big (1 is as big as they go)
                else c.putFloat("s", clamp(o, "s", 0.3f, 1.5f, 1));   // on a thing (0.72): smaller or bigger than it was
                l.add(c);
                sk.shrink(1);
                d.store(p, to, l);
                Fx.sound(p, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_PLACE, 0.7f, 1.5f);
                send(p);
            }
            case "stLook" -> {
                ListTag l = d.design(me, "look");
                l.clear();
                CompoundTag c = new CompoundTag();
                c.putInt("v", Math.max(0, Math.min(8191, Net.i(o, "v", 1))));   // (bits 10-12: the backpack's clasp colour)   // (bits 8-9: which backpack)   // tone (0-7), hood (8), armour hidden in the city (16), the notebook's keys' colour (32-224)
                l.add(c);
                d.setDirty();
                for (ServerPlayer t : s.getPlayerList().getPlayers()) tellNotebook(p, t);
                send(p);
            }
            case "bagBuy" -> {
                if (Social.shopOff(p, "mochilas")) return;   // a backpack from the shop: a thing in your inventory, worn over your own
                int m = Net.i(o, "m", 0);
                if (m < 1 || m > BAG_PRICE.length) return;
                d.unpackBags(p);
                if (d.bagsOf(me).contains(m)) { say(p, false, "Ya tenés esa mochila: está en INVENTARIO, arriba de los cofres."); return; }
                int cost = BAG_PRICE[m - 1], have = Loot.safeDiamonds(p);
                if (!Loot.paySafe(p, cost)) { say(p, false, "Cuesta " + cost + " diamantes y tenés " + have + " guardados (encima y en los cofres de tu casa; los del exterior no cuentan)."); return; }
                CompoundTag own = new CompoundTag(); own.putInt("m", m); d.design(me, "bags").add(own);
                Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.6f, 1.6f);
                say(p, true, "Mochila " + BAG_NAME[m - 1].toLowerCase() + ": ya la tenés puesta. La cambiás en INVENTARIO.");
                d.switchBag(p, m, d.presetOf(me, m));   // (on at once)
            }
            case "bagPack" -> {   // SACAR: one of yours out to your inventory, with all it had on
                int m = Net.i(o, "m", 0);
                if (m < 1 || !d.bagsOf(me).contains(m)) return;
                if (p.getInventory().getFreeSlot() < 0) { say(p, false, "Tenés el inventario lleno: hacé un lugar."); return; }
                p.getInventory().add(d.packBag(p, m));
                for (ServerPlayer t : s.getPlayerList().getPlayers()) tellNotebook(p, t);
                send(p);
            }
            case "bagStore" -> {   // a backpack thing back among yours
                int sl = Net.i(o, "slot", -1);
                if (sl < 0 || sl >= size) return;
                if (d.unpackBag(p, sl)) { say(p, true, "Guardada en tus mochilas."); send(p); }
            }
            case "bagWear", "bagOff" -> {   // one you own on (yours, the default, under it keeps all it had): m 0 is yours
                if (o.has("slot")) { int sl = Net.i(o, "slot", -1); if (sl >= 0 && sl < size && data(p.getInventory().getItem(sl)).getInt(BAGSKIN) > 0) d.unpackBag(p, sl); }   // a backpack thing: among yours first
                d.unpackBags(p);
                int m = kind.equals("bagOff") ? 0 : Net.i(o, "m", 0);
                if (m != 0 && !d.bagsOf(me).contains(m)) return;
                if (m == d.bagOn(me)) return;
                d.switchBag(p, m, d.presetOf(me, m));
            }
            case "capBuy" -> {
                if (Social.shopOff(p, "capsulas")) return;   // one of the owner's capsules, from the shop: paid in diamonds, opened at once
                CompoundTag cap = d.capOf(Net.i(o, "id", 0));
                if (cap == null || !cap.getBoolean("on")) return;
                if (d.pool(cap.getInt("groups"), -1).isEmpty()) { say(p, false, "Esta cápsula todavía no tiene nada adentro."); return; }
                int cost = Math.max(1, cap.getInt("price")), have = Loot.safeDiamonds(p);
                if (p.getInventory().getFreeSlot() < 0) { say(p, false, "Tenés el inventario lleno: hacé un lugar y volvé a comprar (no se te cobró nada)."); return; }
                if (!Loot.paySafe(p, cost)) { say(p, false, "Cuesta " + cost + " diamantes y tenés " + have + " guardados (encima y en los cofres de tu casa; los del exterior no cuentan)."); return; }   // (the same payment as lots and sizes)
                int n = d.nextBuy++;
                CompoundTag c = new CompoundTag();
                c.putInt("n", n); c.putUUID("u", me); c.putString("who", p.getGameProfile().getName()); c.putInt("id", 0); c.putInt("price", cost); c.putString("coin", "minecraft:diamond"); c.putLong("at", System.currentTimeMillis()); c.putInt("cap", cap.getInt("id"));
                d.log.add(c);
                d.openCap(p, n, cap);
            }
            case "capSave", "capDel" -> {   // the owner's capsules: what they hold (groups), their price, colours and lettering
                if (!op || !"RodSquare_".equalsIgnoreCase(p.getGameProfile().getName())) { Audit.alert(p, 3, "op-capsulas", "quiso editar las cápsulas sin ser el dueño"); return; }
                int id = Net.i(o, "id", 0);
                CompoundTag cur = d.capOf(id);
                if (kind.equals("capDel")) { if (cur != null) d.caps.remove(cur); }
                else {
                    if (cur == null) { cur = cap(d.nextCap++, "CÁPSULA", 10, 0xFFFFFF, 0xFFFFFF, 0, 0); d.caps.add(cur); }
                    String nm = o.has("name") ? o.get("name").getAsString().trim() : cur.getString("name");
                    cur.putString("name", nm.isEmpty() ? "CÁPSULA" : nm.substring(0, Math.min(24, nm.length())));
                    cur.putInt("price", Math.max(1, Math.min(5000, Net.i(o, "price", cur.getInt("price")))));
                    cur.putInt("pill", Net.i(o, "pill", cur.getInt("pill")) & 0xFFFFFF); cur.putInt("sign", Net.i(o, "sign", cur.getInt("sign")) & 0xFFFFFF);
                    cur.putInt("font", Math.max(0, Math.min(NbStyle.FONTS.length - 1, Net.i(o, "font", cur.getInt("font")))));
                    cur.putInt("groups", Net.i(o, "groups", cur.getInt("groups")) & 2047);
                    { String ds = o.has("desc") ? o.get("desc").getAsString().trim() : cur.getString("desc"); cur.putString("desc", ds.substring(0, Math.min(60, ds.length()))); }   // (0.73.3) its line in the shop: the owner's words
                    cur.putBoolean("on", o.has("on") ? o.get("on").getAsBoolean() : cur.getBoolean("on"));
                    String img = o.has("img") ? o.get("img").getAsString() : cur.getString("img");   // the picture behind it (one of the server's images) and how it sits
                    cur.putString("img", img.isEmpty() || Media.valid(img) ? img : "");
                    cur.putInt("ix", Math.max(-1000, Math.min(1000, Net.i(o, "ix", cur.getInt("ix"))))); cur.putInt("iy", Math.max(-1000, Math.min(1000, Net.i(o, "iy", cur.getInt("iy")))));
                    cur.putInt("iz", Math.max(1000, Math.min(4000, Net.i(o, "iz", cur.contains("iz") ? cur.getInt("iz") : 1000)))); cur.putInt("vig", Net.i(o, "vig", cur.getInt("vig")) == 1 ? 1 : 0);
                    say(p, true, "Cápsula guardada: " + cur.getString("name") + ".");
                }
                d.setDirty();
                for (ServerPlayer t : s.getPlayerList().getPlayers()) send(t);   // the shop changes for everyone
            }
            case "stName" -> {   // (0.74) the look of your name: among the ones you have
                int n = Net.i(o, "n", 0);
                if (!d.ownList(me, "names").contains(n)) return;
                ListTag l = d.design(me, "namesel");
                l.clear();
                CompoundTag c = new CompoundTag(); c.putInt("n", n); l.add(c);
                d.setDirty();
                for (ServerPlayer t : s.getPlayerList().getPlayers()) tellNotebook(p, t);
                send(p);
            }
            case "stNbStyle" -> {   // the notebook's shell and keyboard: among the ones you have
                int sh = Net.i(o, "s", d.nbStyle(me).get(0)), ks = Net.i(o, "k", d.nbStyle(me).get(1));
                if (!d.shellsOf(me).contains(sh) || !d.keysOf(me).contains(ks) || NbStyle.gone(sh)) return;
                ListTag l = d.design(me, "nbsel");
                l.clear();
                CompoundTag c = new CompoundTag(); c.putInt("s", sh); c.putInt("k", ks); l.add(c);
                d.setDirty();
                for (ServerPlayer t : s.getPlayerList().getPlayers()) tellNotebook(p, t);
                send(p);
            }
            case "stSkin" -> {   // the colour of your arms and neck under the clothes, and freckles or not
                ListTag l = d.design(me, "skin");
                l.clear();
                CompoundTag c = new CompoundTag();
                int rgb = Net.i(o, "rgb", -1);
                c.putInt("rgb", rgb < 0 ? -1 : rgb & 0xFFFFFF); c.putInt("tex", Math.max(0, Math.min(1, Net.i(o, "tex", 0))));
                l.add(c);
                d.setDirty();
                for (ServerPlayer t : s.getPlayerList().getPlayers()) tellNotebook(p, t);
                send(p);
            }
            case "bagPreset" -> {   // one of the five setups of the backpack you have on
                int pre = Net.i(o, "p", 1);
                if (pre < 1 || pre > 5) return;
                int m = d.bagOn(me);
                if (pre != d.presetOf(me, m)) d.switchBag(p, m, pre);
            }
            case "stWear", "stUnwear" -> {   // a shirt: the one you had on comes back to your inventory
                ListTag l = d.design(me, SHIRT);
                d.strip(l);
                CompoundTag on = null;
                if (kind.equals("stWear")) {
                    int from = Net.i(o, "from", -1);
                    if (from < 0 || from >= size) return;
                    ItemStack sk = p.getInventory().getItem(from);
                    CompoundTag sc = data(sk).getCompound(STICKER);
                    if (sc.isEmpty() || sc.getInt("t") != 3 || d.revoked.contains(sc.getInt("p"))) return;
                    on = sc.copy();
                    ListTag back = data(sk).getList(TEEDATA, 10).copy();
                    sk.shrink(1);
                    for (var e : back) { CompoundTag ec = ((CompoundTag) e).copy(); ec.putBoolean("nw", true); l.add(ec); }   // its patches, where they were (put after the shirt below)
                }
                CompoundTag old = null;   // the shirt taken off goes out whole; the new one's own patches (marked nw) stay on it
                ListTag oldPatches = new ListTag(), kept = new ListTag();
                for (int k = 0; k < l.size(); k++) { CompoundTag e = l.getCompound(k); if (e.contains("nw")) { CompoundTag ec = e.copy(); ec.remove("nw"); kept.add(ec); continue; } if (old == null && d.defs.containsKey(e.getInt("i")) && d.defs.get(e.getInt("i")).kind == 3) old = e.copy(); else oldPatches.add(e.copy()); }
                if (old != null) {   // the shirt you had: one thing, its patches inside (to keep, or to sell in the MERCADO)
                    ItemStack it = sticker(d.defs.get(old.getInt("i")), old.getInt("p"));
                    if (!oldPatches.isEmpty()) { final ListTag op2 = oldPatches; CustomData.update(DataComponents.CUSTOM_DATA, it, t -> t.put(TEEDATA, op2)); it.set(DataComponents.MAX_STACK_SIZE, 1); }
                    hand(p, it);
                } else for (var e : oldPatches) { Def f = d.defs.get(((CompoundTag) e).getInt("i")); if (f != null) hand(p, sticker(f, ((CompoundTag) e).getInt("p"))); }
                l.clear();
                if (on != null) { l.add(on); l.addAll(kept); }
                d.setDirty();
                for (ServerPlayer t : s.getPlayerList().getPlayers()) tellNotebook(p, t);
                send(p);
            }
            case "stPeel" -> {   // it comes off: a sticker is lost, a patch or a charm comes back
                int to = Net.i(o, "to", -1), i = Net.i(o, "i", -1);
                if (to == -4) {   // off a block or a chest out there (PERSONALIZAR): lost
                    var cl = city(p);
                    var pos = canon(cl, new net.minecraft.core.BlockPos(Net.i(o, "wx", 0), Net.i(o, "wy", 0), Net.i(o, "wz", 0)));
                    if (Plots.access(p, cl, pos) != Plots.Access.OWNER) return;
                    ListTag l = d.listAt(cl, pos);
                    if (i < 0 || i >= l.size()) return;
                    l.remove(i);
                    d.setDirty();
                    tell(cl, pos, null);
                    sendOne(p, cl, pos);
                    Fx.sound(p, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_BREAK, 0.7f, 1.3f);
                    return;
                }
                if (to >= size || to < -2 && to != -5 && to != -6 || to == -5 && i == 0) return;   // (the shirt itself comes off from INVENTARIO)
                if (to >= 0) {   // somebody else's: used, never changed
                    String maker = data(p.getInventory().getItem(to)).getString("network_owner");
                    if (!maker.isEmpty() && !maker.equals(p.getGameProfile().getName())) { say(p, false, "Eso lo hizo " + maker + ": no se le sacan los stickers."); return; }
                }
                ListTag l = d.listOf(p, to);
                if (i < 0 || i >= l.size()) return;
                CompoundTag off = l.getCompound(i);
                Def kept = off.getInt("t") == 1 || off.getInt("t") == 2 ? d.defs.get(off.getInt("i")) : null;   // a patch unstitches and a charm unhooks whole; a sticker is lost
                l.remove(i);
                if (kept != null) hand(p, sticker(kept, off.getInt("p")));
                d.store(p, to, l);
                Fx.sound(p, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_BREAK, 0.7f, 1.3f);
                send(p);
            }
            case "stAdd" -> {
                String key = Net.s(o, "key", ""), name = Net.s(o, "name", "").trim();
                if (!Media.exists(s, key)) return;
                if (!op || o.has("player") && o.get("player").getAsBoolean()) {   // (the owner seeing the game as a player goes through the workshop like anyone)
                    if (!d.makers.contains(me)) return;
                    if (!atHome(p) && !op) { say(p, false, "El taller se usa desde tu casa: parate en tu parcela."); return; }
                    long have = d.defs.values().stream().filter(f -> f.makerId.equals(me.toString()) && f.state != 2 && !d.gone.contains(f.id)).count(), wait = d.defs.values().stream().filter(f -> f.makerId.equals(me.toString()) && f.state == 1).count();
                    if (have >= MAX_MADE) { say(p, false, "Ya tenés " + MAX_MADE + " diseños: es el máximo."); return; }
                    if (wait >= MAX_WAIT) { say(p, false, "Tenés " + MAX_WAIT + " diseños esperando revisión: esperá a que los miren."); return; }
                    int nid = d.nextId++, kd = Math.max(0, Math.min(3, Net.i(o, "kind", 0)));
                    String nm = name.isEmpty() ? KIND[kd] + " " + nid : name.substring(0, Math.min(24, name.length())).toUpperCase();
                    d.defs.put(nid, new Def(nid, nm, key, 0, false, o.has("holo") && o.get("holo").getAsBoolean(), kd, "", p.getGameProfile().getName(), me.toString(), op ? 0 : 1, op ? d.nextBuy++ : 0, Media.exists(s, Net.s(o, "lk", "")) ? Net.s(o, "lk", "") : ""));   // (the owner's own needs nobody to look at it)
                    d.setDirty();
                    if (op) { d.firstCopy(p, d.defs.get(nid)); say(p, true, "Listo: está en tu inventario. Para venderlo, MERCADO; más copias, TALLER."); all(s); return; }
                    NetworkMod.LOG.info("[taller] {} mandó a revisión #{} {}", p.getGameProfile().getName(), nid, nm);
                    for (ServerPlayer t : s.getPlayerList().getPlayers()) if (t.hasPermissions(2)) Fx.toast(t, Fx.CYAN, "TALLER", "PARA REVISAR|" + p.getGameProfile().getName() + " mandó " + nm + ".");
                    say(p, true, "Mandado a revisión. Cuando lo aprueben vas a poder fabricar copias.");
                    all(s);
                    return;
                }
                int id = d.nextId++;
                d.defs.put(id, new Def(id, name.isEmpty() ? KIND[Math.max(0, Math.min(3, Net.i(o, "kind", 0)))] + " " + id : name.substring(0, Math.min(24, name.length())).toUpperCase(), key, Math.max(0, Math.min(3, Net.i(o, "rar", 0))), true, o.has("holo") && o.get("holo").getAsBoolean(), Math.max(0, Math.min(3, Net.i(o, "kind", 0)))).lit(Media.exists(s, Net.s(o, "lk", "")) ? Net.s(o, "lk", "") : ""));
                d.setDirty();
                Fx.toast(p, Fx.CYAN, "STICKERS", "APROBADO|Ya sale en la cápsula.");
                all(s);
            }
            case "stDef" -> {   // the owner changes one: whether the capsule gives it, its rarity, its name, its collection, its picture (the ones already out keep the old one)
                Def f = d.defs.get(Net.i(o, "id", 0));
                if (!op || f == null) return;
                String nm = o.has("name") ? Net.s(o, "name", "").trim().toUpperCase() : f.name, col = o.has("col") ? Net.s(o, "col", "").trim().toUpperCase() : f.col, key = o.has("key") && Media.exists(s, Net.s(o, "key", "")) ? Net.s(o, "key", "") : f.key;
                if (nm.isEmpty()) nm = f.name;
                boolean on = !f.made() && (o.has("on") ? o.get("on").getAsBoolean() : f.on);   // (a player's never comes out of a capsule)
                d.defs.put(f.id, f.set(nm.substring(0, Math.min(24, nm.length())), key, Math.max(0, Math.min(3, Net.i(o, "rar", f.rar))), on, o.has("key") && o.has("holo") ? o.get("holo").getAsBoolean() : f.holo, col.substring(0, Math.min(16, col.length())), f.state, f.buy));
                d.setDirty();
                all(s);
            }
            case "stGive" -> {   // the admin, from the showcase: one of it, into the inventory
                Def f = d.defs.get(Net.i(o, "id", 0));
                if (!op || f == null) return;
                hand(p, sticker(f, 0));
                Fx.sound(p, net.minecraft.sounds.SoundEvents.ITEM_PICKUP, 0.6f, 1.2f);
            }
            case "opGive" -> {   // INVENTARIO OP: any thing of the game, for the server's owner only
                if (!op || !"RodSquare_".equalsIgnoreCase(p.getGameProfile().getName())) { Audit.alert(p, 3, "op-inventario", "pidió un ítem del inventario OP sin ser el dueño"); return; }
                var it = BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.tryParse(o.has("id") ? o.get("id").getAsString() : "")).orElse(null);
                if (it == null || it == Items.AIR) return;
                ItemStack st = new ItemStack(it, Math.max(1, Math.min(it.getDefaultMaxStackSize(), Net.i(o, "n", 1))));
                hand(p, st);
                NetworkMod.LOG.info("[op] {} sacó {} x{}", p.getGameProfile().getName(), BuiltInRegistries.ITEM.getKey(it), st.getCount());
                Fx.sound(p, net.minecraft.sounds.SoundEvents.ITEM_PICKUP, 0.6f, 1.2f);
            }
            case "stDel" -> {   // the admin deletes a design: it stops coming out and leaves the list
                Def f = d.defs.get(Net.i(o, "id", 0));
                if (!op || f == null) return;
                d.defs.put(f.id, f.set(f.name, f.key, f.rar, false, f.holo, f.col, f.state, f.buy));
                d.gone.add(f.id);
                d.setDirty();
                all(s);
            }
            case "stCfg" -> {
                if (!op) return;
                int k = Math.max(0, Math.min(3, Net.i(o, "k", 0)));
                d.prices[k] = Math.max(0, Math.min(640, Net.i(o, "price", d.prices[k])));
                String coin = Net.s(o, "coin", "");
                if (!coin.isEmpty() && net.minecraft.resources.ResourceLocation.tryParse(coin) != null && BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.ResourceLocation.parse(coin))) d.coins[k] = coin;
                for (int i = 0; i < 4; i++) d.odds[i] = Math.max(0, Math.min(1000, Net.i(o, "o" + i, d.odds[i])));
                d.setDirty();
                all(s);
            }
            case "stRefund" -> {
                if (!op) return;
                int n = Net.i(o, "n", 0);
                for (CompoundTag c : d.log) if (c.getInt("n") == n && !c.getBoolean("back")) { d.refund(s, c); d.told(s); return; }
            }
            case "stRetire" -> {   // the owner takes a design back whole: the shop's with every purchase refunded; a player's with every copy gone (nobody paid the shop for those)
                Def f = d.defs.get(Net.i(o, "id", 0));
                if (!op || f == null) return;
                int back = 0;
                if (f.made()) { if (f.buy > 0) d.revoke(s, f.buy); }
                else for (CompoundTag c : new ArrayList<>(d.log)) if (c.getInt("id") == f.id && !c.getBoolean("back")) { d.refund(s, c); back++; }
                d.defs.put(f.id, f.set(f.name, f.key, f.rar, false, f.holo, f.col, f.made() ? 2 : f.state, f.buy));
                d.gone.add(f.id);
                d.setDirty();
                NetworkMod.LOG.info("[stickers] {} retiró #{} {}{}", p.getGameProfile().getName(), f.id, f.name, f.made() ? " (de " + f.maker + ")" : ": " + back + " compras devueltas");
                say(p, true, f.made() ? "Retirado: sus copias ya no se ven ni se usan." : "Retirado: " + back + " compras devueltas.");
                d.told(s);
            }
            case "stHold" -> {   // for the owner: who got that one out of a capsule (and still has the purchase), how many are for sale, how many the people here carry
                Def f = d.defs.get(Net.i(o, "id", 0));
                if (!op || f == null) return;
                Map<String, Integer> got = new LinkedHashMap<>();
                for (CompoundTag c : d.log) if (c.getInt("id") == f.id && !c.getBoolean("back")) got.merge(c.getString("who"), 1, Integer::sum);
                int carried = 0, sale = 0;
                for (ServerPlayer t : s.getPlayerList().getPlayers()) for (int i = 0; i < t.getInventory().getContainerSize(); i++) carried += holds(t.getInventory().getItem(i), f.id);
                for (var x : Market.get(s).list.values()) sale += holds(x.item(), f.id);
                List<Object> out = new ArrayList<>();
                got.forEach((who, n) -> out.add(Map.of("who", who, "n", n)));
                Net.send(p, "stHold", Map.of("id", f.id, "l", out, "carried", carried, "sale", sale, "made", d.minted.getOrDefault(f.id, 0)));
            }
            case "stTlBuy" -> {   // the workshop, once
                if (d.makers.contains(me)) return;
                int have = Loot.safeDiamonds(p);
                if (!Loot.paySafe(p, TALLER)) { say(p, false, "El taller cuesta " + TALLER + " diamantes y tenés " + have + " guardados (encima y en los cofres de tu casa; los de arriba no cuentan)."); return; }
                d.makers.add(me);
                d.setDirty();
                NetworkMod.LOG.info("[taller] {} compró el taller", p.getGameProfile().getName());
                Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.6f, 1.4f);
                say(p, true, "Taller comprado: creá tus diseños desde tu casa.");
                send(p);
            }
            case "stTlMint" -> {   // copies of a design of yours that was approved: paid each, into your inventory (to stick, to give, to sell in the market)
                Def f = d.defs.get(Net.i(o, "id", 0));
                int n = Math.max(1, Math.min(10, Net.i(o, "n", 1)));
                if (f == null || !f.made() || !f.makerId.equals(me.toString()) || f.state != 0 || d.gone.contains(f.id) || d.revoked.contains(f.buy)) return;
                if (!atHome(p) && !op) { say(p, false, "El taller se usa desde tu casa: parate en tu parcela."); return; }
                if (p.getInventory().getFreeSlot() < 0) { say(p, false, "Tenés el inventario lleno: hacé un lugar (no se te cobró nada)."); return; }
                int cost = COPY * n, have = Loot.safeDiamonds(p);
                if (!Loot.paySafe(p, cost)) { say(p, false, "Fabricar " + n + " cuesta " + cost + " diamantes y tenés " + have + " guardados."); return; }
                ItemStack st = sticker(f, f.buy);
                st.setCount(n);
                hand(p, st);
                d.minted.merge(f.id, n, Integer::sum);
                d.setDirty();
                Persist.soon(p);
                NetworkMod.LOG.info("[taller] {} fabricó {} de #{} {}", p.getGameProfile().getName(), n, f.id, f.name);
                Fx.sound(p, net.minecraft.sounds.SoundEvents.ITEM_PICKUP, 0.6f, 1.2f);
                say(p, true, "Fabricaste " + n + ": están en tu inventario. Para venderlas, MERCADO.");
                send(p);
            }
            case "stTlDel" -> {   // one of yours that is waiting or was turned down: off your list
                Def f = d.defs.get(Net.i(o, "id", 0));
                if (f == null || !f.made() || !f.makerId.equals(me.toString()) || f.state == 0) return;
                d.defs.remove(f.id);
                d.setDirty();
                all(s);
            }
            case "stTlReview" -> {   // the owner looks at a player's design: in (its copies get their purchase number now) or turned down
                Def f = d.defs.get(Net.i(o, "id", 0));
                if (!op || f == null || !f.made() || f.state != 1) return;
                boolean ok = o.has("ok") && o.get("ok").getAsBoolean();
                d.defs.put(f.id, f.set(f.name, f.key, 0, false, f.holo, f.col, ok ? 0 : 2, ok ? d.nextBuy++ : 0));
                d.setDirty();
                NetworkMod.LOG.info("[taller] {} {} #{} {} de {}", p.getGameProfile().getName(), ok ? "aprobó" : "rechazó", f.id, f.name, f.maker);
                ServerPlayer mk = null;
                try { mk = s.getPlayerList().getPlayer(UUID.fromString(f.makerId)); } catch (Exception ex) { }
                if (ok && mk != null) d.firstCopy(mk, d.defs.get(f.id));
                if (mk != null) { if (ok) Fx.toast(mk, Fx.CYAN, "TALLER", "APROBADO|" + f.name + ": el primero ya está en tu inventario."); else Fx.err(mk, "TALLER", "RECHAZADO|" + f.name + " no fue aprobado."); }
                all(s);
            }
            default -> { }
        }
    }

    static float clamp(JsonObject o, String k, float lo, float hi, float def) {
        float v = o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsFloat() : def;
        return Float.isFinite(v) ? Math.max(lo, Math.min(hi, v)) : def;
    }
}
