package com.rodsquare.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static com.rodsquare.network.Ui.*;

/**
 * STICKERS. PEGAR: choose one of the stickers you carry and a thing of your inventory (or your notebook), turn it round
 * in 3D and click where it goes. CÁPSULA: what it gives and buying one. And the admin's pages (marked OP): making
 * stickers from a picture, what the capsule costs and gives, and what people bought, with refunds.
 */
public class StickerScreen extends DeckScreen {
    /** TALLER: a player's own designs (bought once, used from home): made on the same bench, looked at by the owner, copies to sell. */
    static final int TALLER = 11;
    static final int OPINV = 9, CAPS = 10;   // CAPS: the shop's capsules (only the owner)   // INVENTARIO OP: every thing there is (only the owner)
    static final int PEGAR = 0, CAPSULA = 1, CREAR = 2, CATALOGO = 3, COMPRAS = 4, ITEMS = 5, EXPO = 6, HUB = 7, PINTURAS = 8, NB = -2, BAG = -3, TEE = -5, PANTS = -6, WT = 1000;
    static final String[] KIND = {"STICKER", "PARCHE", "COLGANTE", "REMERA"};
    static final String[] TABS = {"PEGAR", "CÁPSULA", "CREAR STICKER", "CATÁLOGO", "COMPRAS", "ITEMS", "EXPOSITOR", "PERSONALIZAR", "CUADROS", "TODO", "CÁPSULAS", "TALLER"};
    static final int[] RAR = {0xFF9A9A96, 0xFF3B82F6, 0xFF9B4DFF, 0xFFFF8A1F};
    static final String[] RAR_NAME = {"COMÚN", "RARO", "ÉPICO", "LEGENDARIO"};
    /** What a player made is green, whatever else. */
    static final int MADE = 0xFF53FC18, AMBER = 0xFFFFB020;
    static boolean made(JsonObject f) { return f != null && !NetClient.s(f, "maker", "").isEmpty(); }
    static int tint(JsonObject f) { return f == null ? RAR[0] : made(f) ? MADE : RAR[Math.max(0, Math.min(3, NetClient.i(f, "rar", 0)))]; }
    static boolean hasTaller() { return NetClient.b(state, "taller"); }
    static List<JsonObject> myDefs() { List<JsonObject> l = new ArrayList<>(); for (var e : NetClient.arr(state, "defs")) { JsonObject f = e.getAsJsonObject(); if (NetClient.b(f, "mine") && !NetClient.b(f, "gone")) l.add(f); } return l; }
    /** A design of a player's: 0 approved, 1 waiting, 2 turned down, 3 taken back. */
    static final String[] MADE_STATE = {"APROBADO", "EN REVISIÓN", "RECHAZADO", "RETIRADO"};
    static final int[] MADE_COL = {MADE, AMBER, 0xFFFF1F3D, 0xFFFF1F3D};
    static int tlSel = -1, tlN = 1, catSel = -1;
    /** The owner's list: what is typed to find, and which collection ("" all, "@j" the players', "@r" the ones waiting). */
    static String catFind = "", catCol = "", catName = "", catColName = "";
    static boolean catRefocus;
    /** Who has the one chosen in the owner's list (asked for when it is chosen). */
    static JsonObject hold;
    static final int VX = 16, VY = 62, VS = 200;   // the 3D view

    static JsonObject state = new JsonObject();
    /** What the admin is pricing, and what things can be paid in. */
    static int cfgKind;
    static final String[] COINS = {"minecraft:diamond", "minecraft:iron_ingot", "minecraft:gold_ingot", "minecraft:emerald", "minecraft:copper_ingot", "minecraft:netherite_ingot", "minecraft:coal", "minecraft:redstone", "minecraft:lapis_lazuli"};
    static int tab, stamp, page, wonId, wonCap;
    /** What came out when it is not a sticker: {name, rar, t (1 shell, 2 keyboard, 3 backpack), n, had}. */
    static JsonObject wonX;
    /** The slot of the sticker you are placing, and of the thing it goes on (NB: your notebook; -1: none yet). */
    static int from = -1, target = -1;
    static float rot, yaw = 0.5f, pitch = 0.35f;
    /** How big the next one goes on the notebook: 1 as big as they go, down to 0.3. */
    static float nbSize = 1;
    /** Where the sticker you hold is set down on the thing, waiting for PEGAR: {face, u, v}, or null. */
    static float[] pend;
    /** How many go on what you look at. */
    int max() { return target == TEE ? 4 : target == NB ? Stickers.NB_MAX : Stickers.MAX + (target == BAG && StickerFx.BAGM.getOrDefault(minecraft.player.getUUID(), 0) != 0 ? 3 : 0); }
    /** The squares of what is stuck on it: five in a row. */
    int[] slotRect(int i) { return wide() ? new int[]{300 + i * 31, 266, 28, 28} : new int[]{226 + (i % 5) * 31, 190 + (i / 5) * 31, 28, 28}; }
    /** A thing of yours (a tool, a block, a chest): the whole width for it, alone; what goes on it in a strip underneath. The notebook, the backpack and the clothes keep their own page. */
    boolean wide() { return tab == PEGAR && !inspect && target != NB && target != BAG && target != TEE && target != PANTS; }
    /** The stickers you carry: a row under the thing, or the list beside it. */
    int[] stRect(int n) { return wide() ? new int[]{16 + n * 33, 266, 30, 30} : new int[]{226 + (n % 4) * 39, 78 + (n / 4) * 39, 36, 36}; }
    /** Your inventory's squares: big and in the middle while you choose what to work on. */
    int[] invRect(int i) { return wide() ? new int[]{183 + (i % 9) * 26, 104 + (i / 9) * 26 + (i >= 27 ? 6 : 0), 24, 24} : new int[]{394 + (i % 9) * 21, 100 + (i / 9) * 21 + (i >= 27 ? 4 : 0), 20, 20}; }
    /** A shirt thing in the inventory being looked at on its own (INSPECCIONAR), or null: the one you wear. */
    static net.minecraft.world.item.ItemStack teeItem;
    /** The view follows these smoothly (and keeps turning a little after you let go): where the mouse took it. */
    static float tyaw = 0.5f, tpitch = 0.35f, vyaw, tzoom = 1, panX, panY, tpanX, tpanY, shownYaw = Float.NaN, shownPitch = Float.NaN;
    static long viewAt, lastDown;
    /** Each frame: ease the view to where it is going, coast after a throw, and (inspecting, left alone) turn by itself again. */
    void ease() {
        long now = Util.getMillis();
        float dt = viewAt == 0 ? 0 : Math.min(0.1f, (now - viewAt) / 1000f);
        viewAt = now;
        if (yaw != shownYaw) tyaw = yaw;   // set from elsewhere (a new thing, the bag's back): go there at once
        if (pitch != shownPitch) tpitch = pitch;
        boolean held = now - dragAt < 60;
        if (!held) { tyaw += vyaw * dt * 60; vyaw *= (float) Math.exp(-dt * 3.5f); }
        if (inspect && now - dragAt > 2500) tyaw += dt * 0.35f * Math.min(1, (now - dragAt - 2500) / 1500f);   // and back to turning slowly, easing in
        float k = 1 - (float) Math.exp(-dt * 14);
        yaw += (tyaw - yaw) * k; pitch += (tpitch - pitch) * k;
        izoom += (tzoom - izoom) * k; panX += (tpanX - panX) * k; panY += (tpanY - panY) * k;
        shownYaw = yaw; shownPitch = pitch;
    }
    static long wonAt, saidAt, dragAt;
    /** Only looking at the thing: it turns by itself, with what it is and what it carries beside it. */
    static boolean inspect;
    static String said = "";
    static boolean saidOk;
    int seen = stamp, opTabX;
    double downX, downY;
    boolean moved;
    final long openedAt = Util.getMillis();
    EditBox name;

    StickerScreen() { super(Component.literal("STICKERS")); NetClient.send("stGet", null); }
    @Override public void removed() { wonAt = 0; super.removed(); }
    /** While something bought is opening nothing gets you out: not ESC, not a key; only its two buttons, when they come. */
    @Override public boolean shouldCloseOnEsc() { return wonAt <= 0; }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (tab == CREAR && Maker.tee() && (mods & 2) != 0 && (key == 90 || key == 89)) { if (key == 90 && (mods & 1) == 0) TeeMaker.undo(); else TeeMaker.redo(); rebuildWidgets(); return true; }   // ctrl+z, ctrl+y / ctrl+shift+z
        return wonAt > 0 || super.keyPressed(key, scan, mods);
    }

    static void onState(JsonObject o) {
        state = o; stamp++;
        StickerFx.REVOKED.clear();
        NetClient.arr(o, "revoked").forEach(e -> StickerFx.REVOKED.add(e.getAsInt()));
        StickerFx.LIGHTS.clear();
        for (var e : NetClient.arr(o, "defs")) { JsonObject f = e.getAsJsonObject(); String lk = NetClient.s(f, "lk", ""); if (!lk.isEmpty()) StickerFx.LIGHTS.put(NetClient.s(f, "key", ""), lk); }
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.player != null) { StickerFx.NOTEBOOKS.put(mc.player.getUUID(), placed(NetClient.arr(o, "nb"))); StickerFx.BAGS.put(mc.player.getUUID(), placed(NetClient.arr(o, "bag"))); StickerFx.SHIRTS.put(mc.player.getUUID(), placed(NetClient.arr(o, "shirt"))); StickerFx.PANTS.put(mc.player.getUUID(), placed(NetClient.arr(o, "pants"))); StickerFx.LOOKS.put(mc.player.getUUID(), NetClient.i(o, "look", 1)); StickerFx.BAGM.put(mc.player.getUUID(), NetClient.i(o, "bagm", 0)); StickerFx.bagPreset = NetClient.i(o, "bagp", 1);
            JsonArray nbs = NetClient.arr(o, "nbs"); if (nbs.size() == 2) StickerFx.NBSTYLE.put(mc.player.getUUID(), new int[]{nbs.get(0).getAsInt(), nbs.get(1).getAsInt()});
            JsonArray skn = NetClient.arr(o, "skin"); if (skn.size() == 2) StickerFx.SKINS.put(mc.player.getUUID(), new int[]{skn.get(0).getAsInt(), skn.get(1).getAsInt()});
            BAGLOOK.clear();
            JsonObject bl = NetClient.obj(o, "baglooks");
            if (bl != null) for (var en : bl.entrySet()) try { BAGLOOK.put(Integer.parseInt(en.getKey()), placed(en.getValue().getAsJsonArray())); } catch (Exception ignored) { }
            JsonArray ow = NetClient.arr(o, "bags"); int[] owned = new int[ow.size()]; for (int i = 0; i < owned.length; i++) owned[i] = ow.get(i).getAsInt(); StickerFx.BAGS_OWNED.put(mc.player.getUUID(), owned); }
    }

    /** {key, x, y, rot, id, face, kind} */
    static Object[][] placed(JsonArray a) {
        Object[][] out = new Object[a.size()][];
        for (int i = 0; i < a.size(); i++) { JsonObject c = a.get(i).getAsJsonObject(); out[i] = new Object[]{NetClient.s(c, "k", ""), (float) NetClient.d(c, "x", 0.5), (float) NetClient.d(c, "y", 0.5), (float) NetClient.d(c, "r", 0), NetClient.i(c, "i", 0), NetClient.i(c, "f", 0), NetClient.i(c, "t", 0), (float) NetClient.d(c, "s", 1)}; }   // [7]: how big, on the notebook
        return out;
    }

    /** {key, face, x, y, rot, wear, purchase} */
    static Object[][] world(JsonArray a) {
        Object[][] out = new Object[a.size()][];
        for (int i = 0; i < a.size(); i++) { JsonObject c = a.get(i).getAsJsonObject(); out[i] = new Object[]{NetClient.s(c, "k", ""), NetClient.i(c, "f", 0), (float) NetClient.d(c, "x", 0.5), (float) NetClient.d(c, "y", 0.5), (float) NetClient.d(c, "r", 0), (float) NetClient.d(c, "w", 0), NetClient.i(c, "p", 0), NetClient.i(c, "i", 0), NetClient.i(c, "t", 0), (float) NetClient.d(c, "s", 1)}; }
        return out;
    }

    static JsonObject def(int id) {
        for (var e : NetClient.arr(state, "defs")) if (NetClient.i(e.getAsJsonObject(), "id", -1) == id) return e.getAsJsonObject();
        return null;
    }

    /** The colour behind a thing that is for customising: a capsule white, a sticker its rarity, a thing with stickers the best of them. 0: none. */
    static int tint(ItemStack st) {
        net.minecraft.world.item.component.CustomData cd = st.isEmpty() ? null : st.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return 0;
        CompoundTag t = cd.getUnsafe();
        if (t.contains(Stickers.CAPSULE)) return 0xFFE8E8E6;
        int best = -1;
        if (t.contains(Stickers.STICKER)) best = rarOf(t.getCompound(Stickers.STICKER).getInt("i"));
        else if (t.contains(Stickers.TAG)) { ListTag l = t.getList(Stickers.TAG, 10); for (int i = 0; i < l.size(); i++) if (!StickerFx.REVOKED.contains(l.getCompound(i).getInt("p"))) best = Math.max(best, rarOf(l.getCompound(i).getInt("i"))); }
        return best < 0 ? 0 : 0xB0000000 | RAR[best] & 0xFFFFFF;
    }
    /** How many stickers a thing carries (refunded ones are gone). */
    static int count(ItemStack st) {
        net.minecraft.world.item.component.CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd == null || !cd.contains(Stickers.TAG)) return 0;
        ListTag l = cd.getUnsafe().getList(Stickers.TAG, 10);
        int n = 0;
        for (int i = 0; i < l.size(); i++) if (!StickerFx.REVOKED.contains(l.getCompound(i).getInt("p"))) n++;
        return n;
    }
    static int rarOf(int id) { JsonObject f = def(id); return f == null ? 0 : Math.max(0, Math.min(3, NetClient.i(f, "rar", 0))); }

    /** The admin's hidden page (the clock opens it): making stickers, the capsule's settings, purchases, the showcase. */
    static boolean admin;
    boolean op() { return minecraft.player != null && minecraft.player.hasPermissions(2) && !NetClient.asUser; }
    ItemStack inv(int slot) { if (slot == WT) return wstack(); return minecraft.player == null || slot < 0 || slot >= minecraft.player.getInventory().getContainerSize() ? ItemStack.EMPTY : minecraft.player.getInventory().getItem(slot); }
    ItemStack held() { return minecraft.player == null ? ItemStack.EMPTY : minecraft.player.getMainHandItem(); }
    static CompoundTag data(ItemStack st) { var cd = st.get(DataComponents.CUSTOM_DATA); return cd == null ? new CompoundTag() : cd.getUnsafe(); }   // (read only: copying it for every slot of every frame was slow)
    /** The loose sticker in a slot ({i, k, p}), or empty. */
    CompoundTag sticker(int slot) { return data(inv(slot)).getCompound(Stickers.STICKER); }
    BakedModel model(ItemStack st) { return StickerFx.model(st); }
    StickerFx.Surf surf(ItemStack st) { return st.isEmpty() ? null : StickerFx.surf(st, model(st)); }
    /** Things that take stickers: weapons, tools, armour, and a whole block that is the only one of its stack. */
    boolean takes(ItemStack st) { CompoundTag d = data(st); return !st.isEmpty() && !d.contains(Stickers.STICKER) && !d.contains(Stickers.CAPSULE) && Stickers.allowed(st) && surf(st) != null; }

    /** From PERSONALIZAR: ITEMS lists only things, CUBOS only blocks. */
    /** For the bag: patches and charms; for the notebook: stickers. */
    boolean usable(ItemStack st) { CompoundTag c = Stickers.data(st).getCompound(Stickers.STICKER); if (c.isEmpty()) return false; int t = c.getInt("t"); return hubPick == 0 ? t == 1 || t == 2 : t == 0 || t == 2 && hubPick == 3; }   // (CUBOS: charms too, they hang)
    /** Your chests out in the city: {x, y, z, double}. */
    static final List<int[]> CHESTS = new ArrayList<>();
    static int chestsAt;
    /** What each backpack you own but are not wearing has on (by model; 0 yours). */
    static final Map<Integer, Object[][]> BAGLOOK = new java.util.HashMap<>();
    static void chests(JsonObject o) { CHESTS.clear(); for (var e : NetClient.arr(o, "l")) { JsonObject c = e.getAsJsonObject(); CHESTS.add(new int[]{NetClient.i(c, "x", 0), NetClient.i(c, "y", 0), NetClient.i(c, "z", 0), NetClient.b(c, "d") ? 1 : 0}); } if (net.minecraft.client.Minecraft.getInstance().screen instanceof StickerScreen s) s.rebuild(); }
    /** The little cross on a stuck sticker (0.73: its own drawing: as a button of words its mark fell outside its square). */
    static final class Cross extends net.minecraft.client.gui.components.Button {
        Cross(int x, int y, Runnable r) { super(x, y, 11, 11, Component.literal("despegar"), b -> r.run(), DEFAULT_NARRATION); }
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            boolean hot = isHovered();
            g.fill(getX(), getY(), getX() + 11, getY() + 11, hot ? RED : 0xE0101010);
            g.renderOutline(getX(), getY(), 11, 11, hot ? TEXT : LINE);
            for (int k = 0; k < 5; k++) { g.fill(getX() + 3 + k, getY() + 3 + k, getX() + 4 + k, getY() + 4 + k, TEXT); g.fill(getX() + 7 - k, getY() + 3 + k, getX() + 8 - k, getY() + 4 + k, TEXT); }
        }
    }
    static final class ChestChip extends net.minecraft.client.gui.components.Button {
        final boolean dbl;
        ChestChip(int x, int y, boolean dbl, Runnable r) { super(x, y, 20, 20, Component.literal("cofre"), b -> r.run(), DEFAULT_NARRATION); this.dbl = dbl; setTooltip(net.minecraft.client.gui.components.Tooltip.create(ClientEvents.vt(dbl ? "COFRE DOBLE" : "COFRE"))); }
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            g.fill(getX(), getY(), getX() + 20, getY() + 20, 0xFF1A1608);
            g.renderOutline(getX(), getY(), 20, 20, isHovered() ? TEXT : YELLOW);
            g.renderItem(new ItemStack(Items.CHEST), getX() + 2, getY() + 2);
            if (dbl) { g.pose().pushPose(); g.pose().translate(0, 0, 200); g.drawString(net.minecraft.client.Minecraft.getInstance().font, "x2", getX() + 11, getY() + 12, 0xFFFFD23F, true); g.pose().popPose(); }
        }
    }
    boolean shows(ItemStack st) { if (!takes(st)) return false; boolean blk = st.getItem() instanceof net.minecraft.world.item.BlockItem; return hubPick == 2 ? !blk : hubPick != 3 || blk; }
    /** What is stuck on the thing you are looking at. */
    Object[][] stuck() {
        if (target == NB) return placed(NetClient.arr(state, "nb"));
        if (target == BAG) return placed(NetClient.arr(state, "bag"));
        if (target == TEE && teeItem != null) { Object[][] p = Uniform.patches(teeItem); return p == null ? new Object[0][] : p; }
        if (target == TEE) { Object[][] a = placed(NetClient.arr(state, "shirt")); return a.length == 0 ? a : java.util.Arrays.copyOfRange(a, 1, a.length); }   // (the shirt itself is the first)
        else if (target == PANTS) return placed(NetClient.arr(state, "pants"));
        ListTag l = data(inv(target)).getList(Stickers.TAG, 10);
        Object[][] out = new Object[l.size()][];
        for (int i = 0; i < l.size(); i++) { CompoundTag c = l.getCompound(i); out[i] = new Object[]{c.getString("k"), c.getFloat("x"), c.getFloat("y"), c.getFloat("r"), c.getInt("i"), c.getInt("f")}; }
        return out;
    }

    /** What the sticker you hold is: 0 sticker, 1 patch, 2 charm. */
    int kind() { return sticker(from).getInt("t"); }
    /** Where it goes, for the server: a slot, -1 the notebook, -2 the backpack. */
    int dest() { return target == NB ? -1 : target == BAG ? -2 : target == TEE ? -5 : target == PANTS ? -6 : target == WT ? -4 : target; }
    /** A message to the server about what you look at: with the place, when it is a chest or block out there. */
    Map<String, Object> msg(Object... kv) {
        Map<String, Object> m = new java.util.HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        if (target == WT && wpos != null) { m.put("wx", wpos.getX()); m.put("wy", wpos.getY()); m.put("wz", wpos.getZ()); }
        return m;
    }

    // ---- a chest (or block) out in the world, chosen in the x-ray view: it is looked at as an item that carries what is on it
    static net.minecraft.core.BlockPos wpos;
    static ItemStack wcache;
    static int wcv = -1;
    /** What the server says is there (the chest is in the city; the notebook may be open in your room). */
    static net.minecraft.world.item.Item wItem = Items.AIR;
    static boolean wDbl;
    static net.minecraft.core.BlockPos wOther;
    static Object[][] wList = new Object[0][];
    static int wv;
    static void wOne(JsonObject o) {
        net.minecraft.core.BlockPos at = new net.minecraft.core.BlockPos(NetClient.i(o, "x", 0), NetClient.i(o, "y", 0), NetClient.i(o, "z", 0)), other = new net.minecraft.core.BlockPos(NetClient.i(o, "ox", 0), NetClient.i(o, "oy", 0), NetClient.i(o, "oz", 0));
        if (wpos == null || !wpos.equals(at) && !(NetClient.b(o, "dbl") && wpos.equals(other))) return;
        wpos = at;   // (a double chest answers for itself from its right half)
        var bl = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.tryParse(NetClient.s(o, "b", "minecraft:air")));
        wItem = bl.asItem(); wDbl = NetClient.b(o, "dbl"); wList = world(NetClient.arr(o, "l")); wv++;
        wOther = wDbl ? new net.minecraft.core.BlockPos(NetClient.i(o, "ox", 0), NetClient.i(o, "oy", 0), NetClient.i(o, "oz", 0)) : null;
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof StickerScreen s) s.rebuild();
    }
    static ItemStack wstack() {
        if (wpos == null || wItem == Items.AIR) return ItemStack.EMPTY;
        if (wcache != null && wcv == wv) return wcache;
        ItemStack st = new ItemStack(wItem);
        ListTag l = new ListTag();
        for (Object[] o : wList) { CompoundTag c = new CompoundTag(); c.putString("k", (String) o[0]); c.putInt("f", (Integer) o[1]); c.putFloat("x", (Float) o[2]); c.putFloat("y", (Float) o[3]); c.putFloat("r", (Float) o[4]); c.putInt("p", (Integer) o[6]); c.putInt("i", (Integer) o[7]); l.add(c); }
        if (!st.isEmpty()) Stickers.write(st, l);
        wcache = st; wcv = wv;
        return st;
    }
    static boolean wJoined() { return wDbl; }

    /** The double chest on the bench: both halves as the game draws them, its stickers over the two, and the one being placed. */
    void dchest(PoseStack ps, GuiGraphics g, float[] h) {
        if (!(wItem instanceof net.minecraft.world.item.BlockItem bi) || !(bi.getBlock() instanceof net.minecraft.world.level.block.ChestBlock cb)) return;
        ps.pushPose();
        ps.translate(-1, -0.5f, -0.5f);
        for (int k = 0; k < 2; k++) {
            var st = cb.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, net.minecraft.core.Direction.SOUTH).setValue(net.minecraft.world.level.block.ChestBlock.TYPE, k == 0 ? net.minecraft.world.level.block.state.properties.ChestType.RIGHT : net.minecraft.world.level.block.state.properties.ChestType.LEFT);
            var be = cb.newBlockEntity(new net.minecraft.core.BlockPos(0, -1000, 0), st);
            if (be == null) continue;
            be.setLevel(minecraft.level);
            var r = minecraft.getBlockEntityRenderDispatcher().getRenderer(be);
            ps.pushPose(); ps.translate(k, 0, 0);
            if (r != null) r.render(be, 0, ps, g.bufferSource(), 0xF000F0, OverlayTexture.NO_OVERLAY);
            ps.popPose();
        }
        ps.translate(1 / 16f, 0, 1 / 16f);
        StickerFx.dstickers(ps, g.bufferSource(), 0xF000F0, wList, 0, net.minecraft.core.Direction.SOUTH, null, null);
        CompoundTag sk = sticker(from);
        if (h != null && !sk.isEmpty()) {   // where it would go
            net.minecraft.client.renderer.RenderType rt = StickerFx.type(sk.getString("k"));
            int f = (int) h[0];
            if (rt != null) StickerFx.box(ps.last(), g.bufferSource().getBuffer(rt), StickerFx.six(0xF000F0), StickerFx.DCHEST, f, h[1], h[2], rot, 0.004f + wList.length * 0.0012f + 0.003f, 0);
        }
        ps.popPose();
    }
    /** From the x-ray view: that chest (or block) on the bench. */
    static void openWorld(net.minecraft.core.BlockPos p) {
        wpos = p; wcache = null; wItem = Items.AIR; wList = new Object[0][]; wv++; target = WT; from = -1; inspect = false; tab = PEGAR; yaw = 0.5f; pitch = 0.35f;
        NetClient.send("stWGet", Map.of("wx", p.getX(), "wy", p.getY(), "wz", p.getZ()));
        net.minecraft.client.Minecraft.getInstance().setScreen(new StickerScreen());
    }
    /** Whether a loose one is listed for what you look at: patches and charms for the backpack, stickers for the rest; shirts never (they are worn). */
    static final String[] KIND_TAG = {"STICKER", "PARCHE", "COLGANTE"};
    static final int[] KIND_COL = {0xFFF2F4F4, 0xFFFFD23F, 0xFF00E5FF};
    /** The slots listed on the right, grouped by kind (stickers, then patches, then charms): eight at most. */
    int[] shown() { int[] all = carried(); stAt = Math.max(0, Math.min(stAt, all.length - 8)); return java.util.Arrays.copyOfRange(all, stAt, Math.min(all.length, stAt + 8)); }
    /** Every one you carry that goes on this; the list shows eight of them from here on (the wheel over it moves on). */
    static int stAt;
    int[] carried() {
        int[] out = new int[41];
        int n = 0;
        for (int k = 0; k < 3; k++) for (int i = 0; i < 41; i++) { CompoundTag c = sticker(i); if (listed(c) && c.getInt("t") == k) out[n++] = i; }
        return java.util.Arrays.copyOf(out, n);
    }
    boolean overList(double mx, double my) { return wide() ? mx >= 16 && mx < 290 && my >= 250 && my < 300 : mx >= 226 && mx < 384 && my >= 62 && my < 158; }
    boolean listed(CompoundTag c) { int k = c.getInt("t"); return !c.isEmpty() && k != 3 && (target == BAG ? k != 0 : target == TEE ? k == 1 : target == PANTS ? k == 1 : target == -1 || k == 0 || k == 2 && cube()); }
    /** Whether what you hold can go on what you look at. */
    boolean fits() { return target == BAG ? kind() != 0 : target == TEE ? kind() == 1 : target == PANTS ? kind() == 1 : kind() == 0 || kind() == 2 && cube(); }
    /** A cube (a block of yours out there, or one in the inventory): charms go on it too, and hang. */
    boolean cube() { return target == WT ? wItem instanceof net.minecraft.world.item.BlockItem bi && !(bi.getBlock() instanceof net.minecraft.world.level.block.ChestBlock) : target >= 0 && inv(target).getItem() instanceof net.minecraft.world.item.BlockItem; }

    void rebuild() { rebuildWidgets(); }
    @Override int tabIndex() { return admin ? -1 : tab == CAPSULA ? RoomScreen.TIENDA : inspect && tab == PEGAR ? RoomScreen.INVENTARIO : RoomScreen.DRESS; }

    /** The five setups of the backpack you have on: each keeps its own patches and charms. */
    void presets(int x, int y) {
        for (int k = 1; k <= 5; k++) { int v = k; addRenderableWidget(new NButton(x + (k - 1) * 21, y, 19, 16, ClientEvents.vt(String.valueOf(k)), b -> { NetClient.send("bagPreset", Map.of("p", v)); StickerFx.bagPreset = v; rebuildWidgets(); }, StickerFx.bagPreset == k)).accent(RED); }
    }
    NButton btn(String s, int x, int y, int w, Runnable r) { return addRenderableWidget(new NButton(x, y, w, 16, ClientEvents.vt(s), b -> r.run(), false)); }

    @Override
    void build() {
        tabs(tabIndex());   // the one you are on, marked: PERSONALIZAR here, TIENDA for the capsule, INVENTARIO when inspecting   // (the capsule is the shop's: it has no tab here)
        if (tab > CAPSULA && tab != ITEMS && tab != HUB && tab != TALLER && !(tab == CREAR && hasTaller()) && !op()) tab = PEGAR;
        if (tab != CREAR && tab != TALLER) Maker.fromTaller = false;
        Maker.player = !op() || Maker.fromTaller;   // (the owner in the TALLER makes his own too: to his inventory, to sell)
        int x = 16;
        opTabX = 0;
        if (tab != CAPSULA && tab != CREAR && tab != CATALOGO && tab != COMPRAS && tab != EXPO && tab != PINTURAS && tab != OPINV && tab != CAPS) admin = false;   // (anywhere else: the normal rows)
        if (tab != CAPSULA && !admin) {   // PERSONALIZAR, then what you dress up (the bench, set to it), then the designs, then the admin's pages
            int sel = tab == HUB ? 0 : tab != PEGAR ? -1 : target == BAG ? 1 : target == NB ? 2 : target == TEE || target == PANTS ? 4 : target == WT || hubPick == 3 ? 5 : 3;
            String[] names = {"PERSONALIZAR", "MOCHILA", "NOTEBOOK", "ITEMS", "ROPA", "CUBOS"};   // (the chests are under CUBOS; ROPA: the shirt and the trousers)
            int[] goes = {-1, 0, 1, 2, 5, 3};
            for (int k = 0; k < names.length; k++) {
                int go = k;
                Tab t = addRenderableWidget(new Tab(x, 41, names[k], 0.95f, sel == k, b -> { page = 0; if (go == 0) { tab = HUB; inspect = false; rebuildWidgets(); } else hubGo(goes[go]); }));
                x += t.getWidth() + 2;
            }
            Tab d = addRenderableWidget(new Tab(x, 41, "DISEÑOS", 0.95f, tab == ITEMS, b -> { tab = ITEMS; page = 0; pickFor = null; drag = null; homeAt = 0; rebuildWidgets(); }));
            x += d.getWidth() + 2;
            Tab tl = addRenderableWidget(new Tab(x, 41, "TALLER", 0.95f, tab == TALLER || tab == CREAR, b -> { tab = TALLER; page = 0; rebuildWidgets(); }));
            x += tl.getWidth() + 2;
        }
        for (int i : new int[]{CREAR, CATALOGO, COMPRAS, EXPO, PINTURAS, OPINV, CAPS}) {
            int idx = i;
            if (tab == CAPSULA || !op() || !admin || (i == OPINV || i == CAPS) && !owner()) continue;
            if (i == CREAR) { x += 26; opTabX = x; }   // the admin's pages stand apart, under the word OP
            Tab t = addRenderableWidget(new Tab(x, 41, TABS[i], 0.95f, i == tab, b -> { tab = idx; page = 0; expoSel = -1; if (idx == PINTURAS) paintings = null; rebuildWidgets(); }));
            x += t.getWidth() + 2;
        }
        if (tab == ITEMS && pickFor != null) {   // the chooser's own buttons
            var it = pickFor;
            boolean has = designs().stream().anyMatch(d -> d.is(it));
        }
        switch (tab) {
            case HUB -> { }   // (its five squares are clicked in down())
            case PEGAR -> {
                if (sticker(from).isEmpty() || kind() == 3) from = -1;
                if (from >= 0 && kind() != 0 && target != BAG && target != PANTS && !(target == TEE && kind() == 1) && !(kind() == 2 && cube())) { target = BAG; yaw = 0.5f + (float) Math.PI; pitch = 0.3f; }   // a patch or a charm: the backpack comes up by itself
                if (from >= 0 && !fits()) from = -1;
                if (from < 0 || target == -1 || inspect) pend = null;
                if (inspect) {
                    btn("◀ VOLVER", 16, 304, 80, () -> { RoomScreen.tab = RoomScreen.INVENTARIO; RoomScreen.warm = true; NetClient.send("roomPc", java.util.Map.of("quiet", 1)); });
                    if (target < 0 || takes(inv(target))) btn(target == BAG ? "APLICAR PARCHES Y COLGANTES" : "APLICAR STICKERS", 424, 304, 160, () -> { inspect = false; rebuildWidgets(); }).accent(RED);
                } else {
                if (target >= 0 && target != WT && inv(target).isEmpty()) target = -1;   // (a thing that takes no stickers can still be looked at)
                btn("◀ VOLVER", 16, target == NB ? 320 : 304, 80, () -> { tab = HUB; from = -1; rebuildWidgets(); });   // (the notebook's shell and keyboard sit above it)   // back to PERSONALIZAR
                if (wide() && target != -1) btn("◀ OTRO ITEM", 494, 66, 86, () -> { target = -1; from = -1; pend = null; rebuildWidgets(); });   // back to choosing what to work on
                if (hubPick == 3 && target == -1) {   // the chests on your lots: one each (a double chest is one, worked whole)
                    if (chestsAt == 0) { chestsAt = 1; NetClient.send("stChests", null); }
                    int n = 0;
                    for (int[] c : CHESTS) {
                        if (n >= 8) break;
                        int cx = 183 + n * 26, kk = n;
                        TeeMaker.add(this, new ChestChip(cx, 240, c[3] == 1, () -> openWorld(new net.minecraft.core.BlockPos(CHESTS.get(kk)[0], CHESTS.get(kk)[1], CHESTS.get(kk)[2]))));
                        n++;
                    }
                }
                }
                Object[][] st = target == -1 ? new Object[0][] : stuck();
                for (int i = 0; i < st.length && !inspect; i++) { int idx = i; int[] q = slotRect(i);   // (the little cross on each: off it comes)
                    addRenderableWidget(new Cross(q[0] + 18, q[1], () -> NetClient.send("stPeel", msg("to", dest(), "i", target == TEE ? idx + 1 : idx)))); }
                if (pend != null && !inspect) {   // set down: this is what sticks it (until then it can still be moved)
                    int by = slotRect(Math.max(4, max() - 1))[1] + 34;
                    NButton pb = addRenderableWidget(new NButton(wide() ? 464 : 226, wide() ? 265 : by, wide() ? 120 : 152, wide() ? 30 : 22, ClientEvents.vt("PEGAR"), b -> {
                        if (pend != null && from >= 0 && !sticker(from).isEmpty()) NetClient.send("stPut", msg("from", from, "to", dest(), "f", (int) pend[0], "x", pend[1], "y", pend[2], "r", rot, "s", nbSize));
                        pend = null; rebuildWidgets(); }, true));
                    pb.accent(RED); pb.primary = true;
                }
                if (target == BAG) presets(inspect ? 104 : VX, inspect ? 306 : VY + VS + 4);   // its five setups: 1 2 3 4 5
                if (target == BAG && !inspect && StickerFx.BAGM.getOrDefault(minecraft.player.getUUID(), 0) == 0) {   // yours: its style and its clasp's colour (a shop one has neither)
                    int look = StickerFx.LOOKS.getOrDefault(minecraft.player.getUUID(), 1), cur = look >> 8 & 3, cc = look >> 10 & 7;
                    for (int k = 0; k < 4; k++) { int v = k; addRenderableWidget(new NButton(VX + k * 50, VY + VS + 22, 48, 14, ClientEvents.vt(Backpack.MODELS[k]), b -> NetClient.send("stLook", Map.of("v", look & ~(3 << 8) | v << 8)), cur == k)).accent(RED); }
                    for (int k = 0; k < 8; k++) { int v = k; addRenderableWidget(new EdgeSwatch(VX + 114 + k * 11, VY + VS + 4, 10, StickerFx.KEYCOLS[k], StickerFx.KEYNAMES[k], cc == k, () -> NetClient.send("stLook", Map.of("v", look & ~(7 << 10) | v << 10)))); }
                }
                if (target == WT && !inspect && wpos != null && wItem instanceof net.minecraft.world.item.BlockItem wbi && wbi.getBlock() instanceof net.minecraft.world.level.block.ChestBlock) {   // a chest: its colour (free) and its skin (yours, from the TIENDA)
                    int[] lk = ChestSkin.lookAt(wpos);
                    int cs = lk == null ? 0 : lk[0], cc = lk == null ? 0 : lk[1];
                    addRenderableWidget(new EdgeSwatch(VX, VY + vh() - 38, 14, 0x2A2A2A, "SIN COLOR", cc == 0, () -> NetClient.send("ckSet", msg("s", cs, "c", 0))));
                    for (int k = 0; k < ChestLooks.COLORS.length; k++) { int v = k + 1; addRenderableWidget(new EdgeSwatch(VX + 15 + k * 15, VY + vh() - 38, 14, ChestLooks.COLORS[k], ChestLooks.COLOR_NAME[k], cc == v, () -> NetClient.send("ckSet", msg("s", cs, "c", v)))); }
                    java.util.List<Integer> have = new java.util.ArrayList<>();
                    for (int s = 0; s < ChestLooks.SKIN.length; s++) if (ChestSkin.owns(s) || s == cs) have.add(s);
                    int at = Math.max(0, have.indexOf(cs)), prev = have.get((at + have.size() - 1) % have.size()), next = have.get((at + 1) % have.size());
                    btn("◀", VX, VY + vh() - 21, 16, () -> NetClient.send("ckSet", msg("s", prev, "c", cc)));
                    addRenderableWidget(new NButton(VX + 18, VY + vh() - 21, VS - 36, 16, ClientEvents.vt("SKIN: " + ChestLooks.SKIN[cs]), b -> { }, cs > 0)).accent(RED);
                    btn("▶", VX + VS - 16, VY + vh() - 21, 16, () -> NetClient.send("ckSet", msg("s", next, "c", cc)));
                }
                if ((target == TEE || target == PANTS) && !inspect) {   // ROPA: which piece
                    NButton re = addRenderableWidget(new NButton(VX, VY + VS + 4, VS / 2 - 1, 16, ClientEvents.vt("REMERA"), b -> { target = TEE; from = -1; rebuildWidgets(); }, false));   // as wide as the view between them, the name in the middle
                    NButton pa = addRenderableWidget(new NButton(VX + VS / 2 + 1, VY + VS + 4, VS / 2 - 1, 16, ClientEvents.vt("PANTALÓN"), b -> { target = PANTS; from = -1; rebuildWidgets(); }, false));
                    (target == TEE ? re : pa).primary(RED);
                }
                if ((target == NB || target == BAG || target == TEE || target == PANTS) && !inspect) {   // how big the next one goes (on the notebook, the backpack and the clothes)
                    btn("−", 300, 158, 16, () -> { nbSize = Math.max(0.3f, Math.round((nbSize - 0.1f) * 10) / 10f); rebuildWidgets(); });
                    btn("+", 320, 158, 16, () -> { nbSize = Math.min(1f, Math.round((nbSize + 0.1f) * 10) / 10f); rebuildWidgets(); });
                }
                if (target == NB && !inspect) {   // the colour of its keys
                    int look = StickerFx.LOOKS.getOrDefault(minecraft.player.getUUID(), 1), cur = (look >> 5) & 7;
                    for (int k = 0; k < 8; k++) { int v = k; addRenderableWidget(new EdgeSwatch(VX + 60 + k * 17, VY + VS + 4, 14, StickerFx.KEYCOLS[k], StickerFx.KEYNAMES[k], cur == k, () -> { NetClient.send("stLook", Map.of("v", look & ~(7 << 5) | v << 5)); Ui.accent(StickerFx.KEYCOLS[v]); rebuildWidgets(); })); }   // (yours lit up as you type, and everyone sees them)
                    int[] sty = StickerFx.nbStyle(minecraft.player.getUUID());   // its shell and its keyboard: the ones you got from capsules
                    var shells = NetClient.arr(state, "shells");
                    for (int k = 0, at = 0; k < shells.size(); k++) { int v = shells.get(k).getAsInt(); if (NbStyle.gone(v)) continue; int kk = at++; addRenderableWidget(new EdgeSwatch(VX + 60 + kk * 17, VY + VS + 22, 14, NbStyle.SHELL_RGB[Math.max(0, Math.min(NbStyle.SHELL.length - 1, v))], NbStyle.SHELL[Math.max(0, Math.min(NbStyle.SHELL.length - 1, v))], sty[0] == v, () -> NetClient.send("stNbStyle", Map.of("s", v)))); }
                    var kl = NetClient.arr(state, "keyst");
                    if (kl.size() > 1) {
                        int at = 0;
                        for (int k = 0; k < kl.size(); k++) if (kl.get(k).getAsInt() == sty[1]) at = k;
                        int prev = kl.get((at + kl.size() - 1) % kl.size()).getAsInt(), next = kl.get((at + 1) % kl.size()).getAsInt();
                        btn("◀", VX + 60, VY + VS + 40, 14, () -> NetClient.send("stNbStyle", Map.of("k", prev)));
                        btn("▶", VX + 60 + 7 * 17, VY + VS + 40, 14, () -> NetClient.send("stNbStyle", Map.of("k", next)));
                    }
                }
            }
            case CAPSULA -> { }   // (only the opening: it is bought in TIENDA)
            case CREAR -> {
                if (Maker.step < 0) Maker.step = Maker.src != null ? 2 : Maker.kind == 3 ? 1 : 0;   // (straight to the bench if there is work on it)
                if (Maker.tee()) { Maker.step = Math.max(1, Math.min(3, Maker.step)); TeeMaker.build(this); break; }   // a shirt has its own bench
                if (Maker.step > 1 && Maker.src == null) Maker.step = 1;   // (nothing to work on yet)
                if (Maker.step > 0) btn("◀ ATRÁS", 16, 304, 80, () -> { Maker.step--; rebuildWidgets(); });
                if (Maker.step == 0) {   // first: what it is, and nothing else on the page
                    for (int k = 0; k < 4; k++) { int v = k; addRenderableWidget(new NButton(16 + k * 143, 96, 137, 44, ClientEvents.vt(KIND[k]), b -> { Maker.kind = v; if (v == 1 && Maker.edge == 0) Maker.edge = 1; Maker.dirtyBase = true; Maker.step = v != 3 && Maker.src != null ? 2 : 1; rebuildWidgets(); }, Maker.kind == k)); }
                    break;
                }
                String[] shapes = {"CUADRADO", "REDONDO", "REDONDEADO", "SILUETA"}, brushes = {"NINGUNO", "RELIEVE", "HOLO", "BRILLO", "BORRAR"}, edges = {"BLANCO", "NEGRO", "ROJO", "AMARILLO", "CIAN", "VERDE", "VIOLETA"};
                int kx = 226, kw = 160, kcw = 39, kgp = 1;
                if (Maker.step == 1) {   // then its picture
                TeeMaker.add(this, new TeeMaker.Chip(220, 150, 160, Maker.src == null ? "+ ELEGIR IMAGEN" : "+ ELEGIR OTRA IMAGEN", false, 0, () -> { java.nio.file.Path p = Pick.file(); if (p != null) { Maker.open(p); rebuildWidgets(); } }));
                    if (Maker.src != null) addRenderableWidget(new NButton(424, 296, 160, 20, ClientEvents.vt("SIGUIENTE ▶"), b -> { Maker.step = 2; rebuildWidgets(); }, false).primary(RED));
                    break;
                }
                btn("◀", 396, 248, 18, () -> Maker.tryAt--); btn("▶", 566, 248, 18, () -> Maker.tryAt++);   // try it on another thing
                if (Maker.step == 2) {   // then how it looks: three things to decide, the rest behind MÁS HERRAMIENTAS
                for (int k = 0; k < 4; k++) { int v = k; TeeMaker.add(this, new TeeMaker.Chip(kx + k * (kcw + kgp), 90, kcw, shapes[k], Maker.shape == k, 0, () -> { Maker.shape = v; Maker.dirtyBase = true; rebuildWidgets(); })); }
                addRenderableWidget(new Slider(kx, 124, kw, "BORDE", 0, 16, Maker.border, v -> Math.round(v) == 0 ? "SIN BORDE" : Math.round(v) + "", v -> { if (Math.round(v) != Maker.border) { Maker.border = (int) Math.round(v); Maker.dirtyBase = true; } }).accent(RED));
                for (int k = 0; k < edges.length; k++) { int v = k; TeeMaker.add(this, new EdgeSwatch(kx + k * 23, 146, 21, Maker.EDGES[k], edges[k], Maker.edge == k, () -> { Maker.edge = v; Maker.dirtyBase = true; rebuildWidgets(); })); }
                int kbw = (kw - kgp * 4) / 5;
                    if (Maker.more) {
                String[] bg = {"VARITA", "GOMA", "AUTOMÁTICO", "DESHACER"};   // the background out, as in a picture editor
                for (int k = 0; k < 4; k++) { int v = k; TeeMaker.add(this, new TeeMaker.Chip(Maker.CX + k * 50, Maker.CY + Maker.CS + 12, 49, bg[k], k < 2 && Maker.brush == 5 + k, 0, () -> {
                    if (Maker.src == null) return;
                    switch (v) {
                        case 0, 1 -> Maker.brush = Maker.brush == 5 + v ? 0 : 5 + v;
                        case 2 -> Maker.autoBg();
                        default -> { if (!Maker.undo.isEmpty()) Maker.src = Maker.undo.pop(); else if (Maker.orig != null) Maker.src = Maker.orig.clone(); Maker.dirtyBase = true; }
                    }
                    rebuildWidgets();
                })); }
                int[] kpx = {0, 64, 32, 16}; String[] kpn = {"HD", "64 PX", "32 PX", "16 PX"};
                for (int k = 0; k < 4; k++) { int v = kpx[k]; TeeMaker.add(this, new TeeMaker.Chip(kx + k * (kcw + kgp), 106, kcw, kpn[k], Maker.pixel == v, 0, () -> { Maker.pixel = v; Maker.dirtyBase = true; rebuildWidgets(); })); }
                for (int k = 0; k < 5; k++) { int v = k; TeeMaker.add(this, new TeeMaker.Chip(kx + k * (kbw + kgp), 176, kbw, brushes[k], Maker.brush == k, 0, () -> { Maker.brush = v; rebuildWidgets(); })); }
                addRenderableWidget(new Slider(kx, 192, kw, "PINCEL", 3, 48, Maker.bsize, v -> Math.round(v) + "", v -> Maker.bsize = (int) Math.round(v)).accent(RED));
                TeeMaker.add(this, new TeeMaker.Chip(kx, 214, kw, "EFECTO DEL PINCEL EN TODO EL STICKER", false, 0, () -> { java.util.Arrays.fill(Maker.mask, (byte) (Maker.brush == 4 ? 0 : Maker.brush)); Maker.dirtyOut = true; }));
                    } else for (int k = 0; k < 4; k++) { int v = k; TeeMaker.add(this, new TeeMaker.Chip(kx + k * (kcw + kgp), 176, kcw, brushes[k], Maker.brush == k, 0, () -> { Maker.brush = v; java.util.Arrays.fill(Maker.mask, (byte) v); Maker.dirtyOut = true; rebuildWidgets(); })); }   // (plain: the effect goes on the whole of it)
                    TeeMaker.add(this, new TeeMaker.Chip(kx, 244, kw, Maker.more ? "MENOS HERRAMIENTAS" : "MÁS HERRAMIENTAS", Maker.more, 0, () -> { Maker.more = !Maker.more; rebuildWidgets(); }));
                    addRenderableWidget(new NButton(kx, 296, kw, 20, ClientEvents.vt("SIGUIENTE ▶"), b -> { Maker.step = 3; rebuildWidgets(); }, false).primary(RED));
                    break;
                }
                if (!Maker.player) for (int k = 0; k < 4; k++) { int v = k; TeeMaker.add(this, new TeeMaker.Chip(kx + k * (kcw + kgp), 126, kcw, TeeMaker.RAR_SHORT[k], Maker.rar == k, RAR[k], () -> { Maker.rar = v; rebuildWidgets(); })); }
                name = addRenderableWidget(new EditBox(font, kx, 92, kw, 14, Component.literal("nombre")));
                name.setMaxLength(24); name.setValue(Maker.name); name.setHint(Component.literal("nombre del sticker")); name.setResponder(v -> Maker.name = v);
                addRenderableWidget(new NButton(kx, 152, kw, 24, ClientEvents.vt(Maker.player ? (op() ? "CREAR: A MI INVENTARIO" : "MANDAR A REVISIÓN") : Maker.editing > 0 ? "GUARDAR LA IMAGEN NUEVA" : "APROBAR: A LA TIENDA"), b -> Maker.approve(), false).primary(RED)).active = Maker.src != null;
            }
            case EXPO -> {
                if (expoSel >= 0) btn("◀ VOLVER", 16, 304, 80, () -> { expoSel = -1; rebuildWidgets(); });
                else pager(onDefs().size(), 5, 16, 304);
                if (expoSel < 0) {   // filters: each kind, each rarity
                    int fx = 130;
                    for (int k = 0; k < EXPO_KINDS.length; k++) { int v = k - 1; int w = font.width(ClientEvents.vt(EXPO_KINDS[k])) + 12; addRenderableWidget(new NButton(fx, 54, w, 13, ClientEvents.vt(EXPO_KINDS[k]), b -> { expoKind = v; page = 0; rebuildWidgets(); }, expoKind == v)); fx += w + 3; }
                    fx = 330;   // (0.72.1: the rarities below, next to the pages: the kinds fill the top row)
                    for (int k = 0; k < EXPO_RARS.length; k++) { int v = k; int w = font.width(ClientEvents.vt(EXPO_RARS[k])) + 12; addRenderableWidget(new NButton(fx, 306, w, 13, ClientEvents.vt(EXPO_RARS[k]), b -> { expoRar = expoRar == v ? -1 : v; page = 0; rebuildWidgets(); }, expoRar == v).accent(RAR[k])); fx += w + 3; }
                }
            }
            case CAPS -> {   // the owner's capsules: one chosen on the left, what it is on the right
                if (!owner()) { tab = PEGAR; break; }
                var cl = NetClient.arr(state, "caps");
                if (cEdit == null) cEdit = cl.isEmpty() ? null : load(cl.get(0).getAsJsonObject());
                for (int i = 0; i < cl.size() && i < 12; i++) { JsonObject c = cl.get(i).getAsJsonObject(); int id = NetClient.i(c, "id", 0);
                    addRenderableWidget(new NButton(16, 62 + i * 18, 150, 16, ClientEvents.vt(NetClient.s(c, "name", "")), b -> { cEdit = load(c); rebuildWidgets(); }, cEdit != null && cEdit[0] == id)).accent(0xFF000000 | NetClient.i(c, "pill", 0)); }
                btn("+ NUEVA", 16, 62 + Math.min(12, cl.size()) * 18 + 4, 150, () -> { cEdit = new int[]{0, 10, 0xFFFFFF, 0xFFFFFF, 0, 0, 1}; cName = "CÁPSULA NUEVA"; cDesc = ""; cImg = ""; cBg = new int[]{0, 0, 1000, 0}; rebuildWidgets(); });
                if (cEdit == null) break;
                int[] e = cEdit;
                EditBox nm = addRenderableWidget(new EditBox(font, 180, 72, 200, 14, Component.literal("nombre")));
                nm.setMaxLength(24); nm.setValue(cName); nm.setResponder(v -> cName = v);
                EditBox ds = addRenderableWidget(new EditBox(font, 180, 88, 262, 13, Component.literal("texto")));   // (0.73.3) its line in the shop
                ds.setMaxLength(60); ds.setValue(cDesc); ds.setHint(Component.literal("texto en la tienda (qué trae)")); ds.setResponder(v -> cDesc = v);
                EditBox pr = addRenderableWidget(new EditBox(font, 392, 72, 50, 14, Component.literal("precio")));
                pr.setMaxLength(4); pr.setValue(String.valueOf(e[1])); pr.setFilter(v -> v.matches("\\d*")); pr.setResponder(v -> { try { e[1] = Math.max(1, Math.min(5000, Integer.parseInt(v))); } catch (NumberFormatException nfe) { } });
                for (int k = 0; k < CAP_COLS.length; k++) { int v = CAP_COLS[k];
                    addRenderableWidget(new EdgeSwatch(180 + k * 17, 104, 15, v, "#" + Integer.toHexString(v), e[2] == v, () -> { e[2] = v; rebuildWidgets(); }));
                    addRenderableWidget(new EdgeSwatch(180 + k * 17, 134, 15, v, "#" + Integer.toHexString(v), e[3] == v, () -> { e[3] = v; rebuildWidgets(); })); }
                for (int k = 0; k < NbStyle.FONTS.length; k++) { int v = k; addRenderableWidget(new NButton(180 + k * 72, 164, 70, 14, RoomScreen.capText(NbStyle.FONTS[k], k), b -> { e[4] = v; rebuildWidgets(); }, e[4] == k)); }
                for (int k = 0; k < NbStyle.GROUPS.length; k++) { int v = k;
                    addRenderableWidget(new NButton(180 + k % 6 * 66, 196 + k / 6 * 18, 64, 16, ClientEvents.vt(NbStyle.GROUPS[k]), b -> { e[5] ^= 1 << v; rebuildWidgets(); }, (e[5] >> k & 1) == 1)); }
                addRenderableWidget(new NButton(180, 244, 150, 16, ClientEvents.vt(e[6] == 1 ? "EN LA TIENDA: SÍ" : "EN LA TIENDA: NO"), b -> { e[6] ^= 1; rebuildWidgets(); }, e[6] == 1));
                addRenderableWidget(new NButton(180, 270, 150, 20, ClientEvents.vt("GUARDAR"), b -> {
                    Map<String, Object> m = new java.util.HashMap<>(Map.of("id", e[0], "name", cName, "price", e[1], "pill", e[2], "sign", e[3], "font", e[4], "groups", e[5]));
                    m.put("on", e[6] == 1); m.put("desc", cDesc); m.put("img", cImg); m.put("ix", cBg[0]); m.put("iy", cBg[1]); m.put("iz", cBg[2]); m.put("vig", cBg[3]);
                    NetClient.send("capSave", m);
                    if (e[0] == 0) cEdit = null;   // (the new one comes back with its number)
                }, false).primary(RED));
                addRenderableWidget(new NButton(452, 140, 64, 14, ClientEvents.vt(cBg[3] == 1 ? "VIÑETA: SÍ" : "VIÑETA: NO"), b -> { cBg[3] ^= 1; rebuildWidgets(); }, cBg[3] == 1));
                if (!cImg.isEmpty()) addRenderableWidget(new NButton(520, 140, 64, 14, ClientEvents.vt("SIN IMAGEN"), b -> { cImg = ""; cBg = new int[]{0, 0, 1000, cBg[3]}; rebuildWidgets(); }, false));
                if (e[0] > 0) btn(cDel == e[0] ? "¿BORRARLA? SÍ" : "BORRAR", 336, 270, 106, () -> { if (cDel == e[0]) { NetClient.send("capDel", Map.of("id", e[0])); cEdit = null; cDel = 0; } else cDel = e[0]; rebuildWidgets(); });
            }
            case OPINV -> {   // every thing: a search and pages
                opSearch = addRenderableWidget(new EditBox(font, 16, 62, 200, 14, Component.literal("buscar")));
                opSearch.setValue(opQuery); opSearch.setHint(Component.literal("buscar (en inglés o el id)")); opSearch.setResponder(v -> { opQuery = v; page = 0; });
                pager(opItems().size(), 120, 16, 304);
            }
            case PINTURAS -> {   // what players uploaded to Immersive Paintings: delete what should not be there (twice: no accidents)
                if (paintings == null) { paintings = new JsonObject(); paintAsked = Util.getMillis(); NetClient.send("ipList", null); }
                var l = NetClient.arr(paintings, "l");
                for (int i = page * 8; i < Math.min(l.size(), page * 8 + 8); i++) {
                    JsonObject c = l.get(i).getAsJsonObject();
                    String id = NetClient.s(c, "id", "");
                    int k = i - page * 8, px = 16 + (k % 2) * 290, py = 64 + (k / 2) * 56;
                    btn(id.equals(paintDel) ? "¿BORRAR? SÍ" : "BORRAR", px + 196, py + 30, 84, () -> { if (id.equals(paintDel)) { NetClient.send("ipDel", Map.of("id", id)); paintDel = ""; } else paintDel = id; rebuildWidgets(); }).accent(RED);
                }
                btn("ACTUALIZAR", 500, 296, 84, () -> { paintings = null; rebuildWidgets(); });
                pager(l.size(), 8, 16, 296);
            }
            case TALLER -> {   // a player's workshop: bought once; the list of their designs, and copies of the approved ones
                btn("◀ VOLVER", 16, 304, 80, () -> { tab = HUB; rebuildWidgets(); });
                if (!hasTaller()) { addRenderableWidget(new NButton(200, 222, 200, 24, ClientEvents.vt("COMPRAR EL TALLER · " + NetClient.i(state, "tlPrice", 500) + " ◆"), b -> NetClient.send("stTlBuy", Map.of()), false).primary(RED)); break; }
                List<JsonObject> mine = myDefs();
                addRenderableWidget(new NButton(264, 58, 118, 16, ClientEvents.vt("+ NUEVO DISEÑO"), b -> { Maker.fresh(); Maker.fromTaller = true; tab = CREAR; rebuildWidgets(); }, false).primary(RED));
                pager(mine.size(), 7, 104, 304);
                JsonObject f = null;
                for (JsonObject m : mine) if (NetClient.i(m, "id", 0) == tlSel) f = m;
                if (f == null) break;
                int id = NetClient.i(f, "id", 0), st = NetClient.i(f, "state", 0), copy = NetClient.i(state, "tlCopy", 25);
                if (st == 0) {
                    btn("−", 396, 204, 22, () -> { tlN = Math.max(1, tlN - 1); rebuildWidgets(); });
                    btn("+", 472, 204, 22, () -> { tlN = Math.min(10, tlN + 1); rebuildWidgets(); });
                    addRenderableWidget(new NButton(396, 228, 182, 22, ClientEvents.vt("FABRICAR " + tlN + " · " + tlN * copy + " ◆"), b -> NetClient.send("stTlMint", Map.of("id", id, "n", tlN)), false).primary(RED));
                } else if (st != 3) btn(delArm == id ? "¿SÍ, BORRAR?" : "BORRAR", 396, 228, 90, () -> { if (delArm == id) { NetClient.send("stTlDel", Map.of("id", id)); delArm = -1; tlSel = -1; } else delArm = id; rebuildWidgets(); }).accent(RED);
            }
            case CATALOGO -> {   // the owner's list of everything made: found by name, kind or collection; one chosen shows on the right, to change, give, copy or take back
                List<JsonObject> defs = catDefs();
                String[] kinds = {"TODOS", "STICKERS", "PARCHES", "COLGANTES", "REMERAS"};   // which kind to see
                for (int k = 0; k < 5; k++) { int v = k - 1; addRenderableWidget(new NButton(16 + k * 73, 58, 71, 13, ClientEvents.vt(kinds[k]), b -> { catKind = v; page = 0; rebuildWidgets(); }, catKind == v)); }
                EditBox find = addRenderableWidget(new EditBox(font, 16, 74, 84, 13, Component.literal("buscar")));
                find.setMaxLength(20); find.setValue(catFind); find.setHint(Component.literal("buscar…")); find.setResponder(v -> { if (!v.equals(catFind)) { catFind = v; page = 0; catRefocus = true; stamp++; } });
                if (catRefocus) { catRefocus = false; setFocused(find); find.setFocused(true); find.moveCursorToEnd(false); }
                List<String> cols = new ArrayList<>(List.of(""));
                int waiting = 0;
                for (var e : NetClient.arr(state, "defs")) { JsonObject f = e.getAsJsonObject(); String c = NetClient.s(f, "col", ""); if (!c.isEmpty() && !cols.contains(c) && cols.size() < 5) cols.add(c); if (made(f) && NetClient.i(f, "state", 0) == 1) waiting++; }
                cols.add("@j"); cols.add("@r");
                int fx = 104;
                for (String c : cols) {
                    String t = c.isEmpty() ? "TODAS" : c.equals("@j") ? "DE JUGADORES" : c.equals("@r") ? "PARA REVISAR " + waiting : c;
                    int w = font.width(ClientEvents.vt(t)) + 10;
                    NButton cb = addRenderableWidget(new NButton(fx, 74, w, 13, ClientEvents.vt(t), b -> { catCol = c; page = 0; rebuildWidgets(); }, catCol.equals(c)));
                    if (c.equals("@j")) cb.accent(MADE); else if (c.equals("@r") && waiting > 0) cb.accent(AMBER);
                    fx += w + 2;
                }
                for (int i = page * 8; i < Math.min(defs.size(), page * 8 + 8); i++) {
                    JsonObject f = defs.get(i);
                    int id = NetClient.i(f, "id", 0), rar = NetClient.i(f, "rar", 0), y = 92 + (i - page * 8) * 24;
                    boolean on = NetClient.b(f, "on");
                    if (made(f)) {   // a player's: to look at, or already in
                        if (NetClient.i(f, "state", 0) == 1) {
                            btn("APROBAR", 170, y + 3, 90, () -> NetClient.send("stTlReview", Map.of("id", id, "ok", true))).accent(MADE);
                            btn("RECHAZAR", 264, y + 3, 90, () -> NetClient.send("stTlReview", Map.of("id", id, "ok", false))).accent(RED);
                        }
                        continue;
                    }
                    btn(RAR_NAME[rar], 170, y + 3, 80, () -> NetClient.send("stDef", Map.of("id", id, "rar", (rar + 1) % 4))).accent(RAR[rar]);
                    addRenderableWidget(new NButton(254, y + 3, 100, 16, ClientEvents.vt(on ? "SALE: SÍ" : "SALE: NO"), b -> NetClient.send("stDef", Map.of("id", id, "on", !on)), on));
                    btn(delArm == id ? "¿SÍ?" : "BORRAR", 356, y + 3, 28, () -> { if (delArm == id) { NetClient.send("stDel", Map.of("id", id)); delArm = -1; } else delArm = id; rebuildWidgets(); }).accent(RED);   // twice: no accidents
                }
                pager(defs.size(), 8, 16, 296);
                JsonObject sel = catSel < 0 ? null : def(catSel);
                if (sel != null && NetClient.b(sel, "gone")) sel = null;
                if (sel != null) {   // the one chosen: on the right
                    int id = catSel, kd = Math.max(0, Math.min(3, NetClient.i(sel, "kind", 0))), srar = NetClient.i(sel, "rar", 0);
                    boolean mk = made(sel), on = NetClient.b(sel, "on");
                    String key = NetClient.s(sel, "key", ""), nm0 = NetClient.s(sel, "name", "");
                    EditBox nb = addRenderableWidget(new EditBox(font, 446, 66, 132, 14, Component.literal("nombre")));
                    nb.setMaxLength(24); nb.setValue(catName); nb.setResponder(v -> catName = v);
                    EditBox cb = addRenderableWidget(new EditBox(font, 446, 84, 132, 13, Component.literal("colección")));
                    cb.setMaxLength(16); cb.setValue(catColName); cb.setHint(Component.literal("colección (ej. KICK)")); cb.setResponder(v -> catColName = v);
                    btn("GUARDAR NOMBRE Y COLECCIÓN", 396, 116, 182, () -> NetClient.send("stDef", Map.of("id", id, "name", catName, "col", catColName)));
                    if (mk && NetClient.i(sel, "state", 0) == 1) {
                        btn("APROBAR", 396, 136, 90, () -> NetClient.send("stTlReview", Map.of("id", id, "ok", true))).accent(MADE);
                        btn("RECHAZAR", 488, 136, 90, () -> NetClient.send("stTlReview", Map.of("id", id, "ok", false))).accent(RED);
                    } else if (!mk) for (int k = 0; k < 4; k++) { int v = k; addRenderableWidget(new NButton(396 + k * 46, 136, 44, 16, ClientEvents.vt(TeeMaker.RAR_SHORT[k]), b -> NetClient.send("stDef", Map.of("id", id, "rar", v)), srar == k)).accent(RAR[k]); }
                    btn("DAME UNO", 396, 156, 58, () -> NetClient.send("stGive", Map.of("id", id)));
                    if (kd != 3) {   // (a shirt is made of many pieces: it is copied from a draft, not from its finished picture)
                        btn("DUPLICAR", 456, 156, 60, () -> { Maker.fresh(); Maker.open(Images.dir().resolve(key)); Maker.kind = kd; Maker.name = nm0.length() > 22 ? nm0 : nm0 + " 2"; Maker.shape = 0; Maker.border = 0; Maker.step = 2; tab = CREAR; rebuildWidgets(); });
                        if (!mk) btn("EDITAR", 518, 156, 60, () -> { Maker.fresh(); Maker.open(Images.dir().resolve(key)); Maker.kind = kd; Maker.name = nm0; Maker.shape = 0; Maker.border = 0; Maker.editing = id; Maker.step = 2; tab = CREAR; rebuildWidgets(); });
                    }
                    if (!mk) addRenderableWidget(new NButton(396, 258, 88, 16, ClientEvents.vt(on ? "SALE: SÍ" : "SALE: NO"), b -> NetClient.send("stDef", Map.of("id", id, "on", !on)), on));
                    btn(retArm == id ? "¿SEGURO?" : "RETIRAR", 490, 258, 88, () -> { if (retArm == id) { NetClient.send("stRetire", Map.of("id", id)); retArm = -1; catSel = -1; } else retArm = id; rebuildWidgets(); }).accent(RED);   // twice: no accidents
                    btn("◀ PRECIOS Y PROBABILIDAD", 396, 290, 182, () -> { catSel = -1; rebuildWidgets(); });
                    break;
                }
                int price = RoomScreen.priceOf(cfgKind);
                int[] steps = {-10, -1, 1, 10};
                for (int k = 0; k < 4; k++) { int d = steps[k]; btn((d > 0 ? "+" : "") + d, 468 + k * 29, 80, 27, () -> NetClient.send("stCfg", Map.of("k", cfgKind, "price", Math.max(0, price + d)))); }
                btn("PRECIO DE: " + KIND[cfgKind], 396, 62, 180, () -> { cfgKind = (cfgKind + 1) % 4; rebuildWidgets(); });
                String cur = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(RoomScreen.coinOf(cfgKind)).toString();
                int ci = Math.max(0, java.util.Arrays.asList(COINS).indexOf(cur));
                btn("SE PAGA CON: " + RoomScreen.coinOf(cfgKind).getDescription().getString().toUpperCase(), 396, 224, 180, () -> NetClient.send("stCfg", Map.of("k", cfgKind, "coin", COINS[(ci + 1) % COINS.length])));
                JsonArray odds = NetClient.arr(state, "odds");
                for (int r = 0; r < 4 && r < odds.size(); r++) for (int k = 0; k < 4; k++) { int d = steps[k], rr = r, v = odds.get(r).getAsInt(); btn((d > 0 ? "+" : "") + d, 468 + k * 29, 124 + r * 22, 27, () -> cfg("o" + rr, v + d)); }
            }
            case COMPRAS -> {
                JsonArray log = NetClient.arr(state, "log");
                for (int i = page * 10; i < Math.min(log.size(), page * 10 + 10); i++) {
                    JsonObject c = log.get(i).getAsJsonObject();
                    int n = NetClient.i(c, "n", 0);
                    boolean back = NetClient.b(c, "back");
                    btn(back ? "REEMBOLSADO" : "REEMBOLSAR", 490, 64 + (i - page * 10) * 22, 94, () -> NetClient.send("stRefund", Map.of("n", n))).active = !back;
                }
                pager(log.size(), 10, 16, 296);
            }
            default -> { }
        }
    }

    void cfg(String k, int v) { NetClient.send("stCfg", Map.of(k, Math.max(0, v))); }

    void pager(int n, int per, int x, int y) {
        if (n <= per) return;
        btn("◀", x, y, 20, () -> { page--; rebuildWidgets(); }).active = page > 0;
        btn("▶", x + 24, y, 20, () -> { page++; rebuildWidgets(); }).active = (page + 1) * per < n;
    }

    int inv9;   // (what the inventory held when the widgets were built: it changes when a sticker is used)
    @Override public void tick() {
        super.tick();
        int h = 0;
        if (minecraft.player != null && tab == PEGAR) for (int i = 0; i < 41; i++) h = h * 31 + ItemStack.hashItemAndComponents(inv(i));
        if (seen != stamp || h != inv9) { seen = stamp; inv9 = h; rebuildWidgets(); }
    }

    // ------------------------------------------------------------------ the 3D view

    /** Inspecting: the wheel comes closer. */
    static float izoom = 1;
    int vw() { return inspect || wide() ? 568 : VS; }
    int vh() { return inspect ? 236 : wide() ? 188 : VS; }
    boolean overView(double mx, double my) { return mx >= VX && mx < VX + vw() && my >= VY && my < VY + vh(); }

    /** Turned as the mouse left it: the thing's own space (or the notebook's cover's) to the screen's. */
    void pose(PoseStack ps) {
        ps.translate(VX + vw() / 2f, VY + vh() / 2f, 400);
        if (inspect) { ps.translate(panX, panY, 0); ps.scale(1.15f * izoom, 1.15f * izoom, 1.15f * izoom); }
        else if (wide()) { StickerFx.Surf wf = target >= 0 ? surf(inv(target)) : null; float k = target >= 0 && (wf == null || wf.flat()) ? 1.35f : 1.1f; ps.scale(k, k, k); }   // (a tool is thin: it can come closer than a block)
        if (target == PANTS) { ps.scale(230, 230, -230); ps.mulPose(Axis.XP.rotation(-pitch)); ps.mulPose(Axis.YP.rotation(yaw)); ps.translate(0, -6f / 16, 0); return; }   // the trousers on their own
        if (target == TEE) { ps.scale(230, 230, -230); ps.mulPose(Axis.XP.rotation(-pitch)); ps.mulPose(Axis.YP.rotation(yaw)); ps.translate(0, -6f / 16, 0); return; }   // the shirt on its own
        if (target >= 0 && ThingView.is(inv(target))) { ItemStack t = inv(target); float k = ThingView.scale(t); ps.scale(k, k, -k); ps.mulPose(Axis.XP.rotation(-pitch)); ps.mulPose(Axis.YP.rotation(yaw)); ThingView.frame(ps, t); return; }   // armour as worn, a boat as a boat
        if (target == BAG) { ps.scale(215, 215, -215); ps.mulPose(Axis.XP.rotation(-pitch)); ps.mulPose(Axis.YP.rotation(yaw)); ps.translate(0, -6f / 16, -3.5f / 16); return; }
        if (target == NB) ps.scale(175, 175, -175); else { StickerFx.Surf sf = surf(inv(target)); float s = target == WT && wDbl ? 68 : sf == null || sf.flat() ? 150 : sf == StickerFx.SHIELD ? 95 : 105; ps.scale(s, -s, s); }
        ps.mulPose(Axis.XP.rotation(target == NB ? -pitch : pitch));
        ps.mulPose(Axis.YP.rotation(yaw));
        if (target == NB) ps.translate(0, 3.2f / 16, 0);
        else if (surf(inv(target)) == StickerFx.SHIELD) ps.translate(0.5f, 0.5f, 0.5f);   // (a shield is drawn round the corner of its own space, not its middle)
    }

    /** Where the mouse is on the thing: {face, u, v}, or null. On the notebook only the cover takes stickers. */
    float[] hit(double mx, double my) {
        if (target == -1 || !overView(mx, my) || !fits()) return null;
        PoseStack ps = new PoseStack();
        pose(ps);
        if (target == PANTS) {   // a sticker or a charm anywhere on the legs: front, back, outside
            Matrix4f inv = new Matrix4f(ps.last().pose()).invert();
            float[] h = StickerFx.pick(inv.transformPosition(new Vector3f((float) mx, (float) my, 5000)), inv.transformDirection(new Vector3f(0, 0, -1)), Uniform.PANTS3);
            if (h != null && kind() != 2) StickerFx.fit(Uniform.PANTS3, h, rot);
            return h;
        }
        if (target == TEE) {   // a patch anywhere on the shirt: front, back, either sleeve
            Matrix4f inv = new Matrix4f(ps.last().pose()).invert();
            float[] h = StickerFx.pick(inv.transformPosition(new Vector3f((float) mx, (float) my, 5000)), inv.transformDirection(new Vector3f(0, 0, -1)), Uniform.TEE3);
            if (h != null) {   // it has to fit on that face whole: never half in the air off a sleeve's edge
                int f = (int) h[0];
                float reach = (float) (Math.abs(Math.cos(Math.toRadians(rot))) + Math.abs(Math.sin(Math.toRadians(rot)))) / 2;
                float mu = Uniform.TEE3.su(f) * nbSize * reach, mv = Uniform.TEE3.sv(f) * nbSize * reach;
                if (mu > 0.5f || mv > 0.5f) return null;
                h[1] = Math.max(mu, Math.min(1 - mu, h[1])); h[2] = Math.max(mv, Math.min(1 - mv, h[2]));
            }
            return h;
        }
        if (target >= 0 && ThingView.is(inv(target))) {
            ItemStack t = inv(target);
            Matrix4f inv = new Matrix4f(ps.last().pose()).invert();
            StickerFx.Surf sf = ThingView.surf(t);
            float[] h = StickerFx.pick(inv.transformPosition(new Vector3f((float) mx, (float) my, 5000)), inv.transformDirection(new Vector3f(0, 0, -1)), sf);
            if (h != null) StickerFx.fit(sf, h, rot);
            return ThingView.kept(t, h);
        }
        if (target == BAG) {
            Matrix4f inv = new Matrix4f(ps.last().pose()).invert();
            float[] h = StickerFx.pick(inv.transformPosition(new Vector3f((float) mx, (float) my, 5000)), inv.transformDirection(new Vector3f(0, 0, -1)), Backpack.surf(false));
            if (h != null && kind() == 1) StickerFx.fit(Backpack.surf(h[0] >= 2), h, rot);   // patches all round it: back and sides (smaller there)   // a patch stays on; a charm hangs from wherever
            return h;
        }
        if (target == WT && wDbl) {   // the double chest, whole
            ps.translate(-1, -0.5f, -0.5f); ps.translate(1 / 16f, 0, 1 / 16f);
            Matrix4f iv = new Matrix4f(ps.last().pose()).invert();
            float[] h = StickerFx.pick(iv.transformPosition(new Vector3f((float) mx, (float) my, 5000)), iv.transformDirection(new Vector3f(0, 0, -1)), StickerFx.DCHEST);
            return h;   // (no fit: it folds round the edges, as on a block)
        }
        if (target == NB) { ps.translate(0, -0.35f / 16, -3.5f / 16); ps.mulPose(Axis.XP.rotation(Laptop.LID_TILT)); } else { ps.translate(-0.5f, -0.5f, -0.5f); if (StickerFx.chest(inv(target))) StickerFx.chestBox(ps); }
        Matrix4f inv = new Matrix4f(ps.last().pose()).invert();
        Vector3f o = inv.transformPosition(new Vector3f((float) mx, (float) my, 5000)), d = inv.transformDirection(new Vector3f(0, 0, -1));
        if (target != NB) {
            StickerFx.Surf sf = takes(inv(target)) ? surf(inv(target)) : null;
            float[] h = sf == null ? null : StickerFx.pick(o, d, sf);
            if (h != null) StickerFx.fit(sf, h, rot);
            return h;
        }
        return StickerFx.pick(o, d, Laptop.LID);   // the cover or the screen, whichever is in front; up to its corners (what hangs over is cut at the edge)
    }

    /** The two ways out of an opening: back to the shop, or to the inventory where it went. */
    static final int[][] OUT = {{112, 306, 120, 20}, {240, 306, 120, 20}, {368, 306, 120, 20}};
    /** How long the capsule shakes and cracks before the cards run. */
    static final int INTRO = 1500;

    void leave(int to) {
        wonAt = 0;
        RoomScreen.tab = to; RoomScreen.warm = true;
        NetClient.send("roomPc", java.util.Map.of("quiet", 1));
    }

    @Override
    boolean down(double mx, double my, int b) {
        if (tab == CREAR && !Maker.tee() && Maker.step >= 2 && b == 0 && Maker.overTry(mx, my) && Maker.moveTo(mx, my)) { Maker.held = true; return true; }
        if (tab == CATALOGO && b == 0 && mx >= 14 && mx < 168 && my >= 90 && my < 90 + 8 * 24) {
            List<JsonObject> defs = catDefs();
            int i = page * 8 + (int) ((my - 90) / 24);
            if (i < defs.size()) { click(); catPick(NetClient.i(defs.get(i), "id", 0)); return true; }
        }
        if (tab == TALLER && b == 0 && hasTaller() && mx >= 16 && mx < 382 && my >= 82 && my < 82 + 7 * 30) {
            List<JsonObject> mine = myDefs();
            int i = page * 7 + (int) ((my - 82) / 30);
            if (i < mine.size()) { click(); tlSel = NetClient.i(mine.get(i), "id", 0); tlN = 1; delArm = -1; rebuildWidgets(); return true; }
        }
        if (tab == HUB && wonAt <= 0 && b == 0) { int h = hubAt(mx, my); if (h >= 0) { click(); hubGo(HUB_GO[h]); return true; } }
        if (wonAt > 0) {   // while it opens, only its two buttons
            if (Util.getMillis() - wonAt > 5000 + INTRO) for (int i = 0; i < 3; i++) if (mx >= OUT[i][0] && mx < OUT[i][0] + OUT[i][2] && my >= OUT[i][1] && my < OUT[i][1] + OUT[i][3]) {
                click();
                if (i == 1 && wonCap > 0) { NetClient.send("capBuy", Map.of("id", wonCap)); return true; }   // another of the same
                if (i == 1) { int slot = capsuleSlot(); if (slot >= 0) NetClient.send("stOpenCap", Map.of("slot", slot)); else leave(RoomScreen.TIENDA); }   // another one, or to the shop for one
                else leave(i == 0 ? RoomScreen.TIENDA : RoomScreen.INVENTARIO);
            }
            return true;
        }
        if (tab == PEGAR && inspect && overView(mx, my) && Util.getMillis() - lastDown < 300) { tyaw = 0.5f; tpitch = 0.3f; tzoom = 1; tpanX = tpanY = 0; vyaw = 0; }   // double click: back to the middle
        lastDown = Util.getMillis();
        downX = mx; downY = my; moved = false;
        if (tab == OPINV && owner()) {   // one, or a stack
            List<net.minecraft.world.item.Item> l = opItems();
            for (int k = 0; k < 120 && page * 120 + k < l.size(); k++) if (in(opRect(k), mx, my)) {
                var it = l.get(page * 120 + k);
                click();
                NetClient.send("opGive", Map.of("id", net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).toString(), "n", b == 1 ? it.getDefaultMaxStackSize() : 1));
                return true;
            }
        }
        if (tab == EXPO && expoSel < 0) {   // the admin's showcase: pick one to see it up close
            int n = onDefs().size();
            for (int i = 0; i < 5; i++) { int[] rr = hubRect(i); int id = page * 5 + i; if (id < n && mx >= rr[0] && mx < rr[0] + rr[2] && my >= rr[1] && my < rr[1] + rr[3]) { expoSel = id; click(); NetClient.send("stGive", Map.of("id", NetClient.i(onDefs().get(id), "id", 0))); rebuildWidgets(); return true;   /* the admin takes one: into the inventory */ } }
        }
        if (tab == ITEMS && b == 0 && pickFor != null) {   // DISEÑOS, choosing: one of yours goes in the slot
            int n = 0;
            for (Object[] o : chooser()) if (in(pRect(n++), mx, my)) {
                Object[] h = (Object[]) o[2];
                click();
                NetClient.send("stDesign", h == null ? Map.of("slot", o[1]) : Map.of("x", h[0], "y", h[1], "z", h[2], "cs", h[3]));
                doneName = ((ItemStack) o[0]).getHoverName().getString().toUpperCase(java.util.Locale.ROOT); doneAt = Util.getMillis();
                pickFor = null; rebuildWidgets(); return true;
            }
            var it = pickFor;
            if (in(VACIAR, mx, my) && designs().stream().anyMatch(d -> d.is(it))) { click(); NetClient.send("stDesignDel", Map.of("id", id(it))); pickFor = null; rebuildWidgets(); return true; }
            if (in(CERRAR, mx, my)) { click(); pickFor = null; rebuildWidgets(); return true; }
            if (!(mx >= 130 && mx < 460 && my >= 96 && my < 250)) { pickFor = null; rebuildWidgets(); return true; }   // outside: closed
        }
        else if (tab == ITEMS && b == 0) {   // DISEÑOS: a skin picked up, or a slot, to fill (or change)
            List<Object[]> sk = skins();
            for (int i = 0; i < sk.size(); i++) if (in(kRect(i), mx, my)) { drag = sk.get(i); Ui.soft(); return true; }
            for (int k = 0; k < GROUPS.length; k++) for (int n = 1; n < GROUPS[k].length; n++) if (in(sRect(k, n - 1), mx, my)) { click(); pickFor = (net.minecraft.world.item.Item) GROUPS[k][n]; rebuildWidgets(); return true; }
        }
        if (tab == PEGAR && inspect && b == 1 && overView(mx, my)) return true;   // (the right button moves it: taken here, so the drag is ours)
        if (tab == PEGAR && b == 0) {
            int n = 0;
            for (int i : inspect ? new int[0] : shown()) {   // the ones you carry that go on this
                int[] q = stRect(n);
                if ((!wide() || n < 8) && in(q, mx, my)) { from = i; pend = null; click(); rebuildWidgets(); return true; }
                n++;
            }
            for (int i = 0; i < 36 && !inspect && (!wide() || target == -1); i++) {   // what to stick it on
                int slot = i < 27 ? i + 9 : i - 27; int[] iq = invRect(i); int x = iq[0], y = iq[1];
                if (in(iq, mx, my) && (hubPick == 0 || hubPick == 1) && usable(inv(slot))) { from = slot; pend = null; click(); rebuildWidgets(); return true; }   // the bag or the notebook: a sticker to put on it
                if (in(iq, mx, my) && hubPick != 0 && hubPick != 1 && shows(inv(slot))) { target = slot; pend = null; yaw = 0.5f; pitch = 0.35f; click(); rebuildWidgets(); return true; }
            }
            if (overView(mx, my) && !(wide() && target == -1)) return true;   // (choosing what to work on: nothing to turn there, and it took the clicks on the chests below, 0.72.2)
        }
        if (tab == CREAR && Maker.tee() && TeeMaker.over(mx, my)) { TeeMaker.down(mx, my); rebuildWidgets(); return true; }
        if (tab == CREAR && !Maker.tee() && Maker.step == 2 && Maker.over(mx, my) && Maker.src != null) { Maker.touch(mx, my, b); return true; }
        return super.down(mx, my, b);
    }

    @Override
    boolean up(double mx, double my, int b) {
        if (drag != null) {   // DISEÑOS: let go on its slot, it is that kind's look from now on; anywhere else, nothing
            ItemStack st = (ItemStack) drag[0];
            int[] so = slotOf(st.getItem()), s = sRect(so[0], so[1]);
            if (tab == ITEMS && mx >= s[0] - 6 && mx < s[0] + 26 && my >= s[1] - 6 && my < s[1] + 26) {
                Object[] h = (Object[]) drag[2];
                NetClient.send("stDesign", h == null ? Map.of("slot", drag[1]) : Map.of("x", h[0], "y", h[1], "z", h[2], "cs", h[3]));
                doneName = st.getHoverName().getString().toUpperCase(java.util.Locale.ROOT); doneAt = Util.getMillis();
                click();
            }
            drag = null;
            return true;
        }
        Maker.held = false;
        if (tab == CREAR && Maker.tee()) { boolean r = super.up(mx, my, b); TeeMaker.commit(); rebuildWidgets(); return r; }   // one finished change: one step back
        if (tab == PEGAR && b == 0 && !moved && !inspect && overView(mx, my)) {   // a click, not a turn: it goes there
            float[] h = hit(mx, my);
            if (h != null && from >= 0 && !sticker(from).isEmpty()) { pend = h; click(); rebuildWidgets(); }   // set down there: PEGAR sticks it, another click moves it
            return true;
        }
        return super.up(mx, my, b);
    }

    @Override
    boolean dragged(double mx, double my, int b, double dx, double dy) {
        if (tab == CREAR && !Maker.tee() && Maker.step >= 2 && Maker.held) { Maker.moveTo(mx, my); return true; }
        if (tab == CAPS && cEdit != null && !cImg.isEmpty() && overCard(downX, downY)) {   // the picture behind the capsule, moved by hand
            cBg[0] = Math.max(-1000, Math.min(1000, cBg[0] + (int) Math.round(dx / (RoomScreen.CW - 2) * 1000)));
            cBg[1] = Math.max(-1000, Math.min(1000, cBg[1] + (int) Math.round(dy / (RoomScreen.CH - 2) * 1000)));
            return true;
        }
        if (tab == PEGAR && overView(downX, downY)) {
            if (Math.abs(mx - downX) + Math.abs(my - downY) > 3) moved = true;
            dragAt = Util.getMillis();
            if (moved && inspect && b == 1) { tpanX = Math.max(-200, Math.min(200, tpanX + (float) dx)); tpanY = Math.max(-100, Math.min(100, tpanY + (float) dy)); }   // right button: move it
            else if (moved) {   // it follows the hand: the backpack, the notebook and the clothes are drawn mirrored, so their turn goes the other way; a slanted drag turns mostly the way it leans
                float sx = target == BAG || target == NB || target == TEE || target == PANTS ? -1 : 1, ax = Math.abs((float) dx), ay = Math.abs((float) dy);
                float kx = ay > ax * 1.5f ? 0.25f : 1, ky = ax > ay * 1.5f ? 0.25f : 1;
                tyaw += sx * (float) dx * 0.014f * kx; vyaw = sx * (float) dx * 0.014f * 0.6f * kx;
                tpitch = Math.max(-1.25f, Math.min(1.25f, tpitch + sx * (float) dy * 0.012f * ky));   // (up and down too: as if held, the front goes the way the hand goes)
            }
            return true;
        }
        if (tab == CREAR && Maker.tee()) { if (TeeMaker.over(downX, downY)) { TeeMaker.drag(dx, dy); return true; } return super.dragged(mx, my, b, dx, dy); }
        if (tab == CREAR && Maker.step == 2 && Maker.over(mx, my) && Maker.src != null) {
            if (b == 1) { float k = Math.min(Maker.sw, Maker.sh) / Maker.zoom / 200f; Maker.ox -= (float) dx * k; Maker.oy -= (float) dy * k; Maker.dirtyBase = true; } else if (Maker.brush != 5) Maker.touch(mx, my, b);
            return true;
        }
        return super.dragged(mx, my, b, dx, dy);
    }

    @Override
    boolean wheeled(double mx, double my, double sx, double sy) {
        if (tab == CAPS && cEdit != null && !cImg.isEmpty() && overCard(mx, my)) { cBg[2] = Math.max(1000, Math.min(4000, cBg[2] + (int) Math.round(sy * 100))); return true; }
        if (tab == CREAR && Maker.tee()) { TeeMaker.wheel(sy); TeeMaker.commit(); rebuildWidgets(); return true; }
        if (tab == CREAR && Maker.step == 2 && Maker.over(mx, my)) { Maker.zoom = Math.max(0.3f, Math.min(8, Maker.zoom * (sy > 0 ? 1.1f : 1 / 1.1f))); Maker.dirtyBase = true; return true; }
        if (tab == PEGAR && inspect) { tzoom = Math.max(0.6f, Math.min(4f, tzoom * (sy > 0 ? 1.15f : 1 / 1.15f))); return true; }
        if (tab == PEGAR && overList(mx, my) && carried().length > 8) { stAt += sy > 0 ? -1 : 1; return true; }   // more than eight: the wheel over the list goes through them
        if (tab == PEGAR && org.lwjgl.glfw.GLFW.glfwGetMouseButton(minecraft.getWindow().getWindow(), org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT) == org.lwjgl.glfw.GLFW.GLFW_PRESS) {   // right button held: the wheel makes it bigger or smaller
            float top = target == NB || target == BAG || target == TEE || target == PANTS ? 1f : 1.5f;
            nbSize = Math.max(0.3f, Math.min(top, Math.round((nbSize + (sy > 0 ? 0.1f : -0.1f)) * 10) / 10f)); return true; }
        if (tab == PEGAR) { rot = (rot + (sy > 0 ? 15 : -15)) % 360; return true; }   // the wheel turns it
        return super.wheeled(mx, my, sx, sy);
    }

    @Override public void onFilesDrop(List<java.nio.file.Path> files) {
        if (tab == CAPS && cEdit != null && owner() && !files.isEmpty()) {   // the capsule's picture: to the server, so everyone sees it in the shop
            try { cImg = Images.importFile(files.get(0)); Images.upload(cImg); cBg = new int[]{0, 0, 1000, cBg[3]}; rebuildWidgets(); }
            catch (Exception ex) { said = ex.getMessage() == null ? "No se pudo abrir la imagen." : ex.getMessage(); saidOk = false; saidAt = Util.getMillis(); }
            return;
        }
        if (op() && !files.isEmpty()) { tab = CREAR; if (Maker.kind == 3) TeeMaker.add(files.get(0)); else Maker.open(files.get(0)); Maker.step = 2; rebuildWidgets(); } }

    static void thumb(GuiGraphics g, String key, int x, int y, int s) {
        var tee = StickerFx.tee(key);
        if (tee != null && StickerFx.TEE_DARK.contains(key)) {   // a dark shirt on the dark page: a soft light behind it, so its outline shows
            var gl = g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.gui());
            var m = g.pose().last().pose();
            float c = s / 2f, r = s * 0.6f;
            for (int k = 0; k < 20; k++) {
                double a0 = k * Math.PI / 10, a1 = (k + 1) * Math.PI / 10;
                gl.addVertex(m, x + c, y + c, 0).setColor(0x78FFFFFF); gl.addVertex(m, x + c, y + c, 0).setColor(0x78FFFFFF);
                gl.addVertex(m, x + c + r * (float) Math.cos(a0), y + c + r * (float) Math.sin(a0), 0).setColor(0x00FFFFFF);
                gl.addVertex(m, x + c + r * (float) Math.cos(a1), y + c + r * (float) Math.sin(a1), 0).setColor(0x00FFFFFF);
            }
            g.flush();
        }
        if (tee != null) { int n = StickerFx.TEE_SIZE.get(key); com.mojang.blaze3d.systems.RenderSystem.enableBlend(); g.blit(tee, x, y, s, s, 0, 0, n, n, n, n); return; }   // a shirt: as a shirt, from the front
        StickerFx.type(key);   // (smoothed here too)
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        Images.draw(g, key, s, s, 0, 1, 1, 1);
        g.pose().popPose();
    }

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float a = easeOut((now - openedAt) / 300f);
        g.fill(0, 0, VW, VH, 0xFF070707);
        header(g, 1);
        g.fill(16, 56, VW - 16, 57, alpha(LINE, a));
        if (opTabX > 0) { g.fill(opTabX - 22, 43, opTabX - 4, 53, RED); label(g, "OP", opTabX - 19, 44, 1f, INK); }   // from here on: only the admin sees these
        switch (tab) {
            case PEGAR -> stick(g, mx, my, a);
            case CAPSULA -> capsule(g, a, now);
            case CREAR -> { if (Maker.tee()) TeeMaker.draw(g, this, a); else Maker.draw(g, this, a); }
            case CATALOGO -> catalog(g, a);
            case TALLER -> taller(g, mx, my, a);
            case COMPRAS -> purchases(g, a);
            case ITEMS -> items(g, a, mx, my);
            case PINTURAS -> paintings(g, a);
            case OPINV -> opInv(g, a, mx, my);
            case CAPS -> capsEditor(g, a, now);
            case HUB -> hub(g, a, mx, my);
            case EXPO -> expo(g, a, now, mx, my);
            default -> { }
        }
        if (now - saidAt < 7000 && !said.isEmpty()) {   // what the server answered
            int w = minecraft.font.width(ClientEvents.mono(said)) + 16;
            g.pose().pushPose(); g.pose().translate(0, 0, 450);
            g.fill(16, 308, 16 + w, 326, saidOk ? TEXT : RED); body(g, said, 24, 313, INK);
            g.pose().popPose();
        }
        if (wonAt > 0) reveal(g, now, mx, my);
    }

    long spunAt;

    /** INSPECCIONAR: what the thing is, who made it, what state it is in; it turns slowly until you take it with the mouse. */
    void looking(GuiGraphics g, float a) {
        long now = Util.getMillis();
        spunAt = now;
        String name, sub = "";
        java.util.List<String> lines = new ArrayList<>();
        if (target < 0) { name = target == NB ? "TU NOTEBOOK" : target == TEE ? "TU REMERA" : target == PANTS ? "TU PANTALÓN" : "TU MOCHILA"; sub = "PROPIEDAD DE " + minecraft.player.getGameProfile().getName().toUpperCase(); }
        else {
            ItemStack st = inv(target);
            name = st.getHoverName().getString().toUpperCase();
            String ow = data(st).getString("network_owner");
            if (!ow.isEmpty()) sub = "CRAFTEADO POR " + ow.toUpperCase();
            if (st.getItem() instanceof net.minecraft.world.item.ArmorItem ar) lines.add("armadura +" + ar.getDefense());
            if (st.isEnchanted()) lines.add("encantado");
        }
        int tn = target >= 0 ? tint(inv(target)) : 0;
        float sc = width(name, 1.8f) > 350 ? 350f / width(name, 1f) : 1.8f;
        g.pose().pushPose();
        g.pose().translate(0, 0, 600);
        label(g, name, 24, 68, sc, alpha(tn != 0 ? 0xFF000000 | tn : TEXT, a));
        if (!sub.isEmpty()) label(g, sub, 24, 90, 1f, alpha(BONE, a));
        for (int i = 0; i < lines.size(); i++) body(g, lines.get(i), 24, 106 + i * 12, alpha(SOFT, a));
        Object[][] on = target == -1 ? new Object[0][] : stuck();
        for (int i = 0; i < on.length; i++) {   // what it carries, down its right side
            JsonObject f = def((Integer) on[i][4]);
            int y = 68 + i * 22;
            thumb(g, (String) on[i][0], 558, y, 18);
            String n = f == null ? "" : NetClient.s(f, "name", "");
            label(g, n, 552 - width(n, 1f), y + 5, 1f, alpha(f == null ? TEXT : tint(f), a));
        }
        g.pose().popPose();
    }

    void stick(GuiGraphics g, int mx, int my, float a) {
        ease();
        boolean w = wide();
        if (w && target == -1) { things(g, mx, my, a); return; }   // first: what to work on, alone on the page
        if (inspect) {   // a little stage: light from above, its shadow on the floor
            g.fillGradient(VX, VY, VX + vw(), VY + vh(), 0xFF17171B, 0xFF060607);
            RoomScreen.halo(g, VX + vw() / 2f + panX, VY + vh() / 2f + panY - 10, 150 * izoom, 0x22FFFFFF, 0.8f);
            RoomScreen.halo(g, VX + vw() / 2f + panX, VY + vh() - 26, 90 * izoom, 0x90000000, 0.22f);
        } else g.fill(VX, VY, VX + vw(), VY + vh(), 0xFF0C0C0C);
        g.renderOutline(VX - 1, VY - 1, vw() + 2, vh() + 2, alpha(LINE, a));
        CompoundTag sk = sticker(from);
        if (target == -1) { body(g, "Elegí a la derecha qué", VX + 34, VY + 88, alpha(MUTED, a)); body(g, "querés personalizar.", VX + 40, VY + 100, alpha(MUTED, a)); }
        else {
            float[] h = sk.isEmpty() ? null : pend != null ? pend : hit(mx, my);
            Object[][] on = stuck();
            ItemStack st = inv(target);
            StickerFx.ghostOn = null;
            Object[][] nb = on;
            if (h != null && target < 0) { nb = java.util.Arrays.copyOf(on, on.length + 1); nb[on.length] = new Object[]{sk.getString("k"), h[1], h[2], rot, sk.getInt("i"), (int) h[0] + (target == TEE ? 10 : 0), kind(), target == NB || target == BAG || target == TEE || target == PANTS ? nbSize : 1f}; }
            if (from >= 0 && !fits()) body(g, target == BAG ? "En la mochila van parches y colgantes." : kind() == 2 ? "Los colgantes van en la mochila o en un cubo." : "Este va en la mochila.", VX + 6, VY + 6, alpha(RED, a));
            if (h != null && target >= 0) { StickerFx.ghostOn = st; StickerFx.ghost = new Object[]{sk.getString("k"), (int) h[0], h[1], h[2], rot}; }
            g.flush();
            scissor(g, VX, VY, VX + vw(), VY + vh());
            PoseStack ps = g.pose();
            ps.pushPose();
            pose(ps);
            CompoundTag tee = target >= 0 ? sticker(target) : new CompoundTag();
            Images.Img ti = tee.getInt("t") == 3 ? Images.get(tee.getString("k")) : null;
            if (target == PANTS) { com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory(); Uniform.showLegs(ps, g.bufferSource(), nb); g.flush(); com.mojang.blaze3d.platform.Lighting.setupFor3DItems(); }
            else if (target == TEE) {   // the one you wear, on its own and turning with the mouse: the patch goes where you click
                Object[][] all = teeItem != null ? new Object[][]{{data(teeItem).getCompound(Stickers.STICKER).getString("k")}} : placed(NetClient.arr(state, "shirt"));   // (a shirt thing looked at: that one)
                if (all.length == 0) body(g, "Primero ponete una remera (INVENTARIO).", VX + 20, VY + 90, alpha(MUTED, a));
                if (all.length > 0) { com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory(); Uniform.show3d(ps, g.bufferSource(), (String) all[0][0], nb); g.flush(); com.mojang.blaze3d.platform.Lighting.setupFor3DItems(); }
            } else
            if (ti != null) {   // a shirt is looked at on you
                ps.popPose(); ps.pushPose();
                Uniform.preview = Images.texture(ti, 0, 0, 1, 1); Uniform.previewInfo = Uniform.info(ti);
                try { net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g, VX + vw() / 2f, VY + vh() - 16, 95, new Vector3f(), new org.joml.Quaternionf().rotateZ(3.14159f).rotateY(yaw), null, minecraft.player); }
                finally { Uniform.preview = null; }
            } else
            if (target == WT) ChestSkin.preview = ChestSkin.lookAt(wpos);   // the chest as it is now, with its colour and skin (live)
            if (target == WT && wDbl) dchest(ps, g, h);
            else if (target == NB) Laptop.show(ps, g.bufferSource(), 0xF000F0, nb);
            else if (target == BAG) Backpack.show(ps, g.bufferSource(), 0xF000F0, nb);
            else if (target >= 0 && ThingView.is(st)) { com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory(); ThingView.show(ps, g.bufferSource(), st, ThingView.with(st, StickerFx.ghostOn == st ? StickerFx.ghost : null, nbSize), 0xF000F0); g.flush(); com.mojang.blaze3d.platform.Lighting.setupFor3DItems(); }
            else minecraft.getItemRenderer().renderStatic(st, st.is(Items.TRIDENT) ? ItemDisplayContext.GUI : ItemDisplayContext.NONE, 0xF000F0, OverlayTexture.NO_OVERLAY, ps, g.bufferSource(), minecraft.level, 0);
            ChestSkin.preview = null;
            g.flush();
            ps.popPose();
            unscissor(g);
            StickerFx.ghostOn = null;
            if (!inspect && (target < 0 || takes(st))) {   // what it carries, as squares: the stuck ones, the one set down (red), the free ones
                int mxn = max(), over = -1;
                for (int i = 0; i < Math.max(mxn, on.length); i++) {
                    int[] q = slotRect(i);
                    boolean wait = i == on.length && pend != null && !sk.isEmpty();
                    g.fill(q[0], q[1], q[0] + q[2], q[1] + q[3], wait ? 0xFF28080E : 0xFF0C0C0C);
                    g.renderOutline(q[0], q[1], q[2], q[3], alpha(wait ? RED : LINE, a));
                    if (i < on.length) {
                        JsonObject f = def((Integer) on[i][4]);
                        thumb(g, (String) on[i][0], q[0] + 4, q[1] + 3, 20);
                        g.fill(q[0], q[1] + q[3] - 2, q[0] + q[2], q[1] + q[3], alpha(tint(f), a));
                        if (mx >= q[0] && mx < q[0] + q[2] && my >= q[1] && my < q[1] + q[3]) over = i;
                    } else if (wait) thumb(g, sk.getString("k"), q[0] + 4, q[1] + 4, 20);
                    else label(g, "+", q[0] + 11, q[1] + 10, 1f, alpha(MUTED, a));
                }
                JsonObject of = over < 0 ? null : def((Integer) on[over][4]);
                label(g, "PEGADOS  " + on.length + "/" + mxn, w ? 300 : 226, w ? 254 : 178, 1f, alpha(TEXT, a));
                if (over >= 0) { String nm = of == null ? "STICKER" : NetClient.s(of, "name", ""); label(g, nm, (w ? 455 : 380) - width(nm, 1f), w ? 254 : 178, 1f, alpha(of == null ? TEXT : tint(of), a)); }   // (its name: the one under the mouse)
                if (w) { if (fits() || from < 0) body(g, sk.isEmpty() ? (shown().length == 0 ? "" : "Elegí un sticker de abajo.") : on.length >= mxn ? "Ya tiene todos los que lleva: despegá uno." : pend == null ? "Tocá el objeto donde va." : "Otro click lo mueve · la rueda lo gira · PEGAR lo confirma.", VX + 8, VY + 8, alpha(SOFT, a)); }
                else if (!sk.isEmpty() && pend == null && on.length < mxn) small(g, "Tocá el objeto donde va.", 226, slotRect(Math.max(4, mxn - 1))[1] + 40, alpha(SOFT, a));
            }
            if ((target == NB || target == BAG || target == TEE || target == PANTS) && !inspect) label(g, "TAMAÑO  " + Math.round(nbSize * 100) + "%", 226, 162, 1f, alpha(TEXT, a));
            if (target == NB && !inspect) {
                // (0.73: three even rows, the same squares, everything on one left edge)
                label(g, "COLOR", VX, VY + VS + 8, 0.9f, alpha(MUTED, a));
                label(g, "CARCASA", VX, VY + VS + 26, 0.9f, alpha(MUTED, a));
                int[] sty = StickerFx.nbStyle(minecraft.player.getUUID());
                String kn = NbStyle.KEYS[Math.max(0, Math.min(NbStyle.KEYS.length - 1, sty[1]))];
                label(g, "EFECTO", VX, VY + VS + 44, 0.9f, alpha(MUTED, a));
                { var kl = NetClient.arr(state, "keyst"); int at = 0; for (int k = 0; k < kl.size(); k++) if (kl.get(k).getAsInt() == sty[1]) at = k;
                  if (kl.size() > 1) { String of = (at + 1) + " de " + kl.size(); label(g, of, VX + 60 + 8 * 17 + 6, VY + VS + 45, 0.8f, alpha(MUTED, a)); } }
                label(g, kn, VX + 60 + (7 * 17 + 14) / 2 - width(kn, 1f) / 2, VY + VS + 44, 1f, alpha(RAR[NbStyle.KEYS_RAR[Math.max(0, Math.min(NbStyle.KEYS.length - 1, sty[1]))]], a));
                if (NetClient.arr(state, "keyst").size() <= 1 && NetClient.arr(state, "shells").size() <= 1) body(g, "Más carcasas y teclados: en las cápsulas de la TIENDA.", 104, 324, alpha(MUTED, a));   // (beside VOLVER, clear of it)
            }
        }
        if (inspect) { looking(g, a); body(g, "Arrastrá: girar · Botón derecho: mover · Rueda: zoom · Doble click: centrar", 104, 300, alpha(SOFT, a)); return; }
        body(g, "Arrastrá: girar · Rueda: girar " + Math.round(rot) + "° · Click der. + rueda: tamaño " + Math.round(nbSize * 100) + "% · Click: ubicarlo", target == NB ? 226 : 104, target == NB ? 298 : 300, alpha(SOFT, a));
        body(g, "Despegado: un sticker se pierde; un parche o un colgante vuelve.", target == NB ? 226 : 104, target == NB ? 286 : 312, alpha(MUTED, a));
        label(g, w ? (cube() ? "TUS STICKERS Y COLGANTES" : "TUS STICKERS") : target == BAG ? "PARCHES Y COLGANTES" : target == TEE ? "PARCHES PARA LA REMERA" : target == PANTS ? "PARCHES PARA EL PANTALÓN" : cube() ? "STICKERS Y COLGANTES" : "STICKERS PARA PEGAR", w ? 16 : 226, w ? 254 : 64, 1f, alpha(TEXT, a));
        int n = 0, cn = carried().length;
        if (cn > 8) { String pg = (stAt + 1) + "–" + (stAt + 8) + " de " + cn + " · rueda"; small(g, pg, (w ? 290 : 382) - Math.round(width(pg, 0.8f)), w ? 255 : 65, alpha(SOFT, a)); }
        for (int i : shown()) {
            CompoundTag c = sticker(i);
            JsonObject f = def(c.getInt("i"));
            int[] q = stRect(n); int x = q[0], y = q[1], z = q[2];
            if (w && n >= 8) break;   // (the row takes eight)
            g.fill(x, y, x + z, y + z, 0xFF0C0C0C);
            thumb(g, c.getString("k"), x + 4, y + 2, z - 8);
            g.fill(x, y + z - 2, x + z, y + z, alpha(tint(f), a));
            g.renderOutline(x, y, z, z, alpha(i == from ? TEXT : LINE, a));
            if (w) { if (inv(i).getCount() > 1) label(g, "×" + inv(i).getCount(), x + 2, y + 2, 0.8f, TEXT); n++; continue; }   // (in the row: no tag, its picture says it)
            if (inv(i).getCount() > 1) label(g, "×" + inv(i).getCount(), x + 2, y + 2, 0.8f, TEXT);
            String kn = KIND_TAG[Math.max(0, Math.min(2, c.getInt("t")))];   // which kind it is: they come grouped, and each says so
            g.fill(x + 1, y + 26, x + 35, y + 34, 0xD0000000);
            label(g, kn, x + (36 - width(kn, 0.6f)) / 2, y + 27, 0.6f, alpha(tint(f), a));   // the colour of its rarity, not of your notebook
            n++;
        }
        if (n == 0 && w) body(g, "No llevás ninguno: se compran en la TIENDA.", 16, 276, alpha(MUTED, a));
        else if (n == 0) { body(g, "No llevás ninguno.", 226, 82, alpha(MUTED, a)); body(g, "Se compran en la", 226, 94, alpha(MUTED, a)); body(g, "TIENDA.", 226, 106, alpha(MUTED, a)); }
        if (!w) things(g, mx, my, a);
    }

    /** Your inventory, to choose what to work on (or, on the notebook's and the backpack's page, what to put on it). */
    void things(GuiGraphics g, int mx, int my, float a) {
        boolean w = wide();
        int tx = w ? 172 : 396;
        if (w) card(g, 160, 66, 280, 222, a); else card(g, 388, 60, 196, 204, a);
        label(g, w ? "ELEGÍ QUÉ PERSONALIZAR" : "INVENTARIO", tx, w ? 76 : 66, 1f, alpha(TEXT, a));
        for (int i = 0; i < 36; i++) {
            int slot = i < 27 ? i + 9 : i - 27; int[] q = invRect(i); int x = q[0], y = q[1], z = q[2], pd = (z - 16) / 2;
            ItemStack st = inv(slot);
            boolean bench = hubPick == 0 || hubPick == 1, pick = true, ok = bench ? usable(st) : shows(st), over = in(q, mx, my);   // everything you carry; what works here in yellow
            g.fill(x, y, x + z, y + z, pick && ok ? 0xFF1A1608 : 0xFF0C0C0C);
            g.renderOutline(x, y, z, z, alpha(slot == target || bench && slot == from ? RED : over && ok ? TEXT : pick && ok ? YELLOW : LINE, a));
            if (a > 0.5f && (ok || pick && !st.isEmpty())) { g.renderItem(st, x + pd, y + pd); unlockIcon(g, st, x + pd, y + pd); if (pick && !ok) g.fill(x + 1, y + 1, x + z - 1, y + z - 1, 0xC00C0C0C); }   // the bag or the notebook: what goes on it stands out
        }
        String[][] help = {{"Parches y colgantes de tu inventario,", "en amarillo: tocá uno y después la mochila."}, {"Stickers de tu inventario, en amarillo:", "tocá uno y después la tapa de la notebook."},
            {"Lo que usás con la mano: picos, hachas,", "espadas, arcos, y también armaduras."}, {"Un bloque solo (sin número) o un cofre.", "Abajo, los cofres de tus lotes:"}};
        String[] hl = target == TEE ? new String[]{"Parches de tu inventario, en amarillo:", "tocá uno y después donde va en la remera."} : target == PANTS ? new String[]{"Parches de tu inventario, en amarillo:", "tocá uno y después donde va en el pantalón."} : hubPick >= 0 && hubPick < 4 ? help[hubPick] : new String[]{"Armas, herramientas, armaduras, cofres,", "y un bloque entero si es uno solo."};
        int hy = w ? 216 : 196;
        small(g, hl[0], tx, hy, alpha(MUTED, a)); small(g, hl[1], tx, hy + 10, alpha(MUTED, a));
        if (hubPick == 3) { if (CHESTS.isEmpty()) small(g, "(no tenés cofres puestos en tus lotes)", tx, hy + 26, alpha(MUTED, a)); }
        else if (target != TEE && target != PANTS && hubPick != 0) { small(g, "Con el sticker en la mano también", tx, hy + 26, alpha(MUTED, a)); small(g, "en un bloque o cofre: shift + click der.", tx, hy + 36, alpha(MUTED, a)); }
    }

    /** A line of help that fits the inventory's card (180 across): smaller where it is long. */
    void small(GuiGraphics g, String s, int x, int y, int c) {
        float w = font.width(ClientEvents.mono(s)), k = Math.min(0.8f, 180f / Math.max(1, w));
        g.pose().pushPose(); g.pose().translate(x, y, 0); g.pose().scale(k, k, 1);
        g.drawString(font, ClientEvents.mono(s), 0, 0, c, false);
        g.pose().popPose();
    }

    void capsule(GuiGraphics g, float a, long now) {
        if (wonAt > 0) return;   // (0.74.1) while one opens: nothing behind it (the old page showed a second PUEDE SALIRTE, and said the capsule waits in the inventory)
        card(g, 16, 62, 220, 222, a);
        float bob = (float) Math.sin(now / 600.0) * 2;
        int cx = 126, cy = Math.round(112 + bob);
        for (int i = 0; i < 10; i++) {   // light turning behind it
            double ang = i * Math.PI / 5 + now / 2200.0;
            line(g, cx + (int) (Math.cos(ang) * 40), cy + (int) (Math.sin(ang) * 26), cx + (int) (Math.cos(ang) * 92), cy + (int) (Math.sin(ang) * 46), alpha(RAR[i % 4], 0.35f * a));
        }
        g.fill(cx - 46, cy - 30, cx + 46, cy + 30, alpha(0xFF1C1C1C, a)); g.renderOutline(cx - 46, cy - 30, 92, 60, alpha(TEXT, a));
        for (int r = 0; r < 4; r++) g.fill(cx - 46 + r * 23, cy + 24, cx - 23 + r * 23, cy + 30, alpha(RAR[r], a));
        g.fill(cx - 7, cy - 9, cx + 7, cy + 5, alpha(TEXT, a)); g.fill(cx - 2, cy - 4, cx + 2, cy, alpha(RED, a));
        label(g, "CÁPSULA DE STICKERS", 126 - width("CÁPSULA DE STICKERS", 1.2f) / 2, 152, 1.2f, alpha(TEXT, a));
        JsonArray odds = NetClient.arr(state, "odds");
        int total = 0;
        for (var e : odds) total += e.getAsInt();
        for (int r = 0; r < 4 && r < odds.size(); r++) {
            int y = 174 + r * 16;
            g.fill(36, y + 2, 44, y + 10, alpha(RAR[r], a));
            label(g, RAR_NAME[r], 50, y, 1f, alpha(RAR[r], a));
            String pc = total == 0 ? "—" : String.format("%.1f%%", odds.get(r).getAsInt() * 100f / total);
            label(g, pc, 216 - width(pc, 1f), y, 1f, alpha(SOFT, a));
        }
        marquee(g, a, now);
        body(g, "La cápsula queda en tu inventario: tocala en INVENTARIO y elegí ABRIR. Te da un sticker al azar.", 16, 296, alpha(MUTED, a));
    }

    static int tickAt = -1;
    static long poppedAt;

    void prize(GuiGraphics g, JsonObject f, float cx, float cy, float sc, float deg) {
        int rar = tint(f);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(deg));
        g.pose().scale(sc, sc, 1);
        g.fill(-32, -34, 32, 34, 0xFF141414);
        if (f.has("t")) drawPrize(g, NetClient.i(f, "t", 0), NetClient.i(f, "n", 0), 0, -4, 56);
        else thumb(g, NetClient.s(f, "key", ""), -28, -32, 56);
        g.fill(-32, 30, 32, 34, rar);
        g.renderOutline(-32, -34, 64, 68, rar);
        g.pose().popPose();
    }

    /** The capsule being edited: {id (0 new), price, pill, sign, font, groups, on}, and its name. */
    static int[] cEdit;
    static String cName = "", cDesc = "";
    static int cDel;
    static final int[] CAP_COLS = {0xFF1F3D, 0x2F7BFF, 0x53FC18, 0x9B4DFF, 0xFFD23F, 0x00E5FF, 0xF2F4F4, 0xFF8A1F, 0xFF5FA8, 0x8B5A2B, 0x3A3D42, 0x111111};
    /** The picture behind: its key, and {x, y, zoom, vignette} (thousandths). */
    static String cImg = "";
    static int[] cBg = {0, 0, 1000, 0};
    static boolean overCard(double mx, double my) { return mx >= 452 && mx < 452 + RoomScreen.CW && my >= 72 && my < 72 + RoomScreen.CH; }
    static JsonObject editing() {
        JsonObject c = new JsonObject();
        c.addProperty("id", cEdit[0]); c.addProperty("name", cName); c.addProperty("pill", cEdit[2]); c.addProperty("sign", cEdit[3]); c.addProperty("font", cEdit[4]); c.addProperty("groups", cEdit[5]);
        c.addProperty("img", cImg); c.addProperty("ix", cBg[0]); c.addProperty("iy", cBg[1]); c.addProperty("iz", cBg[2]); c.addProperty("vig", cBg[3]);
        return c;
    }
    static int[] load(JsonObject c) { cName = NetClient.s(c, "name", ""); cDesc = NetClient.s(c, "desc", ""); cDel = 0; cImg = NetClient.s(c, "img", ""); cBg = new int[]{NetClient.i(c, "ix", 0), NetClient.i(c, "iy", 0), NetClient.i(c, "iz", 1000), NetClient.i(c, "vig", 0)}; return new int[]{NetClient.i(c, "id", 0), NetClient.i(c, "price", 10), NetClient.i(c, "pill", 0), NetClient.i(c, "sign", 0), NetClient.i(c, "font", 0), NetClient.i(c, "groups", 0), NetClient.b(c, "on") ? 1 : 0}; }

    void capsEditor(GuiGraphics g, float a, long now) {
        if (cEdit == null) { body(g, "Elegí una cápsula o hacé una NUEVA.", 180, 70, alpha(MUTED, a)); return; }
        label(g, "NOMBRE (EL CARTEL)", 180, 62, 0.8f, alpha(MUTED, a)); label(g, "PRECIO ◆", 392, 62, 0.8f, alpha(MUTED, a));
        label(g, "COLOR DE LA CÁPSULA", 180, 94, 0.8f, alpha(MUTED, a)); label(g, "COLOR DEL CARTEL", 180, 124, 0.8f, alpha(MUTED, a));
        label(g, "LETRA DEL CARTEL", 180, 154, 0.8f, alpha(MUTED, a)); label(g, "QUÉ PUEDE SALIR (CONJUNTOS, AL AZAR POR RAREZA)", 180, 186, 0.8f, alpha(MUTED, a));
        label(g, "CABEZA, PIERNAS Y PIES: TODAVÍA NO HAY NADA PARA QUE SALGA.", 180, 234, 0.7f, alpha(MUTED, a));
        // as it shows in the shop
        int x = 452, y = 72, sign = 0xFF000000 | cEdit[3];
        label(g, "ASÍ SE VE EN LA TIENDA", x, 62, 0.8f, alpha(MUTED, a));
        RoomScreen.capCard(g, editing(), x, y, a, now, false);
        label(g, cImg.isEmpty() ? "SOLTÁ UNA IMAGEN EN LA PÁGINA PARA EL FONDO" : "ARRASTRÁ LA TARJETA: MOVER · RUEDA: TAMAÑO", x, y + 86, 0.6f, alpha(cImg.isEmpty() ? MUTED : SOFT, a));
        g.fill(x + 44, y + 40, x + 126, y + 54, alpha(sign, a));
        String pz = String.valueOf(cEdit[1]);
        label(g, pz, x + 85 - width(pz, 1f) / 2, y + 43, 1f, alpha(Ui.light(sign) ? INK : TEXT, a));
        int n = 0;
        for (int k = 0; k < 4; k++) n += capPoolCount(cEdit[5], k);
        label(g, n + " COSAS PUEDEN SALIR", x, y + 174, 0.8f, alpha(n == 0 ? RED : SOFT, a));
        JsonArray odds = NetClient.arr(state, "odds");
        int tot = 0;
        for (var o : odds) tot += o.getAsInt();
        for (int r = 0; r < 4; r++) { int c = capPoolCount(cEdit[5], r); String l = RAR_NAME[r] + "  " + c + (tot > 0 && r < odds.size() ? "  · " + Math.round(odds.get(r).getAsInt() * 100f / tot) + "%" : "");
            label(g, l, x, y + 186 + r * 11, 0.8f, alpha(RAR[r], a)); }
    }
    /** How many things of rarity r the groups hold (as the server counts them). */
    static int capPoolCount(int gr, int r) {
        int n = 0;
        int[] kindOf = {0, 1, 2, -1, -1, -1, -1, 3, -1, -1};
        for (var e : NetClient.arr(state, "defs")) { JsonObject f = e.getAsJsonObject(); if (!NetClient.b(f, "on") || NetClient.i(f, "rar", 0) != r) continue; for (int g2 = 0; g2 < kindOf.length; g2++) if ((gr >> g2 & 1) == 1 && kindOf[g2] == NetClient.i(f, "kind", 0)) n++; }
        if ((gr & 8) != 0) for (int k = 1; k < NbStyle.SHELL.length; k++) if (!NbStyle.gone(k) && NbStyle.SHELL_RAR[k] == r) n++;
        if ((gr & 16) != 0) for (int k = 1; k < NbStyle.KEYS.length; k++) if (NbStyle.KEYS_RAR[k] == r) n++;
        if ((gr & 32) != 0) for (int k = 0; k < NbStyle.BAG_RAR.length; k++) if (NbStyle.BAG_RAR[k] == r) n++;
        if ((gr & 1024) != 0) for (int k = 1; k < NameStyle.NAMES.length; k++) if (NameStyle.RAR[k] == r) n++;
        return n;
    }

    static JsonObject capOf(int id) { for (var e : NetClient.arr(state, "caps")) if (NetClient.i(e.getAsJsonObject(), "id", 0) == id) return e.getAsJsonObject(); return null; }
    /** What one of the owner's capsules can give: the stickers of its groups, and the shells, keyboards and backpacks as cards of their own. */
    static List<JsonObject> capPool(int id) { JsonObject c = capOf(id); return poolOf(c == null ? 0 : NetClient.i(c, "groups", 0)); }
    static List<JsonObject> poolOf(int gr) {
        List<JsonObject> out = new ArrayList<>();
        int[] kindOf = {0, 1, 2, -1, -1, -1, -1, 3, -1, -1};
        for (var e : NetClient.arr(state, "defs")) { JsonObject f = e.getAsJsonObject(); int k = NetClient.i(f, "kind", 0); for (int g2 = 0; g2 < kindOf.length; g2++) if ((gr >> g2 & 1) == 1 && kindOf[g2] == k && NetClient.b(f, "on")) out.add(f); }
        if ((gr & 8) != 0) for (int n = 1; n < NbStyle.SHELL.length; n++) if (!NbStyle.gone(n)) out.add(synth(1, n, "CARCASA " + NbStyle.SHELL[n], NbStyle.SHELL_RAR[n]));
        if ((gr & 16) != 0) for (int n = 1; n < NbStyle.KEYS.length; n++) out.add(synth(2, n, "TECLADO " + NbStyle.KEYS[n], NbStyle.KEYS_RAR[n]));
        if ((gr & 32) != 0) for (int n = 1; n <= Stickers.BAG_NAME.length; n++) out.add(synth(3, n, "MOCHILA " + Stickers.BAG_NAME[n - 1], NbStyle.BAG_RAR[n - 1]));
        if ((gr & 1024) != 0) for (int n = 1; n < NameStyle.NAMES.length; n++) out.add(synth(4, n, "NOMBRE " + NameStyle.NAMES[n], NameStyle.RAR[n]));
        return out;
    }
    static JsonObject synth(int t, int n, String name, int rar) { JsonObject o = new JsonObject(); o.addProperty("t", t); o.addProperty("n", n); o.addProperty("name", name); o.addProperty("rar", rar); return o; }

    /** A repeated shell or keyboard (a paper underneath) in a 16 × 16 square: the little notebook in its colours, or the keys going. False: it is not one. */
    static boolean unlockIcon(GuiGraphics g, ItemStack st, int x, int y) {
        var cd = st.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        String u = cd == null ? "" : cd.getUnsafe().getString(Stickers.UNLOCK);
        int t = u.startsWith("shell:") ? 1 : u.startsWith("keys:") ? 2 : u.startsWith("name:") ? 4 : 0;
        if (t == 0) return false;
        int n;
        try { n = Integer.parseInt(u.substring(u.indexOf(':') + 1)); } catch (NumberFormatException ex) { return false; }
        long now = Util.getMillis();
        g.pose().pushPose();
        g.pose().translate(0, 0, 210);   // over the paper
        g.fill(x, y, x + 16, y + 16, 0xFF0A0A0A);
        if (t == 1) drawPrize(g, 1, n, x + 8, y + 8, 22);
        else if (t == 4) drawPrize(g, 4, n, x + 8, y + 8, 16);
        else for (int r = 0; r < 4; r++) for (int c = 0; c < 5; c++)   // (0.72.2: at this size the shop's drawing left the keys no room: here five by four, two dots each)
            g.fill(x + 1 + c * 3, y + 2 + r * 3, x + 3 + c * 3, y + 4 + r * 3, 0xFF000000 | NbStyle.key(n, r + 1, c * 3, RED, 0.5f + 0.5f * (float) Math.sin(now / 200.0 + c), now));
        g.pose().popPose();
        return true;
    }

    /** A shell (a small closed notebook), a keyboard (its keys going) or a backpack, in a square of side sz around cx, cy. */
    static void drawPrize(GuiGraphics g, int t, int n, float cx, float cy, int sz) {
        long now = Util.getMillis();
        int h = sz / 2;
        if (t == 4) {   // a name's look: "Aa" wearing it
            var font = net.minecraft.client.Minecraft.getInstance().font;
            String[] ch = {"A", "a"};
            float k = sz / 16f, x0 = -font.width("Aa") / 2f;
            g.pose().pushPose(); g.pose().translate(cx, cy, 0); g.pose().scale(k, k, 1);
            int dp = NameStyle.depth(n);
            for (int i = 0; i < 2; i++) {
                int col = NameStyle.color(n, i, 2, now, 1f, 0.6f);
                float yy = -4 - NameStyle.lift(n, i, now, 0.6f);
                for (int d2 = dp; d2 >= 1; d2--) g.drawString(font, ch[i], Math.round(x0 + d2 * 0.6f), Math.round(yy + d2 * 0.6f), NameStyle.behind(n, col), false);
                g.drawString(font, ch[i], Math.round(x0), Math.round(yy), col, false);
                x0 += font.width(ch[i]);
            }
            g.pose().popPose();
            return;
        }
        if (t == 1) {
            for (int x = -h + 4; x < h - 4; x++) g.fill(Math.round(cx) + x, Math.round(cy) - h / 2, Math.round(cx) + x + 1, Math.round(cy) + h / 2, NbStyle.shell(n, now, (x + h) / (float) sz));
            g.renderOutline(Math.round(cx) - h + 4, Math.round(cy) - h / 2, sz - 8, h, 0xFF050505);
            g.fill(Math.round(cx) - 3, Math.round(cy) - 3, Math.round(cx) + 3, Math.round(cy) + 3, 0xFFF2F4F4); g.fill(Math.round(cx) - 1, Math.round(cy) - 1, Math.round(cx) + 1, Math.round(cy) + 1, RED);
        } else if (t == 2) {
            int kw = (sz - 8) / 7, x0 = Math.round(cx) - kw * 7 / 2, y0 = Math.round(cy) - kw * 3 / 2;
            g.fill(x0 - 2, y0 - 2, x0 + kw * 7 + 2, y0 + kw * 3 + 2, 0xFF0C0C0C);
            for (int r = 0; r < 3; r++) for (int c = 0; c < 7; c++) {
                float beat = 0.5f + 0.5f * (float) Math.sin(now / 200.0 + c);
                g.fill(x0 + c * kw + 1, y0 + r * kw + 1, x0 + (c + 1) * kw - 1, y0 + (r + 1) * kw - 1, NbStyle.key(n, r + 2, c * 2, RED, beat, now));
            }
        } else if (t == 3) Geo.icon(g, n, cx, cy, sz * 0.9f);
    }

    /** The capsule opening: the cards run past swaying, tick by tick, slow down on yours, and it jumps out: a flash, rays turning, bits flying. */
    void reveal(GuiGraphics g, long now, int mx, int my) {
        List<JsonObject> pool = new ArrayList<>();
        JsonObject won = wonX != null ? wonX : def(wonId);
        if (won == null) return;
        if (wonCap > 0) pool = capPool(wonCap);   // one of the owner's capsules: all that can come out of it
        else for (var e : NetClient.arr(state, "defs")) if (NetClient.b(e.getAsJsonObject(), "on") && NetClient.i(e.getAsJsonObject(), "kind", 0) == NetClient.i(won, "kind", 0)) pool.add(e.getAsJsonObject());
        if (pool.isEmpty()) pool.add(won);
        long t = now - wonAt - INTRO;
        int rar = RAR[Math.max(0, Math.min(3, NetClient.i(won, "rar", 0)))];
        if (t < 0) { intro(g, now, t + INTRO); return; }
        java.util.Random rnd = new java.util.Random(wonAt);
        float pop = (t - 4300) / 1000f;   // seconds since it stopped
        g.pose().pushPose();
        g.pose().translate(0, 0, 500);
        if (pop > 0 && pop < 0.3f) g.pose().translate((float) Math.sin(now * 0.09) * 5 * (1 - pop / 0.3f), (float) Math.cos(now * 0.11) * 4 * (1 - pop / 0.3f), 0);   // the screen shakes
        g.fill(-10, 36, VW + 10, VH + 10, 0xF4070707);
        float off = easeOut(t / 4200f) * 40 * 72;
        int at = Math.round(off / 72);
        if (at != tickAt && t < 4300) {   // each card that passes the mark ticks, higher as it slows
            tickAt = at;
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 0.8f + at / 40f * 1.1f, 0.25f));
        }
        float fade = pop > 0 ? Math.max(0, 1 - pop * 3) : 1;
        for (int i = 0; i < 46 && fade > 0; i++) {
            JsonObject f = i == 40 ? won : pool.get(rnd.nextInt(pool.size()));
            float x = 300 + i * 72 - off;
            if (x < -70 || x > VW + 70 || i == 40 && pop > 0) continue;
            float near = Math.max(0, 1 - Math.abs(x - 300) / 72f);   // the one under the mark lifts and grows
            prize(g, f, x, 164 - near * 8 + (float) Math.sin(now / 260.0 + i * 1.7) * 3 + (1 - fade) * 40, (1 + near * 0.18f) * (0.6f + 0.4f * fade), (float) Math.sin(now / 340.0 + i * 2.3) * 5);
        }
        if (pop <= 0) { g.fill(299, 116, 301, 212, TEXT); g.fill(294, 112, 306, 116, TEXT); g.fill(294, 212, 306, 216, TEXT); poppedAt = 0; }
        else {
            if (poppedAt != wonAt) { poppedAt = wonAt; minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 1.4f, 0.5f)); }
            for (int i = 0; i < 14; i++) {   // rays turning behind it
                double ang = i * Math.PI * 2 / 14 + now / 1400.0;
                float r0 = 50, r1 = 90 + 60 * easeOut(pop * 2) + (float) Math.sin(now / 200.0 + i) * 10;
                for (int w = -2; w <= 2; w++) line(g, 300 + (int) (Math.cos(ang + w * 0.02) * r0), 150 + (int) (Math.sin(ang + w * 0.02) * r0), 300 + (int) (Math.cos(ang + w * 0.02) * r1), 150 + (int) (Math.sin(ang + w * 0.02) * r1), alpha(rar, 0.55f));
            }
            for (int i = 0; i < 34; i++) {   // bits thrown out, falling
                double ang = rnd.nextDouble() * Math.PI * 2, sp = 90 + rnd.nextDouble() * 220;
                float px = 300 + (float) (Math.cos(ang) * sp * pop), py = 150 + (float) (Math.sin(ang) * sp * pop) + 160 * pop * pop;
                int sz = 2 + rnd.nextInt(3);
                g.fill((int) px, (int) py, (int) px + sz, (int) py + sz, alpha(i % 3 == 0 ? TEXT : rar, Math.max(0, 1 - pop / 1.6f)));
            }
            prize(g, won, 300, 150 + (float) Math.sin(now / 500.0) * 3, 0.6f + 1.3f * back(pop * 2.4f), (float) Math.sin(now / 420.0) * 5 + (1 - Math.min(1, pop * 3)) * 25);
            String n = NetClient.s(won, "name", ""), rn = RAR_NAME[Math.max(0, Math.min(3, NetClient.i(won, "rar", 0)))];
            float ns = 2f * back((pop - 0.25f) * 3);
            if (pop > 0.25f) label(g, n, 300 - Math.round(width(n, ns) / 2f), 250, ns, TEXT);
            if (pop > 0.5f) { int w = width(rn, 1.3f) + 12; g.fill(300 - w / 2, 274, 300 + w / 2, 290, rar); label(g, rn, 300 - w / 2 + 6, 277, 1.3f, INK); }
            if (pop > 0.5f && NetClient.b(won, "had")) { String h = "YA LA TENÍAS: QUEDA EN TU INVENTARIO (LA PODÉS VENDER EN EL MERCADO)"; label(g, h, 300 - width(h, 0.8f) / 2, 294, 0.8f, SOFT); }
            if (pop > 0.7f) {
                int more = wonCap > 0 ? 0 : capsules();
                String[] w = {"VOLVER", more > 0 ? "ABRIR DE NUEVO (" + more + ")" : "COMPRAR OTRA", "IR AL INVENTARIO"};
                float in = easeOut((pop - 0.7f) * 3);
                for (int i = 0; i < 3; i++) {
                    int[] r = OUT[i];
                    boolean over = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
                    boolean main = i == 1;
                    g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], alpha(main ? (over ? TEXT : RED) : over ? TEXT : 0xFF1C1C1C, in));
                    g.renderOutline(r[0], r[1], r[2], r[3], alpha(main ? RED : LINE, in));
                    float ls = Math.min(1.1f, (r[2] - 8) / (float) Math.max(1, width(w[i], 1f)));
                    label(g, w[i], r[0] + (r[2] - width(w[i], ls)) / 2, r[1] + 6, ls, alpha(main || over ? INK : TEXT, in));
                }
            }
            if (pop < 0.25f) g.fill(-10, 30, VW + 10, VH + 10, alpha(TEXT, 0.8f * (1 - pop / 0.25f)));   // the flash
        }
        g.pose().popPose();
    }

    /** Capsules you carry, and the first one's slot. */
    static int capsules() { var p = net.minecraft.client.Minecraft.getInstance().player; int n = 0; if (p != null) for (int i = 0; i < 36; i++) if (Stickers.data(p.getInventory().getItem(i)).contains(Stickers.CAPSULE)) n += p.getInventory().getItem(i).getCount(); return n; }
    static int capsuleSlot() { var p = net.minecraft.client.Minecraft.getInstance().player; if (p != null) for (int i = 0; i < 36; i++) if (Stickers.data(p.getInventory().getItem(i)).contains(Stickers.CAPSULE)) return i; return -1; }

    /** Before the cards: the capsule shakes harder and harder, light comes out of its cracks, and it bursts. */
    void intro(GuiGraphics g, long now, long t) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 500);
        g.fill(-10, 36, VW + 10, VH + 10, 0xF4070707);
        float k = t / (float) INTRO, shake = k * k * 7;
        int cx = 300 + Math.round((float) Math.sin(now * 0.07) * shake), cy = 160 + Math.round((float) Math.cos(now * 0.09) * shake * 0.6f);
        for (int i = 0; i < 18; i++) {   // light out of it, more and longer
            double ang = i * Math.PI * 2 / 18 + now / 900.0;
            float r1 = 50 + 120 * k * k + (float) Math.sin(now / 90.0 + i) * 8;
            line(g, cx + (int) (Math.cos(ang) * 40), cy + (int) (Math.sin(ang) * 28), cx + (int) (Math.cos(ang) * r1), cy + (int) (Math.sin(ang) * r1 * 0.7f), alpha(RAR[i % 4], 0.25f + 0.5f * k));
        }
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(1.6f + 0.25f * k, 1.6f + 0.25f * k, 1);
        JsonObject cap = capOf(wonCap);
        if (cap != null) Ui.pill(g, 0, 0, 84, 22, NetClient.i(cap, "pill", 0xFFFFFF), 1);   // the owner's capsule: a pill
        else {
        g.fill(-46, -30, 46, 30, 0xFF1C1C1C); g.renderOutline(-46, -30, 92, 60, TEXT);
        for (int r = 0; r < 4; r++) g.fill(-46 + r * 23, 24, -23 + r * 23, 30, RAR[r]);
        g.fill(-7, -9, 7, 5, TEXT); g.fill(-2, -4, 2, 0, RED);
        }
        int cracks = (int) (k * 7);
        java.util.Random rc = new java.util.Random(wonAt);
        for (int i = 0; i < cracks; i++) { int x0 = rc.nextInt(80) - 40, y0 = rc.nextInt(50) - 25; line(g, x0, y0, x0 + rc.nextInt(30) - 15, y0 + rc.nextInt(24) - 12, 0xFFFFF3C4); }
        g.pose().popPose();
        label(g, "ABRIENDO…", 300 - width("ABRIENDO…", 1.4f) / 2, 236, 1.4f, alpha(TEXT, 0.5f + 0.5f * (float) Math.abs(Math.sin(now / 180.0))));
        if (t % 180 < 20 && t / 180 != tickAt) { tickAt = (int) (t / 180); minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_CHAIN.value(), 0.7f + k, 0.4f)); }
        if (k > 0.85f) g.fill(-10, 30, VW + 10, VH + 10, alpha(TEXT, (k - 0.85f) / 0.15f));   // into the flash
        g.pose().popPose();
    }

    /** What can come out: some of it, at random each time you look, in two rows running past, with cards still to come. */
    void marquee(GuiGraphics g, float a, long now) {
        List<JsonObject> all = new ArrayList<>();
        for (var e : NetClient.arr(state, "defs")) if (NetClient.b(e.getAsJsonObject(), "on")) all.add(e.getAsJsonObject());
        label(g, "PUEDE SALIRTE", 256, 64, 1.1f, alpha(TEXT, a));
        body(g, "stickers · parches · colgantes · remeras", 256 + width("PUEDE SALIRTE", 1.1f) + 8, 66, alpha(MUTED, a));
        java.util.Random rnd = new java.util.Random(openedAt);
        java.util.Collections.shuffle(all, rnd);
        for (int row = 0; row < 2; row++) {
            List<JsonObject> line = new ArrayList<>();
            int take = Math.min(7, all.size());
            for (int i = 0; i < take; i++) line.add(all.get((i + row * take) % Math.max(1, all.size())));
            while (!all.isEmpty() && line.size() < 6) line.add(all.get(rnd.nextInt(all.size())));   // few made yet: they come round again
            for (int i = 2; i <= line.size(); i += 4) line.add(i, null);   // a card still to come, every few
            while (line.size() < 6) line.add(null);
            int n = line.size(), gap = 70, y = 128 + row * 92, dir = row == 0 ? 1 : -1;
            float off = (float) Math.floorMod((long) (now * 0.028 * dir), (long) n * gap);
            for (int i = 0; i < n; i++) {
                float x = 256 + Math.floorMod((long) (i * gap + off), (long) n * gap) - gap / 2f;
                if (x < 262 || x > VW - 40) continue;
                JsonObject f = line.get(i);
                float sway = (float) Math.sin(now / 520.0 + i * 1.9 + row) * 3;
                if (f == null) mystery(g, x, y + sway, 0.78f, now + i * 400L);
                else {
                    prize(g, f, x, y + sway, 0.78f, (float) Math.sin(now / 700.0 + i) * 3);
                    int kd = Math.max(0, Math.min(3, NetClient.i(f, "kind", 0)));
                    label(g, KIND[kd], Math.round(x - width(KIND[kd], 0.6f) / 2f), Math.round(y + sway + 30), 0.6f, alpha(MUTED, a));
                    float gl = (float) ((now / 1600.0 + i * 0.37 + row * 0.5) % 2.2);   // a glint crossing it now and then
                    if (gl < 1) { int gx = Math.round(x - 25 + gl * 50); g.fill(gx, Math.round(y + sway - 26), gx + 3, Math.round(y + sway + 24), alpha(TEXT, 0.35f * (1 - Math.abs(gl - 0.5f) * 2))); }
                }
            }
        }
        for (int c = 0; c < 30; c++) {   // the rows come out of the dark at both ends
            float f = 1 - c / 30f;
            g.fill(240 + c, 76, 241 + c, 276, alpha(0xFF070707, f));
            g.fill(VW - 17 - c, 76, VW - 16 - c, 276, alpha(0xFF070707, f));
        }
        g.fill(236, 76, 240, 290, 0xFF070707); g.fill(VW - 16, 76, VW, 290, 0xFF070707);
        String more = "+ MUCHOS MÁS EN CAMINO";
        label(g, more, 420 - width(more, 1f) / 2, 280, 1f, alpha(0xFFFFD23F, (0.55f + 0.45f * (float) Math.sin(now / 400.0)) * a));
    }

    /** A card not out yet: dark, a question mark, a shimmer. */
    void mystery(GuiGraphics g, float cx, float cy, float sc, long t) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(sc, sc, 1);
        g.fill(-32, -34, 32, 34, 0xFF0E0E0E);
        float sh = 0.5f + 0.5f * (float) Math.sin(t / 500.0);
        g.renderOutline(-32, -34, 64, 68, alpha(0xFF5A5A58, 0.6f + 0.4f * sh));
        label(g, "?", -width("?", 3f) / 2, -16, 3f, alpha(0xFF3A3A38, 0.7f + 0.3f * sh));
        label(g, "PRÓXIMAMENTE", -width("PRÓXIMAMENTE", 0.6f) / 2, 22, 0.6f, 0xFF7A7A76);
        g.pose().popPose();
    }

    static int expoSel = -1;

    /** What can come out of a capsule now. */
    /** EXPOSITOR's filters: which kind (-1 all) and which rarity (-1 all). */
    static int expoKind = -1, expoRar = -1;
    static final String[] EXPO_KINDS = {"TODO", "STICKERS", "PARCHES", "COLGANTES", "REMERAS", "CARCASAS", "TECLADOS", "MOCHILAS", "NOMBRES"}, EXPO_RARS = {"COMÚN", "RARO", "ÉPICO", "LEGEND."};
    static List<JsonObject> onDefs() { List<JsonObject> l = new ArrayList<>(); for (var e : NetClient.arr(state, "defs")) { JsonObject f = e.getAsJsonObject(); if (NetClient.b(f, "on") && (expoKind < 0 || NetClient.i(f, "kind", 0) == expoKind) && (expoRar < 0 || NetClient.i(f, "rar", 0) == expoRar)) l.add(f); }
        for (JsonObject o : poolOf(8 | 16 | 32 | 1024)) {   // 0.72.1: the shells, keyboards and backpacks too (kinds 4, 5, 6 here)
            int k = 3 + NetClient.i(o, "t", 0);
            if ((expoKind < 0 || expoKind == k) && (expoRar < 0 || NetClient.i(o, "rar", 0) == expoRar)) { o.addProperty("kind", k); o.addProperty("on", true); l.add(o); }
        }
        return l; }
    static final String[] SYN_KIND = {"", "CARCASA", "TECLADO", "MOCHILA", "NOMBRE"};
    static String expoKindName(JsonObject f) { return f.has("t") ? SYN_KIND[Math.max(0, Math.min(4, NetClient.i(f, "t", 0)))] : KIND[Math.max(0, Math.min(3, NetClient.i(f, "kind", 0)))]; }


    /** The admin's showcase: what can come out now, five big at a time like PERSONALIZAR; the chosen one big, turning in the light. */
    void expo(GuiGraphics g, float a, long now, int mx, int my) {
        List<JsonObject> defs = onDefs();
        if (defs.isEmpty()) { body(g, expoKind >= 0 || expoRar >= 0 ? "Nada con ese filtro." : "No hay nada saliendo ahora: activalo en AJUSTES DE LA CÁPSULA.", 16, 80, alpha(MUTED, a)); return; }
        if (expoSel < 0 || expoSel >= defs.size()) {
            expoSel = -1;
            label(g, defs.size() + " DISPONIBLES", 16, 58, 0.8f, alpha(MUTED, a));
            for (int i = 0; i < 5; i++) {
                int id = page * 5 + i;
                if (id >= defs.size()) break;
                JsonObject f = defs.get(id);
                int[] r = hubRect(i), rar = {tint(f)};
                boolean hot = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
                float in = easeOut((now - openedAt - i * 60) / 350f) * a;
                g.fill(r[0], r[1] + 8, r[0] + r[2], r[1] + r[3], alpha(hot ? 0xFF181818 : 0xFF101010, in));
                g.renderOutline(r[0], r[1] + 8, r[2], r[3] - 8, alpha(hot ? TEXT : LINE, in));
                g.fill(r[0], r[1] + 8, r[0] + r[2], r[1] + 10, alpha(rar[0], in));
                float bob = (float) Math.sin(now / 500.0 + i) * 3 * (hot ? 1.6f : 1);
                if (f.has("t")) drawPrize(g, NetClient.i(f, "t", 0), NetClient.i(f, "n", 0), r[0] + r[2] / 2f, r[1] + 24 + bob + (r[2] - 28) / 2f, r[2] - 28);
                else thumb(g, NetClient.s(f, "key", ""), r[0] + 14, Math.round(r[1] + 24 + bob), r[2] - 28);
                float gl = (float) ((now / 1500.0 + i * 0.3) % 2.0);
                if (gl < 1) { int gx = Math.round(r[0] + 14 + gl * (r[2] - 28)); g.fill(gx, r[1] + 24, gx + 3, r[1] + 24 + r[2] - 28, alpha(TEXT, 0.3f * (1 - Math.abs(gl - 0.5f) * 2) * in)); }
                String n = NetClient.s(f, "name", "");
                float ns = Math.min(1.2f, (r[2] - 8) / (float) Math.max(1, width(n, 1f)));
                label(g, n, r[0] + (r[2] - width(n, ns)) / 2, r[1] + 132, ns, alpha(hot ? TEXT : SOFT, in));
                String k = expoKindName(f) + " · " + RAR_NAME[Math.max(0, Math.min(3, NetClient.i(f, "rar", 0)))];
                float ks = Math.min(0.8f, (r[2] - 8) / (float) Math.max(1, width(k, 1f)));
                label(g, k, r[0] + (r[2] - width(k, ks)) / 2, r[1] + 152, ks, alpha(rar[0], in));
            }
            return;
        }
        JsonObject f = defs.get(expoSel);
        int rar = tint(f), cx = 470, cy = 150;
        for (int i = 0; i < 16; i++) {   // the light behind it
            double ang = i * Math.PI / 8 + now / 1800.0;
            line(g, cx + (int) (Math.cos(ang) * 60), cy + (int) (Math.sin(ang) * 60), cx + (int) (Math.cos(ang) * 112), cy + (int) (Math.sin(ang) * 100), alpha(rar, 0.3f * a));
        }
        float bob = (float) Math.sin(now / 700.0) * 4, tilt = (float) Math.sin(now / 1100.0) * 6;
        g.pose().pushPose();
        g.pose().translate(cx, cy + bob, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(tilt));
        g.pose().scale((float) Math.cos(now / 1500.0) * 0.12f + 0.95f, 1, 1);
        g.fill(-76, -76, 76, 76, 0xFF121212);
        g.renderOutline(-77, -77, 154, 154, rar);
        if (f.has("t")) drawPrize(g, NetClient.i(f, "t", 0), NetClient.i(f, "n", 0), 0, 0, 140);
        else thumb(g, NetClient.s(f, "key", ""), -70, -70, 140);
        float gl = (float) ((now / 1300.0) % 1.8);   // the shine passing over
        if (gl < 1) for (int w = 0; w < 10; w++) { int gx = Math.round(-76 + gl * 152) + w - 5; g.fill(gx, -76, gx + 1, 76, alpha(TEXT, 0.25f * (1 - Math.abs(w - 5) / 5f))); }
        g.pose().popPose();
        String name = NetClient.s(f, "name", ""), info = expoKindName(f) + " · " + RAR_NAME[Math.max(0, Math.min(3, NetClient.i(f, "rar", 0)))] + " · " + (NetClient.b(f, "on") ? "SALE" : "NO SALE");
        label(g, name, cx - width(name, 1.6f) / 2, 244, 1.6f, alpha(TEXT, a));
        label(g, info, cx - width(info, 1f) / 2, 266, 1f, alpha(rar, a));
        body(g, (expoSel + 1) + " de " + defs.size(), 104, 310, alpha(MUTED, a));
    }

    // ---- PERSONALIZAR: five squares, one for each kind of thing you can dress up
    static final String[] HUB_NAME = {"MOCHILA", "NOTEBOOK", "ITEMS", "ROPA", "CUBOS", "DISEÑOS", "TALLER"};   // (in the order of the tabs above; the chests are in CUBOS)
    static final String[] HUB_SUB = {"parches y colgantes", "stickers en la tapa", "lo que usás con la mano", "remera y pantalón", "bloques únicos y cofres"};
    static final net.minecraft.world.item.Item[] HUB_ICON = {null, null, Items.DIAMOND_SWORD, Items.LEATHER_CHESTPLATE, Items.CHEST, Items.CRAFTING_TABLE, Items.BRUSH};   // (the bag and the notebook: drawn as in INVENTARIO)
    static final int[] HUB_GO = {0, 1, 2, 5, 3, 6, 7};
    static int[] hubRect(int i) { return new int[]{16 + i * 96, 66, 90, 224}; }
    /** The seven squares of PERSONALIZAR. */
    static int[] hubCard(int i) { return new int[]{16 + i * 82, 66, 78, 224}; }
    int hubAt(double mx, double my) {
        for (int i = 0; i < HUB_NAME.length; i++) { int[] r = hubCard(i); if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) return i; }
        return -1;
    }
    void hubGo(int i) {
        switch (i) {
            case 0 -> { hubPick = 0; tab = PEGAR; target = BAG; yaw = 0.5f + (float) Math.PI; pitch = 0.3f; from = -1; inspect = false; }
            case 1 -> { hubPick = 1; tab = PEGAR; target = NB; yaw = 0.5f; pitch = 0.35f; from = -1; inspect = false; }
            case 2, 3 -> { tab = PEGAR; target = -1; from = -1; inspect = false; hubPick = i; chestsAt = 0; }
            case 6 -> { tab = ITEMS; page = 0; pickFor = null; drag = null; homeAt = 0; }   // DISEÑOS
            case 7 -> { tab = TALLER; page = 0; }
            case 5 -> { hubPick = 0; tab = PEGAR; target = TEE; yaw = 0.4f; pitch = 0.15f; from = -1; inspect = false; }   // ROPA: the shirt you wear first (the trousers a button away)
            default -> { tab = PEGAR; target = -1; from = -1; inspect = false; hubPick = 3; chestsAt = 0; }   // COFRES: they are listed under CUBOS
        }
        rebuildWidgets();
    }
    static int hubPick = -1;
    /** The shirts to show on ROPA: the one you wear and the ones you carry; with none, the ones the shop sells. */
    List<String> tees() {
        List<String> out = new ArrayList<>();
        Object[][] worn = placed(NetClient.arr(state, "shirt"));
        if (worn.length > 0) out.add((String) worn[0][0]);
        for (int i = 0; i < 41; i++) { CompoundTag c = sticker(i); if (c.getInt("t") == 3 && !out.contains(c.getString("k"))) out.add(c.getString("k")); }
        if (out.isEmpty()) for (var e : NetClient.arr(state, "defs")) { JsonObject f = e.getAsJsonObject(); if (NetClient.b(f, "on") && NetClient.i(f, "kind", 0) == 3) out.add(NetClient.s(f, "key", "")); }
        out.removeIf(k -> StickerFx.tee(k) == null);   // (its picture not here yet)
        return out;
    }
    void hub(GuiGraphics g, float a, int mx, int my) {
        long now = Util.getMillis();
        label(g, "¿QUÉ QUERÉS PERSONALIZAR?", 16, 62 - 4, 0.8f, alpha(MUTED, a));
        int h = hubAt(mx, my);
        for (int i = 0; i < HUB_NAME.length; i++) {
            int[] r = hubCard(i);
            float in = easeOut((now - openedAt - i * 60) / 350f) * a;
            boolean hot = h == i;
            g.fill(r[0], r[1] + 8, r[0] + r[2], r[1] + r[3], alpha(hot ? 0xFF181818 : 0xFF101010, in));
            g.renderOutline(r[0], r[1] + 8, r[2], r[3] - 8, alpha(hot ? TEXT : LINE, in));
            g.fill(r[0], r[1] + 8, r[0] + r[2], r[1] + 10, alpha(RED, in));
            float bob = (float) Math.sin(now / 500.0 + i) * 3 * (hot ? 1.6f : 1);
            if (in > 0.5f) {
                g.pose().pushPose();
                g.pose().translate(r[0] + r[2] / 2f - 24, r[1] + 46 + bob, 0);
                List<String> tees = i == 3 ? tees() : List.of();
                if (!tees.isEmpty()) {   // ROPA: your shirts going by (the shop's, if you have none)
                    g.pose().popPose(); g.pose().pushPose();
                    int n = tees.size(), span = Math.max(n * 50, r[2]);
                    float off = n == 1 ? -(r[2] - 44) / 2f : (now / 40f) % span;
                    g.flush();
                    scissor(g, r[0] + 2, r[1] + 30, r[0] + r[2] - 2, r[1] + 96);
                    for (int rep = 0; rep < (n == 1 ? 1 : 2); rep++) for (int j = 0; j < n; j++) {
                        float px = r[0] + j * (span / (float) n) + rep * span - off;
                        if (px > r[0] - 46 && px < r[0] + r[2]) thumb(g, tees.get(j), Math.round(px), Math.round(r[1] + 40 + bob), 44);
                    }
                    g.flush();
                    unscissor(g);
                }
                else if (HUB_ICON[i] == null) { g.pose().translate(-6, -6, 0); g.pose().scale(1.67f, 1.67f, 1); RoomScreen.fake(g, i, 0, 0, in); }
                else { g.pose().scale(3f, 3f, 1); g.renderItem(new ItemStack(HUB_ICON[i]), 0, 0); }
                g.pose().popPose();
            }
            label(g, HUB_NAME[i], r[0] + (r[2] - width(HUB_NAME[i], 1.15f)) / 2, r[1] + 120, 1.15f, alpha(hot ? TEXT : SOFT, in));

        }
    }

    // ---- INVENTARIO OP: every item of the game; click one for one, right click for a stack
    static String opQuery = "";
    EditBox opSearch;
    boolean owner() { return minecraft.player != null && ("RodSquare_".equalsIgnoreCase(minecraft.player.getGameProfile().getName()) || shotOwner); }
    /** Only for the test photos: to see the owner's pages (the server still refuses anyone else's changes). */
    static boolean shotOwner;
    static List<net.minecraft.world.item.Item> opItems() {
        List<net.minecraft.world.item.Item> out = new ArrayList<>();
        String q = opQuery.toLowerCase(java.util.Locale.ROOT).trim();
        for (var it : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            if (it == Items.AIR) continue;
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).toString();
            if (q.isEmpty() || id.contains(q) || new ItemStack(it).getHoverName().getString().toLowerCase(java.util.Locale.ROOT).contains(q)) out.add(it);
        }
        return out;
    }
    static int[] opRect(int k) { return new int[]{16 + k % 24 * 23, 82 + k / 24 * 22, 21, 21}; }
    void opInv(GuiGraphics g, float a, int mx, int my) {
        if (!owner()) { tab = PEGAR; return; }
        List<net.minecraft.world.item.Item> l = opItems();
        ItemStack hover = ItemStack.EMPTY;
        for (int k = 0; k < 120 && page * 120 + k < l.size(); k++) {
            int[] r = opRect(k);
            ItemStack st = new ItemStack(l.get(page * 120 + k));
            boolean over = in(r, mx, my);
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], over ? 0xFF262626 : 0xFF101010);
            g.renderOutline(r[0], r[1], r[2], r[3], over ? TEXT : LINE);
            g.renderItem(st, r[0] + 2, r[1] + 2);
            if (over) hover = st;
        }
        label(g, l.size() + " ÍTEMS  ·  CLICK: UNO  ·  CLICK DERECHO: UNA PILA", 230, 66, 0.8f, alpha(MUTED, a));
        if (!hover.isEmpty()) { g.pose().pushPose(); g.pose().translate(0, 0, 400); label(g, hover.getHoverName().getString().toUpperCase(java.util.Locale.ROOT), Math.min(mx + 10, 470), my - 12, 0.9f, alpha(TEXT, a)); g.pose().popPose(); }
    }

    /** CUADROS: the uploads, as the server last told; the one about to be deleted. */
    static JsonObject paintings;
    static String paintDel = "";
    static long paintAsked;
    void paintings(GuiGraphics g, float a) {
        if (paintings == null || !paintings.has("l")) { body(g, Util.getMillis() - paintAsked > 6000 ? "El servidor no respondió: tocá ACTUALIZAR." : "Cargando…", 16, 70, alpha(MUTED, a)); return; }
        if (NetClient.b(paintings, "denied")) { body(g, "El servidor dice que no sos admin.", 16, 70, alpha(MUTED, a)); return; }
        if (!NetClient.b(paintings, "there")) { body(g, "Immersive Paintings no está en el servidor.", 16, 70, alpha(MUTED, a)); return; }
        var l = NetClient.arr(paintings, "l");
        if (l.isEmpty()) body(g, "Nadie subió cuadros todavía.", 16, 70, alpha(MUTED, a));
        for (int i = page * 8; i < Math.min(l.size(), page * 8 + 8); i++) {
            JsonObject c = l.get(i).getAsJsonObject();
            int k = i - page * 8, x = 16 + (k % 2) * 290, y = 64 + (k / 2) * 56;
            g.fill(x, y, x + 284, y + 52, alpha(0xFF101010, a));
            g.renderOutline(x, y, 284, 52, alpha(LINE, a));
            String key = NetClient.s(c, "key", "");
            if (!key.isEmpty()) thumb(g, key, x + 4, y + 4, 44); else g.fill(x + 4, y + 4, x + 48, y + 48, 0xFF1A1A1A);
            String nm = NetClient.s(c, "name", ""), au = NetClient.s(c, "author", ""), id = NetClient.s(c, "id", "");
            label(g, (nm.isEmpty() ? id : nm).toUpperCase(java.util.Locale.ROOT), x + 56, y + 8, 1f, alpha(TEXT, a));
            body(g, au.isEmpty() ? "autor desconocido" : "de " + au, x + 56, y + 22, alpha(SOFT, a));
            body(g, id.length() > 28 ? id.substring(0, 27) + "…" : id, x + 56, y + 36, alpha(MUTED, a));
        }
    }

    /** AJUSTES: which kind is shown (-1 all), and the one about to be deleted (a second click does it). */
    static int catKind = -1, delArm = -1;
    static int retArm = -1;
    static List<JsonObject> catDefs() {
        List<JsonObject> l = new ArrayList<>();
        String q = catFind.trim().toUpperCase(java.util.Locale.ROOT);
        for (var e : NetClient.arr(state, "defs")) {
            JsonObject f = e.getAsJsonObject();
            if (NetClient.b(f, "gone") || catKind >= 0 && NetClient.i(f, "kind", 0) != catKind) continue;
            if (!q.isEmpty() && !NetClient.s(f, "name", "").toUpperCase(java.util.Locale.ROOT).contains(q) && !NetClient.s(f, "maker", "").toUpperCase(java.util.Locale.ROOT).contains(q)) continue;
            if (catCol.equals("@j") ? !made(f) : catCol.equals("@r") ? !(made(f) && NetClient.i(f, "state", 0) == 1) : !catCol.isEmpty() && !catCol.equals(NetClient.s(f, "col", ""))) continue;
            l.add(f);
        }
        return l;
    }
    /** The owner's list: that one on the right (and who has it, asked for). */
    void catPick(int id) {
        JsonObject f = def(id);
        if (f == null) return;
        catSel = id; catName = NetClient.s(f, "name", ""); catColName = NetClient.s(f, "col", ""); hold = null; retArm = -1;
        NetClient.send("stHold", Map.of("id", id));
        rebuildWidgets();
    }

    void catalog(GuiGraphics g, float a) {
        List<JsonObject> defs = catDefs();
        for (int i = page * 8; i < Math.min(defs.size(), page * 8 + 8); i++) {
            JsonObject f = defs.get(i);
            int y = 92 + (i - page * 8) * 24, id = NetClient.i(f, "id", 0), st = NetClient.i(f, "state", 0);
            if (id == catSel) { g.fill(14, y - 2, 386, y + 21, 0xFF161616); g.renderOutline(14, y - 2, 372, 23, alpha(TEXT, a)); }
            thumb(g, NetClient.s(f, "key", ""), 17, y, 19);
            String nm = NetClient.s(f, "name", ""), col = NetClient.s(f, "col", "");
            label(g, nm.length() > 18 ? nm.substring(0, 17) + "…" : nm, 42, y + 2, 1f, alpha(TEXT, a));
            String sub = KIND[Math.max(0, Math.min(3, NetClient.i(f, "kind", 0)))] + (made(f) ? " · DE " + NetClient.s(f, "maker", "").toUpperCase(java.util.Locale.ROOT) : col.isEmpty() ? "" : " · " + col);
            label(g, sub.length() > 28 ? sub.substring(0, 27) + "…" : sub, 42, y + 12, 0.8f, alpha(made(f) ? MADE : MUTED, a));
            if (made(f) && st != 1) label(g, MADE_STATE[Math.max(0, Math.min(3, st))] + (st == 0 ? " · " + NetClient.i(f, "made", 0) + " FABRICADAS" : ""), 172, y + 7, 0.8f, alpha(MADE_COL[Math.max(0, Math.min(3, st))], a));
        }
        if (defs.isEmpty()) body(g, catFind.isEmpty() && catCol.isEmpty() ? (catKind < 0 ? "Todavía no aprobaste ninguno: hacelos en CREAR STICKER." : "No hay de este tipo.") : "Nada con eso: probá otra búsqueda o colección.", 16, 96, alpha(MUTED, a));
        JsonObject sel = catSel < 0 ? null : def(catSel);
        if (sel != null && NetClient.b(sel, "gone")) sel = null;
        if (sel != null) {   // the one chosen
            boolean mk = made(sel);
            int st = NetClient.i(sel, "state", 0);
            card(g, 388, 58, 196, 252, a);
            g.fill(396, 66, 440, 110, 0xFF0C0C0C); g.renderOutline(396, 66, 44, 44, alpha(tint(sel), a));
            thumb(g, NetClient.s(sel, "key", ""), 398, 68, 40);
            String sub = KIND[Math.max(0, Math.min(3, NetClient.i(sel, "kind", 0)))] + " · " + (mk ? "DE " + NetClient.s(sel, "maker", "").toUpperCase(java.util.Locale.ROOT) + " · " + MADE_STATE[Math.max(0, Math.min(3, st))] : RAR_NAME[Math.max(0, Math.min(3, NetClient.i(sel, "rar", 0)))]);
            label(g, sub.length() > 30 ? sub.substring(0, 29) + "…" : sub, 446, 102, 0.8f, alpha(tint(sel), a));
            if (kindOfSel(sel) == 3) small(g, "Una remera se copia desde un borrador.", 458, 161, alpha(MUTED, a));
            boolean got = hold != null && NetClient.i(hold, "id", -1) == catSel;
            JsonArray hl = got ? NetClient.arr(hold, "l") : new JsonArray();
            int total = 0;
            for (var e : hl) total += NetClient.i(e.getAsJsonObject(), "n", 0);
            label(g, mk ? "FABRICADAS: " + (got ? NetClient.i(hold, "made", 0) : NetClient.i(sel, "made", 0)) : "QUIÉN LO SACÓ · " + (got ? String.valueOf(total) : "…"), 396, 180, 0.8f, alpha(MUTED, a));
            for (int i = 0; i < Math.min(5, hl.size()); i++) { JsonObject h = hl.get(i).getAsJsonObject(); body(g, NetClient.s(h, "who", "?"), 396, 192 + i * 10, alpha(TEXT, a)); String n = "×" + NetClient.i(h, "n", 0); body(g, n, 578 - font.width(ClientEvents.mono(n)), 192 + i * 10, alpha(SOFT, a)); }
            if (hl.size() > 5) small(g, "y " + (hl.size() - 5) + " más", 396, 242, alpha(MUTED, a));
            if (got && hl.isEmpty() && !mk) body(g, "Nadie todavía.", 396, 192, alpha(MUTED, a));
            if (got) small(g, "En venta en el mercado: " + NetClient.i(hold, "sale", 0) + " · encima (conectados): " + NetClient.i(hold, "carried", 0), 396, 248, alpha(SOFT, a));
            small(g, mk ? "Retirar borra sus copias (sin devolución)." : "Retirar devuelve cada compra y lo saca.", 396, 278, alpha(MUTED, a));
            return;
        }
        card(g, 388, 58, 196, 188, a);
        label(g, String.valueOf(RoomScreen.priceOf(cfgKind)), 414, 82, 1.3f, alpha(CYAN, a));
        if (a > 0.5f) ClientEvents.icon(g, RoomScreen.coinOf(cfgKind), 396, 80, 0.9f);
        label(g, "PROBABILIDAD (PESO DE CADA RAREZA)", 396, 108, 0.8f, alpha(MUTED, a));
        JsonArray odds = NetClient.arr(state, "odds");
        for (int r = 0; r < 4 && r < odds.size(); r++) { label(g, RAR_NAME[r], 396, 128 + r * 22, 0.8f, alpha(RAR[r], a)); label(g, odds.get(r).getAsString(), 444, 127 + r * 22, 1f, alpha(TEXT, a)); }
    }
    static int kindOfSel(JsonObject f) { return Math.max(0, Math.min(3, NetClient.i(f, "kind", 0))); }

    /** TALLER: a player's own designs. */
    void taller(GuiGraphics g, int mx, int my, float a) {
        int price = NetClient.i(state, "tlPrice", 500), copy = NetClient.i(state, "tlCopy", 25);
        if (!hasTaller()) {   // not bought yet: what it is
            card(g, 150, 62, 300, 196, a);
            label(g, "TALLER DE CREADOR", 166, 76, 1.3f, alpha(TEXT, a));
            String[] t = {"Hacé tus propios stickers, parches, colgantes y remeras", "con tus imágenes, y vendé las copias en el MERCADO.", "", "· Se usa desde tu casa: parado en tu parcela.", "· Cada diseño lo revisa el admin antes de salir.", "· Fabricar cada copia cuesta " + copy + " diamantes.", "· El precio de venta lo ponés vos. Sin comisión.", "· Lo tuyo va en verde: HECHO POR " + minecraft.player.getGameProfile().getName().toUpperCase(java.util.Locale.ROOT) + "."};
            for (int i = 0; i < t.length; i++) body(g, t[i], 166, 100 + i * 12, alpha(i == t.length - 1 ? MADE : SOFT, a));
            label(g, "SE COMPRA UNA SOLA VEZ", 200, 210, 0.8f, alpha(MUTED, a));
            return;
        }
        List<JsonObject> mine = myDefs();
        label(g, "MIS CREACIONES", 16, 62, 1f, alpha(TEXT, a));
        label(g, mine.size() + " DE " + Stickers.MAX_MADE, 112, 63, 0.8f, alpha(MUTED, a));
        JsonObject sel = null;
        for (int i = page * 7; i < Math.min(mine.size(), page * 7 + 7); i++) {
            JsonObject f = mine.get(i);
            int y = 82 + (i - page * 7) * 30, st = Math.max(0, Math.min(3, NetClient.i(f, "state", 0)));
            boolean on = NetClient.i(f, "id", 0) == tlSel, over = mx >= 16 && mx < 382 && my >= y && my < y + 28;
            g.fill(16, y, 382, y + 28, on ? 0xFF181818 : 0xFF101010);
            g.renderOutline(16, y, 366, 28, alpha(on ? TEXT : over ? SOFT : LINE, a));
            thumb(g, NetClient.s(f, "key", ""), 20, y + 2, 24);
            label(g, NetClient.s(f, "name", ""), 52, y + 5, 1f, alpha(TEXT, a));
            label(g, KIND[kindOfSel(f)] + (st == 0 ? " · " + NetClient.i(f, "made", 0) + " FABRICADAS" : ""), 52, y + 16, 0.8f, alpha(MUTED, a));
            label(g, MADE_STATE[st], 376 - width(MADE_STATE[st], 0.8f), y + 10, 0.8f, alpha(MADE_COL[st], a));
        }
        for (JsonObject f : mine) if (NetClient.i(f, "id", 0) == tlSel) sel = f;
        if (mine.isEmpty()) { body(g, "Todavía no creaste nada.", 16, 88, alpha(MUTED, a)); body(g, "Tocá + NUEVO DISEÑO: elegís qué es, subís tu imagen y la mandás a revisión.", 16, 100, alpha(MUTED, a)); }
        card(g, 388, 58, 196, 204, a);
        if (sel == null) { body(g, mine.isEmpty() ? "Acá vas a fabricar las copias." : "Elegí un diseño de la lista.", 396, 70, alpha(MUTED, a)); }
        else {
            int st = Math.max(0, Math.min(3, NetClient.i(sel, "state", 0)));
            g.fill(446, 66, 526, 146, 0xFF0C0C0C); g.renderOutline(446, 66, 80, 80, alpha(MADE, a));
            thumb(g, NetClient.s(sel, "key", ""), 450, 70, 72);
            String nm = NetClient.s(sel, "name", "");
            label(g, nm, 486 - width(nm, 1.2f) / 2, 152, 1.2f, alpha(TEXT, a));
            label(g, MADE_STATE[st], 486 - width(MADE_STATE[st], 0.8f) / 2, 168, 0.8f, alpha(MADE_COL[st], a));
            if (st == 0) {
                label(g, "COPIAS", 396, 192, 0.8f, alpha(MUTED, a));
                String n = String.valueOf(tlN);
                label(g, n, 445 - width(n, 1.3f) / 2, 207, 1.3f, alpha(TEXT, a));
                small(g, copy + " diamantes cada una", 500, 209, alpha(SOFT, a));
            } else body(g, st == 1 ? "Lo está mirando el admin." : st == 2 ? "No fue aprobado." : "El admin lo retiró.", 396, 192, alpha(SOFT, a));
        }
        if (sel != null && NetClient.i(sel, "state", 0) == 0) small(g, "Van a tu inventario. Para venderlas: MERCADO.", 396, 268, alpha(SOFT, a));
        if (!NetClient.b(state, "tlHome")) body(g, "El taller se usa desde tu casa: parate en tu parcela.", 104, 290, alpha(AMBER, a));
    }

    /** Every kind of thing you gave stickers to, as the next one you make will come out. */
    /** DISEÑOS: the things in your chests at home that can be a design: {x, y, z, chest slot, the thing}. */
    static final List<Object[]> HOME = new ArrayList<>();
    static boolean atHome;
    static int homeAt;
    static void home(JsonObject o) {
        HOME.clear(); atHome = NetClient.b(o, "home");
        for (var e : NetClient.arr(o, "l")) {
            JsonObject c = e.getAsJsonObject();
            try {
                ItemStack st = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse(NetClient.s(c, "id", "minecraft:air"))));
                Stickers.write(st, net.minecraft.nbt.TagParser.parseTag("{l:" + NetClient.s(c, "l", "[]") + "}").getList("l", 10));
                HOME.add(new Object[]{NetClient.i(c, "x", 0), NetClient.i(c, "y", 0), NetClient.i(c, "z", 0), NetClient.i(c, "cs", 0), st});
            } catch (Exception ex) { }
        }
    }
    static boolean designable(ItemStack st) { return Stickers.designable(st); }
    /** The designs, as things: one per kind. */
    static List<ItemStack> designs() {
        List<ItemStack> out = new ArrayList<>();
        JsonObject it = NetClient.obj(state, "items");
        if (it != null) for (var en : it.entrySet()) {
            try {
                ItemStack st = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse(en.getKey())));
                Stickers.write(st, net.minecraft.nbt.TagParser.parseTag("{l:" + en.getValue().getAsString() + "}").getList("l", 10));
                out.add(st);
            } catch (Exception ex) { }
        }
        return out;
    }
    // where things are on DISEÑOS: the designs on top, your inventory below left, your chests at home below right
    static int[] dRect(int n) { return new int[]{16 + n % 10 * 57, 76 + n / 10 * 54, 52, 52}; }
    static int[] iRect(int i) { return new int[]{16 + i % 9 * 21, 158 + i / 9 * 21 + (i >= 27 ? 4 : 0), 20, 20}; }
    static int[] hRect(int i) { return new int[]{224 + i % 12 * 21, 158 + i / 12 * 21, 20, 20}; }
    static boolean in(int[] r, double mx, double my) { return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]; }

    /** DISEÑOS: a slot for each thing and each of its materials. What you put in one, every one of those you craft comes out like. */
    static final Object[][] GROUPS = {
        {"ESPADA", Items.WOODEN_SWORD, Items.STONE_SWORD, Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD},
        {"PICO", Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE},
        {"HACHA", Items.WOODEN_AXE, Items.STONE_AXE, Items.IRON_AXE, Items.DIAMOND_AXE, Items.NETHERITE_AXE},
        {"ARCO", Items.BOW}, {"BALLESTA", Items.CROSSBOW}, {"TRIDENTE", Items.TRIDENT},
        {"CASCO", Items.LEATHER_HELMET, Items.CHAINMAIL_HELMET, Items.IRON_HELMET, Items.DIAMOND_HELMET, Items.NETHERITE_HELMET},
        {"PECHERA", Items.LEATHER_CHESTPLATE, Items.CHAINMAIL_CHESTPLATE, Items.IRON_CHESTPLATE, Items.DIAMOND_CHESTPLATE, Items.NETHERITE_CHESTPLATE},
        {"PANTALONES", Items.LEATHER_LEGGINGS, Items.CHAINMAIL_LEGGINGS, Items.IRON_LEGGINGS, Items.DIAMOND_LEGGINGS, Items.NETHERITE_LEGGINGS},
        {"BOTAS", Items.LEATHER_BOOTS, Items.CHAINMAIL_BOOTS, Items.IRON_BOOTS, Items.DIAMOND_BOOTS, Items.NETHERITE_BOOTS},
        {"ESCUDO", Items.SHIELD}, {"ÉLITROS", Items.ELYTRA}, {"CAÑA DE PESCAR", Items.FISHING_ROD}, {"MAZA", Items.MACE},
        {"BARCOS", Items.OAK_BOAT, Items.SPRUCE_BOAT, Items.BIRCH_BOAT, Items.JUNGLE_BOAT, Items.ACACIA_BOAT, Items.DARK_OAK_BOAT},
        {"MESA DE CRAFTEO", Items.CRAFTING_TABLE}};   // (the minecarts: not any more)
    static int[] gRect(int k) { return new int[]{16 + k % 4 * 142, 58 + k / 4 * 32, 138, 31}; }   // (five rows: they end above TUS SKINS)
    static int[] sRect(int k, int n) { int[] r = gRect(k); return new int[]{r[0] + 4 + n * 22, r[1] + 10, 20, 20}; }
    static int[] kRect(int i) { return new int[]{16 + i % 26 * 22, 232 + i / 26 * 22, 20, 20}; }
    /** Where that kind of thing has its slot: {group, place}, or null. */
    static int[] slotOf(net.minecraft.world.item.Item it) {
        for (int k = 0; k < GROUPS.length; k++) for (int n = 1; n < GROUPS[k].length; n++) if (GROUPS[k][n] == it) return new int[]{k, n - 1};
        return null;
    }
    /** Yours to change: nobody else made it. */
    /** A loose copy of a design of your own from the workshop (approved): it can go to the market. */
    static boolean myCopy(ItemStack st) {
        var t = Stickers.data(st);
        if (st.isEmpty() || !t.contains(Stickers.STICKER)) return false;
        JsonObject f = def(t.getCompound(Stickers.STICKER).getInt("i"));
        return f != null && NetClient.b(f, "mine") && NetClient.i(f, "state", 0) == 0;
    }
    static boolean mine(ItemStack st) {
        String o = Stickers.data(st).getString("network_owner");
        var pl = net.minecraft.client.Minecraft.getInstance().player;
        return o.isEmpty() || pl != null && o.equals(pl.getGameProfile().getName());
    }
    /** Your skins: what you carry and what is in your chests at home, with stickers, that has a slot: {thing, inventory slot or -1, the chest's entry}. */
    List<Object[]> skins() {
        List<Object[]> out = new ArrayList<>();
        for (int i = 0; i < 36 && out.size() < 52; i++) { ItemStack st = inv(i); if (designable(st) && mine(st) && slotOf(st.getItem()) != null) out.add(new Object[]{st, i, null}); }
        for (int i = 0; i < HOME.size() && atHome && out.size() < 52; i++) { ItemStack st = (ItemStack) HOME.get(i)[4]; if (slotOf(st.getItem()) != null) out.add(new Object[]{st, -1, HOME.get(i)}); }
        return out;
    }
    /** The skin in the hand (being carried to its slot), and what was last said about one that got there. */
    static Object[] drag;
    static String doneName = "";
    static long doneAt;
    /** The slot being filled: its item, or null. */
    static net.minecraft.world.item.Item pickFor;
    static String id(net.minecraft.world.item.Item it) { return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).toString(); }
    /** The best rarity among the stickers on it (-1: none). */
    static int best(ItemStack st) {
        int b = -1;
        for (var e : Stickers.data(st).getList(Stickers.TAG, 10)) { JsonObject f = def(((CompoundTag) e).getInt("i")); if (f != null) b = Math.max(b, NetClient.i(f, "rar", 0)); }
        return b;
    }
    static final int[] VACIAR = {140, 228, 120, 16}, CERRAR = {380, 228, 70, 16};
    void fakeBtn(GuiGraphics g, int[] r, String s, int c, int mx, int my, float a) {
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], in(r, mx, my) ? 0xFF262626 : 0xFF161616);
        g.renderOutline(r[0], r[1], r[2], r[3], alpha(in(r, mx, my) ? TEXT : c, a));
        label(g, s, r[0] + (r[2] - width(s, 0.9f)) / 2, r[1] + 5, 0.9f, alpha(TEXT, a));
    }
    static int[] pRect(int i) { return new int[]{150 + i % 9 * 32, 130 + i / 9 * 32, 28, 28}; }

    void items(GuiGraphics g, float a, int mx, int my) {
        if (homeAt == 0) { homeAt = 1; NetClient.send("stHome", null); }
        long now = Util.getMillis();
        java.util.Map<String, ItemStack> ds = new java.util.HashMap<>();
        for (ItemStack d : designs()) ds.put(id(d.getItem()), d);
        ItemStack hover = ItemStack.EMPTY;
        for (int k = 0; k < GROUPS.length; k++) {
            int[] r = gRect(k);
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], alpha(0xFF0E0E0E, a));
            g.renderOutline(r[0], r[1], r[2], r[3], alpha(LINE, a));
            label(g, (String) GROUPS[k][0], r[0] + 5, r[1] + 3, 0.7f, alpha(TEXT, a));
            for (int n = 1; n < GROUPS[k].length; n++) {
                var it = (net.minecraft.world.item.Item) GROUPS[k][n];
                int[] s = sRect(k, n - 1);
                ItemStack d = ds.get(id(it));
                int b = d == null ? -1 : best(d), c = b < 0 ? LINE : RAR[Math.min(3, b)];   // coloured by the best sticker on it
                boolean over = in(s, mx, my) && pickFor == null;
                g.fill(s[0], s[1], s[0] + 20, s[1] + 20, b < 0 ? 0xFF0A0A0A : alpha(c & 0x00FFFFFF | 0x40000000, a));
                g.renderOutline(s[0], s[1], 20, 20, alpha(over ? TEXT : c, a));
                g.renderItem(d != null ? d : new ItemStack(it), s[0] + 2, s[1] + 2);
                if (d == null) g.fill(s[0] + 1, s[1] + 1, s[0] + 19, s[1] + 19, 0xA00A0A0A);   // empty: the plain one, faint
                if (over) hover = d != null ? d : new ItemStack(it);
            }
        }
        label(g, "TUS SKINS  ·  LO QUE LLEVÁS Y LO DE LOS COFRES DE TU CASA", 16, 220, 0.8f, alpha(TEXT, a));
        List<Object[]> sk = skins();
        for (int i = sk.size(); i < 52; i++) { int[] r = kRect(i); g.fill(r[0], r[1], r[0] + 20, r[1] + 20, alpha(0xFF0A0A0A, a)); g.renderOutline(r[0], r[1], 20, 20, alpha(0xFF1E1E1E, a)); }   // the empty squares too
        for (int i = 0; i < sk.size(); i++) {
            int[] r = kRect(i);
            ItemStack st = (ItemStack) sk.get(i)[0];
            boolean over = in(r, mx, my) && drag == null && pickFor == null, held = drag != null && drag[0] == st;
            g.fill(r[0], r[1], r[0] + 20, r[1] + 20, sk.get(i)[2] != null ? 0xFF10141A : 0xFF1A1608);   // (from a chest: a bluish ground)
            g.renderOutline(r[0], r[1], 20, 20, alpha(over ? TEXT : RAR[Math.max(0, Math.min(3, best(st)))], a));
            if (!held) g.renderItem(st, r[0] + 2, r[1] + 2);
            if (over) hover = st;
        }

        if (drag != null) {   // carrying one: its slot calls for it, a line of dots runs there, and it says what will happen
            ItemStack st = (ItemStack) drag[0];
            int[] so = slotOf(st.getItem()), s = sRect(so[0], so[1]);
            float pulse = (now % 700) / 700f;
            int grow = Math.round(pulse * 6);
            g.pose().pushPose(); g.pose().translate(0, 0, 350);
            g.renderOutline(s[0] - 1, s[1] - 1, 22, 22, alpha(YELLOW, a));
            g.renderOutline(s[0] - 1 - grow, s[1] - 1 - grow, 22 + grow * 2, 22 + grow * 2, alpha(YELLOW, a * (1 - pulse)));
            float tx = s[0] + 10, ty = s[1] + 10, len = (float) Math.hypot(tx - mx, ty - my);
            for (float d = (now % 400) / 400f * 12; d < len - 12; d += 12) { float q = d / len; int px = Math.round(mx + (tx - mx) * q), py = Math.round(my + (ty - my) * q); g.fill(px - 1, py - 1, px + 1, py + 1, alpha(YELLOW, a * (0.3f + 0.7f * q))); }
            g.renderItem(st, mx - 8, my - 8);
            g.pose().popPose();
            String nm = st.getHoverName().getString().toUpperCase(java.util.Locale.ROOT);
            label(g, "SOLTALO EN EL CASILLERO QUE TITILA: CADA «" + nm + "» QUE CRAFTEES SE VA A VER ASÍ", 16, 296, 0.85f, alpha(YELLOW, a));
        }
        else if (now - doneAt < 6000) label(g, "LISTO: AHORA CADA «" + doneName + "» QUE CRAFTEES SE VE ASÍ. ES TUYO: OTROS PUEDEN USARLO, NO CAMBIARLO.", 16, 296, 0.85f, alpha(YELLOW, a));
        else body(g, "Arrastrá una skin a su casillero (o tocá el casillero): cada uno igual que craftees sale así, gratis.", 16, 296, alpha(MUTED, a));
        if (pickFor != null) {   // choosing what goes in that slot: yours of that kind, with stickers
            g.pose().pushPose(); g.pose().translate(0, 0, 300);
            g.fill(130, 96, 460, 250, 0xF0080808);
            g.renderOutline(130, 96, 330, 154, alpha(TEXT, a));
            label(g, new ItemStack(pickFor).getHoverName().getString().toUpperCase(java.util.Locale.ROOT), 140, 104, 1f, alpha(TEXT, a));
            body(g, "Los tuyos con stickers (encima o en los cofres de tu casa):", 140, 116, alpha(MUTED, a));
            int n = 0;
            for (Object[] o : chooser()) {
                ItemStack st = (ItemStack) o[0];
                int[] r = pRect(n++);
                int b = best(st);
                g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], 0xFF141414);
                g.renderOutline(r[0], r[1], r[2], r[3], alpha(in(r, mx, my) ? TEXT : RAR[Math.max(0, Math.min(3, b))], a));
                g.renderItem(st, r[0] + 6, r[1] + 6);
                if (in(r, mx, my)) hover = st;
            }
            if (n == 0) { body(g, "No tenés ninguno con stickers.", 140, 134, alpha(SOFT, a)); body(g, atHome ? "Pegale stickers en ITEMS y volvé." : "Si está en un cofre, vení a tu casa.", 140, 146, alpha(MUTED, a)); }
            var it = pickFor;   // its two buttons, drawn here so they sit on the panel
            if (designs().stream().anyMatch(d -> d.is(it))) fakeBtn(g, VACIAR, "VACIAR CASILLERO", RED, mx, my, a);
            fakeBtn(g, CERRAR, "CERRAR", LINE, mx, my, a);
            g.pose().popPose();
        }
        if (!hover.isEmpty() && drag == null) {   // the thing under the mouse, big and turning, with its stickers
            String nm = hover.getHoverName().getString().toUpperCase(java.util.Locale.ROOT);
            // (0.74.2) what was added to it, one line each in its rarity's colour: the more it carries, the more it shows
            List<Object[]> extra = new ArrayList<>();
            var added = Stickers.data(hover).getList(Stickers.TAG, 10);
            for (int i = 0; i < added.size() && extra.size() < 6; i++) { CompoundTag c = added.getCompound(i); JsonObject f = def(c.getInt("i")); if (f != null) extra.add(new Object[]{c.getString("k"), KIND[Math.max(0, Math.min(3, NetClient.i(f, "kind", 0)))] + " · " + NetClient.s(f, "name", "?").toUpperCase(java.util.Locale.ROOT), RAR[Math.max(0, Math.min(3, NetClient.i(f, "rar", 0)))]}); }
            List<String> notes = new ArrayList<>();
            if (added.size() > extra.size()) notes.add("+ " + (added.size() - extra.size()) + " MÁS");
            String owner = data(hover).getString("network_owner");
            if (!owner.isEmpty()) notes.add("CRAFTEADO POR " + owner.toUpperCase(java.util.Locale.ROOT));
            if (hover.isEnchanted()) notes.add("ENCANTADO");
            int more = (added.isEmpty() ? 0 : 12) + extra.size() * 14 + notes.size() * 10 + (extra.isEmpty() && notes.isEmpty() ? 0 : 4);
            int bw = Math.max(110, width(nm, 0.9f) + 12);
            for (Object[] x : extra) bw = Math.max(bw, width((String) x[1], 0.8f) + 30);
            for (String x : notes) bw = Math.max(bw, width(x, 0.7f) + 12);
            int bx = Math.min(mx + 14, VW - 16 - bw), by = Math.max(40, Math.min(my - 130, VH - 12 - 124 - more));
            g.pose().pushPose(); g.pose().translate(0, 0, 400);
            g.fill(bx, by, bx + bw, by + 124 + more, 0xF0080808);
            g.renderOutline(bx, by, bw, 124 + more, alpha(RAR[Math.max(0, Math.min(3, best(hover)))], a));
            label(g, nm, bx + 6, by + 6, 0.9f, alpha(TEXT, a));
            int ey = by + 122;
            if (!added.isEmpty()) { label(g, added.size() + (added.size() == 1 ? " AGREGADO" : " AGREGADOS"), bx + 6, ey, 0.7f, alpha(MUTED, a)); ey += 12; }
            for (Object[] x : extra) {
                g.fill(bx + 4, ey, bx + 6, ey + 12, alpha((int) x[2], a));
                if (!((String) x[0]).isEmpty()) thumb(g, (String) x[0], bx + 9, ey, 12);
                label(g, (String) x[1], bx + 25, ey + 3, 0.8f, alpha((int) x[2], a));
                ey += 14;
            }
            for (String x : notes) { label(g, x, bx + 6, ey + 1, 0.7f, alpha(SOFT, a)); ey += 10; }
            g.pose().popPose();
            spin(g, hover, bx + bw / 2f, by + 70, 62);
        }
    }

    /** A thing in 3D, turning, its stickers on it: size is how many units across it is drawn. */
    /** Any thing turning in 3D with its stickers (as the bench shows it): a block as a cube, a sword flat. */
    static void turning(GuiGraphics g, ItemStack st, float cx, float cy, float size, long now) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        var model = mc.getItemRenderer().getModel(st, mc.level, null, 0);
        StickerFx.Surf sf = StickerFx.surf(st, model);
        g.flush();
        var ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 600);
        float s = sf == null || sf.flat() ? size * 1.4f : size;
        ps.scale(s, -s, s);
        ps.mulPose(Axis.XP.rotation(0.35f));
        ps.mulPose(Axis.YP.rotation(now / 900f));
        if (sf == StickerFx.SHIELD) ps.translate(0.5f, 0.5f, 0.5f);
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        mc.getItemRenderer().renderStatic(st, st.is(Items.TRIDENT) ? ItemDisplayContext.GUI : ItemDisplayContext.NONE, 0xF000F0, OverlayTexture.NO_OVERLAY, ps, g.bufferSource(), mc.level, 0);
        g.flush();
        ps.popPose();
    }
    void spin(GuiGraphics g, ItemStack st, float cx, float cy, float size) {
        g.flush();
        var ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 600);
        ps.scale(size, -size, size);
        ps.mulPose(Axis.XP.rotation(0.3f));
        ps.mulPose(Axis.YP.rotation(Util.getMillis() / 700f));
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        minecraft.getItemRenderer().renderStatic(st, ItemDisplayContext.FIXED, 0xF000F0, OverlayTexture.NO_OVERLAY, ps, g.bufferSource(), minecraft.level, 0);
        g.flush();
        ps.popPose();
    }

    /** In the chooser: yours of the slot's kind, carried or in a chest at home: {thing, inventory slot or -1, the chest's entry}. */
    List<Object[]> chooser() {
        List<Object[]> out = new ArrayList<>();
        if (pickFor == null) return out;
        for (Object[] o : skins()) if (((ItemStack) o[0]).is(pickFor) && out.size() < 18) out.add(o);
        return out;
    }

    void purchases(GuiGraphics g, float a) {
        JsonArray log = NetClient.arr(state, "log");
        var fmt = java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(java.time.ZoneId.systemDefault());
        for (int i = page * 10; i < Math.min(log.size(), page * 10 + 10); i++) {
            JsonObject c = log.get(i).getAsJsonObject(), f = def(NetClient.i(c, "id", 0));
            int y = 64 + (i - page * 10) * 22;
            boolean back = NetClient.b(c, "back");
            if (f != null) thumb(g, NetClient.s(f, "key", ""), 16, y - 1, 18);
            label(g, "#" + NetClient.i(c, "n", 0) + "  " + NetClient.s(c, "who", ""), 40, y + 4, 1f, alpha(back ? MUTED : TEXT, a));
            label(g, f == null ? (NetClient.s(c, "prize", "").isEmpty() ? "?" : NetClient.s(c, "prize", "").toUpperCase()) : NetClient.s(f, "name", ""), 180, y + 4, 1f, alpha(f == null ? MUTED : tint(f), a));
            label(g, NetClient.i(c, "price", 0) + " ◆", 350, y + 4, 1f, alpha(CYAN, a));
            label(g, fmt.format(java.time.Instant.ofEpochMilli(NetClient.l(c, "at", 0))), 400, y + 4, 1f, alpha(MUTED, a));
        }
        if (log.isEmpty()) body(g, "Nadie abrió una cápsula todavía.", 16, 70, alpha(MUTED, a));
    }

    /** The admin's sticker maker: a picture cut to a shape, a white edge, blocky or sharp, and effects painted by hand. */
    /** A border colour to pick. */
    static final class EdgeSwatch extends net.minecraft.client.gui.components.Button {
        final int c; final boolean on;
        EdgeSwatch(int x, int y, int sz, int c, String name, boolean on, Runnable r) { super(x, y, sz, 13, Component.literal(name), b -> r.run(), DEFAULT_NARRATION); this.c = c; this.on = on; setTooltip(net.minecraft.client.gui.components.Tooltip.create(ClientEvents.vt(name))); }
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            int x = getX(), y = getY();
            g.fill(x, y, x + width, y + height, 0xFF000000 | c);
            g.renderOutline(x, y, width, height, on ? TEXT : isHovered() ? SOFT : LINE);
            if (on) g.renderOutline(x - 1, y - 1, width + 2, height + 2, RED);
        }
    }

    static final class Maker {
        static final int N = 256, CX = 16, CY = 62, CS = 200;
        static final ResourceLocation PREVIEW = ResourceLocation.fromNamespaceAndPath("network", "sticker_preview"), PREVIEW_LIGHT = ResourceLocation.fromNamespaceAndPath("network", "sticker_preview_light");
        static DynamicTexture lightTex;
        static String pendingLight = "";
        static int[] src, base = new int[N * N], out = new int[N * N];
        static final byte[] mask = new byte[N * N];
        static int sw, sh, shape, border = 8, pixel, brush, bsize = 12, rar, kind, edge, tol = 48;
        /** Where you are: 0 what it is, 1 its picture, 2 how it looks, 3 its name and out to the shop (-1: not started). */
        static int step = -1;
        /** The finer tools, out of the way until asked for. */
        static boolean more;
        /** A player at the bench (not the owner): what comes out waits to be looked at, and has no rarity. */
        static boolean player, fromTaller;
        /** The owner changing the picture of one already in the shop (its id), instead of making a new one. */
        static int editing;
        /** A clean bench. */
        static void fresh() { src = null; orig = null; undo.clear(); name = ""; kind = 0; rar = 0; step = 0; editing = 0; more = false; }
        static boolean tee() { return kind == 3 && step != 0; }
        static final String[] STEPS = {"1 QUÉ ES", "2 IMAGEN", "3 AJUSTAR", "4 TERMINAR"};
        static final String[][] WHAT = {{"Se pega en items, cubos,", "cofres y la notebook."}, {"Va cosido en la mochila", "y en la ropa."}, {"Cuelga de la mochila,", "de un cubo o del pantalón."}, {"Una prenda entera:", "corte, tela y estampas."}};
        static void steps(GuiGraphics g, int x, float a) { for (int k = 0; k < 4; k++) { label(g, STEPS[k], x, 65, 0.8f, alpha(k == step ? TEXT : k < step ? SOFT : MUTED, a)); x += Math.round(width(STEPS[k], 0.8f)) + 7; } }
        static void labels(GuiGraphics g, float a) {
            if (step == 2) { label(g, more ? "FORMA Y DEFINICIÓN" : "FORMA", 226, 81, 0.8f, alpha(MUTED, a)); label(g, "COLOR DEL BORDE", 226, 138, 0.8f, alpha(MUTED, a)); label(g, more ? "PINCEL DE EFECTOS" : "EFECTO", 226, 167, 0.8f, alpha(MUTED, a)); }
            else { label(g, "NOMBRE", 226, 82, 0.8f, alpha(MUTED, a)); if (!player) label(g, "RAREZA", 226, 116, 0.8f, alpha(MUTED, a)); label(g, "ES UN " + KIND[kind] + (player ? ". Lo revisa el admin antes de salir." : editing > 0 ? ". Los ya entregados no cambian." : ". Al aprobarlo sale a la tienda."), 226, 184, 0.8f, alpha(MUTED, a)); if (player) label(g, "HECHO POR VOS: va en verde, sin rareza.", 226, 116, 0.8f, alpha(MADE, a)); }
        }
        /** The picture as it came, and the steps back (each before a cut of the background). */
        static int[] orig;
        static final java.util.ArrayDeque<int[]> undo = new java.util.ArrayDeque<>();
        /** Any holographic part painted (the shirt has none). */
        static boolean anyHolo() { if (kind == 3) return false; for (byte b : mask) if (b == 2) return true; return false; }
        /** Where a point of the canvas falls on the picture itself: {x, y, picture pixels per canvas pixel}. */
        static float[] onSrc(double mx, double my) {
            int m = border + 2;
            float inner = N - 2 * m, side = Math.min(sw, sh) / zoom;
            float px = (float) ((mx - CX) / CS * N), py = (float) ((my - CY) / CS * N);
            return new float[]{sw / 2f + ox + ((px - m + 0.5f) / inner - 0.5f) * side, sh / 2f + oy + ((py - m + 0.5f) / inner - 0.5f) * side, side / inner};
        }
        static void keep() { undo.push(src.clone()); while (undo.size() > 12) undo.removeLast(); }
        static void cutOut() { shape = 3; dirtyBase = true; }   // what was taken away stays away: the sticker follows the picture's outline
        static boolean near(int a, int b) { int dr = (a >> 16 & 255) - (b >> 16 & 255), dg = (a >> 8 & 255) - (b >> 8 & 255), db = (a & 255) - (b & 255); return dr * dr + dg * dg + db * db <= tol * tol; }
        /** The magic wand: takes away the colour at (sx, sy) and everything like it joined to it. */
        static void wand(int sx, int sy) {
            if (sx < 0 || sy < 0 || sx >= sw || sy >= sh || (src[sy * sw + sx] >>> 24) == 0) return;
            keep();
            fill(new int[]{sy * sw + sx}, src[sy * sw + sx]);
            cutOut();
        }
        static void fill(int[] seeds, int seedCol) {
            boolean[] seen = new boolean[sw * sh];
            int[] q = new int[sw * sh];
            int h = 0, t = 0;
            for (int s0 : seeds) if (!seen[s0]) { seen[s0] = true; q[t++] = s0; }
            while (h < t) {
                int i = q[h++], x = i % sw, y = i / sw, c = src[i];
                if ((c >>> 24) != 0 && !near(c, seedCol)) continue;
                src[i] = 0;
                if (x > 0 && !seen[i - 1]) { seen[i - 1] = true; q[t++] = i - 1; }
                if (x < sw - 1 && !seen[i + 1]) { seen[i + 1] = true; q[t++] = i + 1; }
                if (y > 0 && !seen[i - sw]) { seen[i - sw] = true; q[t++] = i - sw; }
                if (y < sh - 1 && !seen[i + sw]) { seen[i + sw] = true; q[t++] = i + sw; }
            }
        }
        /** The background on its own: from every edge, the colour of the corners and what is like it. */
        static void autoBg() {
            if (src == null) return;
            keep();
            int[] corners = {src[0], src[sw - 1], src[(sh - 1) * sw], src[sh * sw - 1]};
            for (int c : corners) {
                if ((c >>> 24) == 0) continue;
                java.util.List<Integer> seeds = new java.util.ArrayList<>();
                for (int x = 0; x < sw; x++) { if (near(src[x], c)) seeds.add(x); if (near(src[(sh - 1) * sw + x], c)) seeds.add((sh - 1) * sw + x); }
                for (int y = 0; y < sh; y++) { if (near(src[y * sw], c)) seeds.add(y * sw); if (near(src[y * sw + sw - 1], c)) seeds.add(y * sw + sw - 1); }
                fill(seeds.stream().mapToInt(Integer::intValue).toArray(), c);
            }
            cutOut();
        }
        /** The eraser: rubs the picture out under the brush. */
        static void rub(double mx, double my) {
            float[] p = onSrc(mx, my);
            float r = bsize * p[2];
            for (int y = (int) Math.max(0, p[1] - r); y <= Math.min(sh - 1, p[1] + r); y++) for (int x = (int) Math.max(0, p[0] - r); x <= Math.min(sw - 1, p[0] + r); x++)
                if ((x - p[0]) * (x - p[0]) + (y - p[1]) * (y - p[1]) <= r * r) src[y * sw + x] = 0;
            cutOut();
        }
        static final int[] EDGES = {0xFFFFFF, 0x0E0E0E, 0xFF1F3D, 0xFFD23F, 0x00E5FF, 0x53FC18, 0x9B4DFF};
        static float zoom = 1, ox, oy;
        static boolean dirtyBase, dirtyOut;
        static String name = "", pendingKey = "";
        static DynamicTexture tex;

        static boolean over(double mx, double my) { return mx >= CX && mx < CX + CS && my >= CY && my < CY + CS; }

        static void open(java.nio.file.Path p) {
            try {
                Images.Decoded d = Images.decodeRaw(java.nio.file.Files.readAllBytes(p));
                src = d.frames()[0].clone(); orig = src.clone(); undo.clear(); sw = d.w(); sh = d.h(); zoom = 1; ox = oy = 0;
                java.util.Arrays.fill(mask, (byte) 0);
                dirtyBase = true;
            } catch (Exception e) {
                NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "STICKERS", e.getMessage() == null ? "No se pudo abrir la imagen." : e.getMessage()));
            }
        }

        /** Left button: paint (or rub out) the effect under the brush. */
        static void touch(double mx, double my, int b) {
            if (b != 0 || brush == 0) return;
            if (brush == 5) { float[] p = onSrc(mx, my); wand((int) p[0], (int) p[1]); return; }
            if (brush == 6) { if (undo.isEmpty() || dragFrom != Util.getMillis() / 400) { keep(); dragFrom = Util.getMillis() / 400; } rub(mx, my); return; }
            int px = (int) ((mx - CX) / CS * N), py = (int) ((my - CY) / CS * N);
            for (int y = Math.max(0, py - bsize); y <= Math.min(N - 1, py + bsize); y++) for (int x = Math.max(0, px - bsize); x <= Math.min(N - 1, px + bsize); x++)
                if ((x - px) * (x - px) + (y - py) * (y - py) <= bsize * bsize) mask[y * N + x] = (byte) (brush == 4 ? 0 : brush);
            dirtyOut = true;
        }

        static int sample(float x, float y) {
            if (x < 0 || y < 0 || x >= sw || y >= sh) return 0;
            return src[(int) y * sw + (int) x];
        }

        /** The picture in its shape, blocky if asked, with its white edge. */
        static void bakeBase() {
            int m = border + 2;
            float inner = N - 2 * m, side = Math.min(sw, sh) / zoom;
            int[] cut = new int[N * N];
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                float u = (x - m + 0.5f) / inner, v = (y - m + 0.5f) / inner;
                if (u < 0 || u >= 1 || v < 0 || v >= 1) continue;
                float su = u, sv = v;
                if (pixel > 0) { su = ((int) (u * pixel) + 0.5f) / pixel; sv = ((int) (v * pixel) + 0.5f) / pixel; }
                int s = sample(sw / 2f + ox + (su - 0.5f) * side, sh / 2f + oy + (sv - 0.5f) * side);
                float du = Math.abs(su - 0.5f), dv = Math.abs(sv - 0.5f), rr = 0.18f;
                boolean in = switch (shape) {
                    case 1 -> du * du + dv * dv <= 0.25f;
                    case 2 -> du <= 0.5f - rr || dv <= 0.5f - rr || (du - 0.5f + rr) * (du - 0.5f + rr) + (dv - 0.5f + rr) * (dv - 0.5f + rr) <= rr * rr;
                    case 3 -> (s >>> 24) > 127;
                    default -> true;
                };
                if (!in) continue;
                int al = s >>> 24;   // over white paper, so a cut-out picture still makes a whole sticker
                int r = ((s >> 16 & 255) * al + 255 * (255 - al)) / 255, gr = ((s >> 8 & 255) * al + 255 * (255 - al)) / 255, bl = ((s & 255) * al + 255 * (255 - al)) / 255;
                cut[y * N + x] = shape == 3 ? s | 0xFF000000 : 0xFF000000 | r << 16 | gr << 8 | bl;
            }
            System.arraycopy(cut, 0, base, 0, N * N);
            for (int y = 0; border > 0 && y < N; y++) for (int x = 0; x < N; x++) {
                if (cut[y * N + x] != 0) continue;
                edge:
                for (int dy = -border; dy <= border; dy++) for (int dx = -border; dx <= border; dx++) {
                    int xx = x + dx, yy = y + dy;
                    if (dx * dx + dy * dy <= border * border && xx >= 0 && yy >= 0 && xx < N && yy < N && cut[yy * N + xx] != 0) { base[y * N + x] = 0xFF000000 | EDGES[edge]; break edge; }
                }
            }
        }

        static int mix(int c, int to, float t) {
            int r = (int) ((c >> 16 & 255) + ((to >> 16 & 255) - (c >> 16 & 255)) * t), g = (int) ((c >> 8 & 255) + ((to >> 8 & 255) - (c >> 8 & 255)) * t), b = (int) ((c & 255) + ((to & 255) - (c & 255)) * t);
            return 0xFF000000 | r << 16 | g << 8 | b;
        }

        static int lum(int c) { return ((c >> 16 & 255) * 3 + (c >> 8 & 255) * 6 + (c & 255)) / 10; }

        /** The printing effects, where they were painted: relief, holographic, gloss. */
        static void bakeOut() {
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                int i = y * N + x, c = base[i];
                if ((c >>> 24) != 0) switch (mask[i]) {
                    case 1 -> { int d = (int) ((lum(base[Math.max(0, y - 1) * N + Math.max(0, x - 1)]) - lum(base[Math.min(N - 1, y + 1) * N + Math.min(N - 1, x + 1)])) * 1.4f); c = d > 0 ? mix(c, 0xFFFFFFFF, Math.min(1, d / 255f)) : mix(c, 0xFF000000, Math.min(1, -d / 255f)); }
                    case 2 -> c = mix(c, 0xFFE4EAF0, 0.16f);   // holographic (0.72.1): a little silver under it; its colours are light, on top, where the brush went (see light)
                    case 3 -> c = mix(c, 0xFFFFFFFF, (x - y + 512) % 64 < 14 ? 0.55f : 0.08f);
                    default -> { }
                }
                out[i] = c;
            }
            if (lightTex == null) { lightTex = new DynamicTexture(N, N, true); net.minecraft.client.Minecraft.getInstance().getTextureManager().register(PREVIEW_LIGHT, lightTex); }
            NativeImage li = lightTex.getPixels();
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) { int i = y * N + x; li.setPixelRGBA(x, y, x == 0 || y == 0 || x == N - 1 || y == N - 1 || mask[i] != 2 ? 0 : (out[i] >>> 24) << 24 | 0xFFFFFF); }   // where it shines: white where the brush went
            lightTex.upload();
            if (tex == null) { tex = new DynamicTexture(N, N, true); net.minecraft.client.Minecraft.getInstance().getTextureManager().register(PREVIEW, tex); }
            NativeImage img = tex.getPixels();
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) { int c = x == 0 || y == 0 || x == N - 1 || y == N - 1 ? 0 : out[y * N + x]; img.setPixelRGBA(x, y, (c & 0xFF00FF00) | (c >> 16 & 0xFF) | (c & 0xFF) << 16); }   // (its outer ring clear: what hangs over a face's squares shows nothing)
            tex.upload();
            tex.bind();   // not repeated past its edges (on a block it showed again round itself, 0.72.1)
            com.mojang.blaze3d.platform.GlStateManager._texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_S, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
            com.mojang.blaze3d.platform.GlStateManager._texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_T, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
        }

        static void draw(GuiGraphics g, StickerScreen sc, float a) {
            steps(g, step < 2 ? 16 : 226, a);
            if (step == 0) {
                label(g, "¿QUÉ VAS A CREAR?", 16, 80, 1f, alpha(TEXT, a));
                for (int k = 0; k < 4; k++) { sc.small(g, WHAT[k][0], 18 + k * 143, 146, alpha(SOFT, a)); sc.small(g, WHAT[k][1], 18 + k * 143, 156, alpha(SOFT, a)); }
                return;
            }
            if (step == 1) {
                label(g, "ELEGÍ LA IMAGEN DE TU " + KIND[kind], 16, 80, 1f, alpha(TEXT, a));
                g.renderOutline(16, 96, 568, 150, alpha(LINE, a));
                String t = src == null ? "o soltá un PNG o una imagen acá" : "Ya hay una imagen cargada: seguí, o elegí otra.";
                body(g, t, 300 - sc.font.width(ClientEvents.mono(t)) / 2, 176, alpha(MUTED, a));
                return;
            }
            for (int y = 0; y < 10; y++) for (int x = 0; x < 10; x++) g.fill(CX + x * 20, CY + y * 20, CX + x * 20 + 20, CY + y * 20 + 20, (x + y) % 2 == 0 ? 0xFF1C1C1C : 0xFF121212);
            g.renderOutline(CX - 1, CY - 1, CS + 2, CS + 2, alpha(LINE, a));
            if (src == null) { body(g, "Soltá un PNG o una imagen acá.", CX + 20, CY + 94, alpha(MUTED, a)); return; }
            if (dirtyBase) { bakeBase(); dirtyBase = false; dirtyOut = true; }
            if (dirtyOut) { bakeOut(); dirtyOut = false; }
            RenderSystem.enableBlend();
            g.blit(PREVIEW, CX, CY, CS, CS, 0, 0, N, N, N, N);
            if (anyHolo()) {   // a light running over it, as the holographic parts will shine in the game
                long t = Util.getMillis();
                for (int i = 0; i < 3; i++) { int bx = CX + Math.floorMod((int) (t / 9) - i * 110, CS + 140) - 70; g.fill(Math.max(CX, bx), CY, Math.min(CX + CS, bx + 16), CY + CS, 0x18FFFFFF); }
            }
            if (step == 2) body(g, brush == 5 ? "varita: tocá el fondo para sacarlo" : brush == 6 ? "goma: pasala por lo que querés sacar" : "rueda: zoom · botón derecho: mover", CX, CY + CS + 30, alpha(MUTED, a));
            // on what it will go on, in 3D, turning: the sticker on its front
            Object on = tryOn(sc);
            label(g, "ASÍ QUEDA", 396, 64, 1f, alpha(TEXT, a));
            long now = Util.getMillis();
            if (on instanceof String what) {   // the notebook, the backpack or the shirt: drawn as they are, with it on
                label(g, what, 418, 252, 0.8f, alpha(SOFT, a));
                labels(g, a);
                
                g.flush();
                var ps = g.pose();
                ps.pushPose();
                float turn = (float) Math.sin(now / 1400.0) * 0.6f;
                com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
                switch (what) {
                    case "NOTEBOOK" -> { ps.translate(484, 175, 200); ps.scale(160, 160, -160); ps.mulPose(Axis.XP.rotation(-0.35f)); ps.mulPose(Axis.YP.rotation(turn + 0.3f)); ps.translate(0, 3.2f / 16, 0);
                        Laptop.show(ps, g.bufferSource(), 0xF000F0, new Object[][]{{"#preview", 0.5f, 0.5f, 0f, -7, 0, 0, 1f}}); }
                    case "MOCHILA" -> { ps.translate(484, 150, 200); ps.scale(190, 190, -190); ps.mulPose(Axis.XP.rotation(-0.25f)); ps.mulPose(Axis.YP.rotation(turn + (float) Math.PI + 0.4f)); ps.translate(0, -6f / 16, -3.5f / 16);
                        Backpack.show(ps, g.bufferSource(), 0xF000F0, new Object[][]{{"#preview", 0.5f, kind == 2 ? 0.95f : 0.5f, 0f, -7, 1, kind}}); }
                    default -> { ps.translate(484, 160, 200); ps.scale(200, 200, -200); ps.mulPose(Axis.XP.rotation(-0.15f)); ps.mulPose(Axis.YP.rotation(turn + 0.4f)); ps.translate(0, -6f / 16, 0);
                        Uniform.show3d(ps, g.bufferSource(), "", new Object[][]{{"#preview", 0.3f, 0.25f, 0f, -7, 10, 1}}); }
                }
                g.flush();
                com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
                ps.popPose();
                return;
            }
            ItemStack st = (ItemStack) on;
            String nm = st.getHoverName().getString().toUpperCase(java.util.Locale.ROOT);
            label(g, nm.length() > 20 ? nm.substring(0, 19) + "…" : nm, 418, 252, 0.8f, alpha(SOFT, a));
            labels(g, a);
            
            var mc = net.minecraft.client.Minecraft.getInstance();
            var model = mc.getItemRenderer().getModel(st, mc.level, null, 0);
            StickerFx.Surf sf = StickerFx.surf(st, model);
            g.flush();
            var ps = g.pose();
            ps.pushPose();
            ps.translate(484, 160, 200);
            float turn = held ? spin : (float) Math.sin(now / 1400.0) * 0.7f + 0.5f;   // (held: it stays still while you move the sticker)
            if (!held) spin = turn;
            boolean thing = ThingView.is(st);
            if (thing) { float k = ThingView.scale(st) * 0.7f; ps.scale(k, k, -k); ps.mulPose(Axis.XP.rotation(-0.2f)); ps.mulPose(Axis.YP.rotation(turn - 0.5f)); ThingView.frame(ps, st); }
            else {
                float s = sf == null || sf.flat() ? 130 : 88;
                ps.scale(s, -s, s);
                ps.mulPose(Axis.XP.rotation(0.35f));
                ps.mulPose(Axis.YP.rotation(turn));
                if (sf == StickerFx.SHIELD) ps.translate(0.5f, 0.5f, 0.5f);
            }
            ps.pushPose();
            if (!thing) { ps.translate(-0.5f, -0.5f, -0.5f); if (StickerFx.chest(st)) StickerFx.chestBox(ps); }   // (the thing's own space, as stickers are put in it)
            seenAt = new Matrix4f(ps.last().pose()); seenSurf = thing ? ThingView.surf(st) : sf; seenThing = thing ? st : null;
            ps.popPose();
            boolean legs = thing && ThingView.armor(st) && (ThingView.slot(st) == net.minecraft.world.entity.EquipmentSlot.LEGS || ThingView.slot(st) == net.minecraft.world.entity.EquipmentSlot.FEET);
            if (seenOf != st.getItem()) { seenOf = st.getItem(); pf = 0; pu = legs ? 0.25f : 0.5f; pv = 0.5f; }   // (another thing: the sticker back in its middle)
            StickerFx.ghostOn = st; StickerFx.ghost = sf == null && !thing ? null : new Object[]{"#preview", pf, pu, pv, 0f};
            if (thing) { com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory(); var onL = ThingView.with(st, StickerFx.ghost, 1f); onL.getCompound(onL.size() - 1).putInt("i", -7); ThingView.show(ps, g.bufferSource(), st, onL, 0xF000F0); }
            else { com.mojang.blaze3d.platform.Lighting.setupFor3DItems(); mc.getItemRenderer().renderStatic(st, st.is(Items.TRIDENT) ? ItemDisplayContext.GUI : ItemDisplayContext.NONE, 0xF000F0, OverlayTexture.NO_OVERLAY, ps, g.bufferSource(), mc.level, 0); }
            g.flush();
            com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
            if (sf != null || thing) sc.small(g, "Arrastrá el sticker sobre el objeto para moverlo.", 396, 238, alpha(SOFT, a));
            StickerFx.ghostOn = null; StickerFx.ghost = null;
            ps.popPose();
        }

        /** What the sticker is tried on: ◀ ▶ go through some things and whatever you carry. */
        static int tryAt;
        static long dragFrom;
        /** The sticker on the thing it is tried on (ASÍ QUEDA): where it sits, moved by dragging it there. */
        static float pu = 0.5f, pv = 0.5f, spin;
        static int pf;
        static boolean held;
        static net.minecraft.world.item.Item seenOf;
        static Matrix4f seenAt;
        static StickerFx.Surf seenSurf;
        static ItemStack seenThing;
        static boolean overTry(double mx, double my) { return mx >= 396 && mx < 584 && my >= 76 && my < 236; }
        /** The mouse on the tried thing: the sticker goes there. */
        static boolean moveTo(double mx, double my) {
            if (seenAt == null || seenSurf == null) return false;
            Matrix4f inv = new Matrix4f(seenAt).invert();
            float[] h = StickerFx.pick(inv.transformPosition(new Vector3f((float) mx, (float) my, 5000)), inv.transformDirection(new Vector3f(0, 0, -1)), seenSurf);
            if (h == null) return false;
            StickerFx.fit(seenSurf, h, 0);
            if (seenThing != null) h = ThingView.kept(seenThing, h);
            pf = (int) h[0]; pu = h[1]; pv = h[2];
            return true;
        }
        /** Only what this kind goes on: a sticker on the notebook, weapons, tools, armour and blocks; a patch on the backpack and the shirt; a charm on the backpack and a cube. */
        static List<Object> tries(StickerScreen sc) {
            List<Object> l = new ArrayList<>();
            if (kind == 1) { l.add("MOCHILA"); l.add("REMERA"); return l; }
            if (kind == 2) { l.add("MOCHILA"); l.add(new ItemStack(Items.STONE)); return l; }
            l.add("NOTEBOOK");
            for (var it : new net.minecraft.world.item.Item[]{Items.DIAMOND_SWORD, Items.DIAMOND_PICKAXE, Items.IRON_AXE, Items.BOW, Items.DIAMOND_CHESTPLATE, Items.SHIELD, Items.OAK_BOAT, Items.CHEST, Items.STONE, Items.OAK_PLANKS}) l.add(new ItemStack(it));
            return l;
        }
        static Object tryOn(StickerScreen sc) { List<Object> l = tries(sc); return l.get(Math.floorMod(tryAt, l.size())); }

        /** Approved: the picture goes to the server, and when it has it, into the capsule. */
        static void approve() {
            try {
                java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(N, N, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                bi.setRGB(0, 0, N, N, out, 0, N);
                java.nio.file.Path tmp = java.nio.file.Files.createTempFile("network-sticker", ".png");
                javax.imageio.ImageIO.write(bi, "png", tmp.toFile());
                pendingLight = "";
                if (anyHolo()) {   // where it shines goes first, as its own picture
                    int[] lp = new int[N * N];
                    for (int i = 0; i < N * N; i++) lp[i] = mask[i] == 2 ? (out[i] >>> 24) << 24 | 0xFFFFFF : 0;
                    java.awt.image.BufferedImage lb = new java.awt.image.BufferedImage(N, N, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    lb.setRGB(0, 0, N, N, lp, 0, N);
                    java.nio.file.Path lt = java.nio.file.Files.createTempFile("network-sticker-luz", ".png");
                    javax.imageio.ImageIO.write(lb, "png", lt.toFile());
                    pendingLight = Images.importFile(lt);
                    java.nio.file.Files.deleteIfExists(lt);
                    Images.upload(pendingLight);
                }
                pendingKey = Images.importFile(tmp);
                java.nio.file.Files.deleteIfExists(tmp);
                Images.upload(pendingKey);
            } catch (Exception e) {
                NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "STICKERS", e.getMessage() == null ? "No se pudo guardar el sticker." : e.getMessage()));
            }
        }

        static void uploaded(String key) {
            if (!key.equals(pendingKey)) return;
            pendingKey = "";
            boolean holo = false;
            for (byte b : mask) if (b == 2 && kind != 3) { holo = true; break; }
            if (editing > 0 && !player) { NetClient.send("stDef", Map.of("id", editing, "key", key, "holo", holo)); editing = 0; tab = CATALOGO; return; }
            NetClient.send("stAdd", Map.of("key", key, "name", name, "rar", rar, "holo", holo, "kind", kind, "player", player, "lk", pendingLight));
            if (player) { fresh(); tab = TALLER; stamp++; }   // (back to your list: it shows there, waiting)
        }
    }
}
