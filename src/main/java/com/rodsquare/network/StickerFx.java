package com.rodsquare.network;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

/**
 * Draws stickers on things and on the world's blocks, and finds where a click lands on a thing. A sticker lies on a
 * face (of a flat thing: front or back; of a block: any of the six; of a shield: its front) and is cut to it: on a flat
 * thing only the squares its drawing fills take it, so nothing hangs in the air. Smoothed, not blocky.
 */
public final class StickerFx extends RenderType {
    private StickerFx() { super("network_sticker_ctor", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false, () -> { }, () -> { }); }

    static final Function<ResourceLocation, RenderType> HD = Util.memoize(t -> RenderType.create("network_sticker", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1024, true, false,
        RenderType.CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER).setTextureState(new TextureStateShard(t, true, false))
            .setTransparencyState(NO_TRANSPARENCY).setCullState(NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(true)));

    /** A sticker's side, in the thing's own units (a thing is one across): small on weapons, tools and armour; bigger on blocks and shields. */
    static final float SMALL = 0.12f, BIG = 0.38f;
    /** Refunded purchases: their stickers are not drawn. */
    static final Set<Integer> REVOKED = new HashSet<>();
    /** The stickers on each person's notebook: {key, x, y, rot, id, face}. */
    static final Map<UUID, Object[][]> NOTEBOOKS = new HashMap<>();
    /** And on each person's backpack: patches and charms, the same shape plus their kind at [6]. */
    static final Map<UUID, Object[][]> BAGS = new HashMap<>();
    /** And the shirt each one wears (one entry, or none). */
    static final Map<UUID, Object[][]> SHIRTS = new HashMap<>(), PANTS = new HashMap<>();
    /** The notebook's keys: a colour each player picks (bits 5-7 of their look). Red is the first. */
    static final int[] KEYCOLS = {0xFF1F3D, 0x2F7BFF, 0x53FC18, 0x9B4DFF, 0xFFD23F, 0x00E5FF, 0xF2F4F4, 0xFF8A1F};
    static final String[] KEYNAMES = {"ROJO", "AZUL", "VERDE", "VIOLETA", "AMARILLO", "CIAN", "BLANCO", "NARANJA"};
    static int keyCol(UUID u) { return KEYCOLS[(LOOKS.getOrDefault(u, 1) >> 5) & 7]; }
    /** The clasp of your own backpack: a colour of its own, not the notebook's. */
    /** Each one's skin under the clothes: {colour or -1 (then the tone of their look), texture (0 plain, 1 freckles)}. */
    static final Map<UUID, int[]> SKINS = new HashMap<>();
    /** Each one's notebook: {shell, keyboard} (NbStyle). */
    static final Map<UUID, int[]> NBSTYLE = new HashMap<>();
    /** Each one's name's look (NameStyle). */
    static final Map<UUID, Integer> NAMESTYLE = new HashMap<>();
    static int[] nbStyle(UUID u) { return NBSTYLE.getOrDefault(u, new int[]{0, 0}); }
    static int claspCol(UUID u) { return KEYCOLS[(LOOKS.getOrDefault(u, 1) >> 10) & 7]; }
    /** The shop's backpacks each one owns, and the setup (1..5) on the one they wear. */
    static final Map<UUID, int[]> BAGS_OWNED = new HashMap<>();
    static int bagPreset = 1;
    /** And how each looks under it: the tone of the arms, the hood up or down (see Stickers.look). */
    static final Map<UUID, Integer> LOOKS = new HashMap<>();
    /** The bought backpack each player wears over their own (0: none). */
    static final Map<UUID, Integer> BAGM = new HashMap<>();
    /** The ones on blocks of the world you are in: place -> {key, face, x, y, rot, wear, purchase}. */
    static final Map<Long, Object[][]> WORLD = new HashMap<>();
    /** A double chest's own stickers, by half (they show only while the two are joined; then the halves' own hide). */
    static final Map<Long, Object[][]> DBL = new HashMap<>();
    static int wver;
    static void put(com.google.gson.JsonObject o) {
        long k = new BlockPos(NetClient.i(o, "x", 0), NetClient.i(o, "y", 0), NetClient.i(o, "z", 0)).asLong();
        var l = NetClient.arr(o, "l"); var d = NetClient.arr(o, "d");
        if (l.isEmpty()) WORLD.remove(k); else WORLD.put(k, StickerScreen.world(l));
        if (d.isEmpty()) DBL.remove(k); else DBL.put(k, StickerScreen.world(d));
        wver++;
    }
    /** The lid's turn about its hinge (the back, 9 of 14 up the box), for a chest facing that way. */
    static void lidTurn(PoseStack ps, Direction facing, float deg) {
        float a = switch (facing) { case SOUTH -> 180; case EAST -> -90; case WEST -> 90; default -> 0; };   // the back of a chest facing north is to the south (+z)
        float h = 9 / 14f;
        ps.translate(0.5f, 0, 0.5f); ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(a)); ps.translate(-0.5f, 0, -0.5f);
        ps.translate(0, h, 1); ps.mulPose(com.mojang.math.Axis.XP.rotationDegrees(deg)); ps.translate(0, -h, -1);
        ps.translate(0.5f, 0, 0.5f); ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-a)); ps.translate(-0.5f, 0, -0.5f);
    }

    static boolean chest(ItemStack st) { return st.getItem() instanceof net.minecraft.world.item.BlockItem bi && bi.getBlock() instanceof net.minecraft.world.level.block.ChestBlock; }
    /** A chest is a little smaller than a block: 14 of 16 wide and tall, set in from the sides. */
    static void chestBox(PoseStack ps) { ps.translate(1 / 16f, 0, 1 / 16f); ps.scale(14 / 16f, 14 / 16f, 14 / 16f); }
    /** The one being placed, shown on the thing the notebook is looking at: {key, face, x, y, rot}. */
    /** Set before a sticker is drawn: a holographic one shimmers, its colours running over it. */
    static boolean shine;
    /** The second pass over a sticker, added on top as light: 1 holographic (colours that run as you move), 2 a gloss (a bright band sliding over, like vinyl). 0: the picture itself. */
    static int pass;
    /** A holographic sticker's picture -> where it shines (the brushed part). The older ones have none: all of them shines. */
    static final Map<String, String> LIGHTS = new HashMap<>();
    static RenderType light(String key) {
        if (key.equals("#preview")) return RenderType.eyes(StickerScreen.Maker.PREVIEW_LIGHT);
        String lk = LIGHTS.get(key);
        if (lk != null) { Images.Img li = Images.get(lk); return li == null ? null : RenderType.eyes(Images.texture(li, 0, 0, 1, 1)); }
        Images.Img img = Images.get(key);
        return img == null ? null : RenderType.eyes(Images.texture(img, 0, 0, 1, 1));
    }
    static boolean holo(int id) { if (id == -7) return StickerScreen.Maker.anyHolo(); var d = StickerScreen.def(id); return d != null && NetClient.b(d, "holo"); }
    static ItemStack ghostOn;
    static Object[] ghost;

    // a block's faces, seen from outside: where its top-left corner is, which way is right, which way is down, which way it faces
    static final float[][] O = Stickers.FO, U = Stickers.FU, V = Stickers.FV;
    static final float[][] N = {{0, 0, 1}, {0, 0, -1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
    static final long[] FULL = {-1L, -1L, -1L, -1L};
    static final Map<Item, long[]> MASKS = new HashMap<>();
    static final Map<AbstractTexture, Boolean> SMOOTH = new java.util.WeakHashMap<>();

    /** Where a thing takes stickers: its faces, which of each face's 16 x 16 squares are there, and the sticker's size on it. */
    record Surf(float[][] o, float[][] u, float[][] v, float[][] n, long[] mask, float size, boolean flat) {
        float su(int f) { return size / (Math.abs(u[f][0]) + Math.abs(u[f][1]) + Math.abs(u[f][2])); }
        float sv(int f) { return size / (Math.abs(v[f][0]) + Math.abs(v[f][1]) + Math.abs(v[f][2])); }
    }

    static final Surf CUBE = new Surf(O, U, V, N, FULL, BIG, false);
    /** A double chest as one box, 30 x 14 x 14 sixteenths: its front faces +z, it runs on along +x (see dframe). Stickers cross the middle. */
    /** From the RIGHT half's block space to DCHEST's: turned to face the way the chest does, set in a sixteenth. */
    static void dframe(PoseStack ps, Direction facing) {
        ps.translate(0.5f, 0, 0.5f); ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-facing.toYRot())); ps.translate(-0.5f, 0, -0.5f);
        ps.translate(1 / 16f, 0, 1 / 16f);
    }
    /** The stickers on a double chest (pose: DCHEST's space). */
    static void dstickers(PoseStack ps, MultiBufferSource buf, int light, Object[][] l, float lid, Direction facing, PoseStack.Pose base, Set<RenderType> used) {
        for (int i = 0; i < l.length; i++) {
            int f = Math.max(0, Math.min(5, (Integer) l[i][1]));
            RenderType rt = REVOKED.contains((Integer) l[i][6]) ? null : type((String) l[i][0]);
            if (rt == null) continue;
            boolean h = holo((Integer) l[i][7]);
            for (int ps2 = 0; ps2 < 2; ps2++) {
                RenderType use = ps2 == 0 ? rt : light((String) l[i][0]);
                if (use == null) break;
                if (used != null) used.add(use);
                pass = ps2 == 0 ? 0 : h ? 1 : 2;
                shine = h && ps2 == 0;
                box(ps.last(), buf.getBuffer(use), new int[]{light, light, light, light, light, light}, DCHEST, f, (Float) l[i][2], (Float) l[i][3], (Float) l[i][4], 0.004f + i * 0.0012f + ps2 * 0.002f, l[i].length > 5 ? (Float) l[i][5] : 0);   // folded round its edges and corners
            }
            pass = 0; shine = false;
        }
    }
    /** A double chest as one box, 30 x 14 x 14 sixteenths: its front faces +z, the long side runs +x (from its right half on). Faces as CUBE's. */
    static final Surf DCHEST;
    static {
        float w = 30 / 16f, h = 14 / 16f;
        float[][] o = new float[6][3], u = new float[6][3], v = new float[6][3];
        for (int f = 0; f < 6; f++) for (int k = 0; k < 3; k++) { float sc = k == 0 ? w : h; o[f][k] = O[f][k] * sc; u[f][k] = U[f][k] * sc; v[f][k] = V[f][k] * sc; }
        DCHEST = new Surf(o, u, v, N, FULL, BIG * 14 / 16f, false);
    }
    /** From the right half's block to the double's own box (lid already turned, if it is). */
    static void dchestFrame(PoseStack ps, Direction facing) {
        ps.translate(0.5f, 0, 0.5f); ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-facing.toYRot())); ps.translate(-0.5f, 0, -0.5f);
        ps.translate(1 / 16f, 0, 1 / 16f);
    }
    // a shield's front, as the game draws it in the thing's own space: 12 x 22 sixteenths, two in front of the middle
    static final Surf SHIELD = new Surf(new float[][]{{-0.375f, 0.6875f, 0.125f}}, new float[][]{{0.75f, 0, 0}}, new float[][]{{0, -1.375f, 0}}, new float[][]{{0, 0, 1}}, FULL, BIG, false);

    /** The flat drawing of a thing (a trident's and a spyglass's are another model in the hand). */
    static BakedModel model(ItemStack st) {
        Minecraft mc = Minecraft.getInstance();
        return st.is(Items.TRIDENT) || st.is(Items.SPYGLASS) ? mc.getItemRenderer().getItemModelShaper().getItemModel(st) : mc.getItemRenderer().getModel(st, mc.level, null, 0);
    }

    static Surf surf(ItemStack st, BakedModel m) {
        if (st.getItem() instanceof ShieldItem) return SHIELD;
        if (chest(st)) return CUBE;
        if (m.isCustomRenderer()) return null;
        if (m.isGui3d()) return CUBE;
        long[] mask = MASKS.computeIfAbsent(st.getItem(), k -> {
            long[] bits = new long[4];
            Set<Object> seen = new HashSet<>();
            for (var q : m.getQuads(null, null, net.minecraft.util.RandomSource.create(0))) {
                var c = q.getSprite().contents();
                if (!seen.add(c)) continue;
                for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++)
                    if (!c.isTransparent(0, x * c.width() / 16, y * c.height() / 16)) bits[(y * 16 + x) >> 6] |= 1L << ((y * 16 + x) & 63);
            }
            return bits;
        });
        return new Surf(new float[][]{{0, 1, 0.5f + 1 / 32f}, {1, 1, 0.5f - 1 / 32f}}, U, V, N, mask, SMALL, true);
    }

    /** Square i (from the left, seen from outside), j (from the top) of a face. On the back of a flat thing the drawing is the other way round. */
    static boolean filled(Surf s, int f, int i, int j) {
        if (i < 0 || j < 0 || i > 15 || j > 15) return false;
        int b = j * 16 + (f == 1 && s.flat ? 15 - i : i);
        return (s.mask[b >> 6] >> (b & 63) & 1) != 0;
    }

    static RenderType type(String key) {
        if (key.equals("#preview")) return HD.apply(StickerScreen.Maker.PREVIEW);   // the one being made, in CREAR STICKER
        Images.Img img = Images.get(key);
        if (img == null) return null;
        ResourceLocation rl = Images.texture(img, 0, 0, 1, 1);
        AbstractTexture t = Minecraft.getInstance().getTextureManager().getTexture(rl);
        if (SMOOTH.put(t, true) == null) {   // smoothed wherever it is drawn, and past its edge: nothing (a clear border)
            t.setFilter(true, false);
            com.mojang.blaze3d.platform.GlStateManager._texParameter(3553, 10242, 33069);
            com.mojang.blaze3d.platform.GlStateManager._texParameter(3553, 10243, 33069);
        }
        return HD.apply(rl);
    }

    static final Map<String, ResourceLocation> TEES = new HashMap<>();
    static final Map<String, Integer> TEE_SIZE = new HashMap<>();

    /**
     * A garment's picture (the shirt unfolded, see TeeMaker) as a shirt seen from the front, on a square: the body's
     * front in the middle, each sleeve's front beside it as long as the sleeve is (none on a sleeveless one). Null if the
     * picture is not a garment.
     */
    /** In the city, a player who chose to hide their armour is drawn in their clothes: for everyone, them included. */
    public static boolean noArmor(net.minecraft.world.entity.LivingEntity e) {
        var mc = Minecraft.getInstance();
        return e instanceof net.minecraft.world.entity.player.Player pl && mc.level != null && mc.level.dimension() == Plots.WORLD && (LOOKS.getOrDefault(pl.getUUID(), 1) & 16) != 0;
    }
    static final java.util.Set<String> TEE_DARK = new java.util.HashSet<>();
    static ResourceLocation tee(String key) {
        ResourceLocation have = TEES.get(key);
        if (have != null) return have;
        Images.Img img = Images.get(key);
        if (img == null) return null;
        int[] inf = Uniform.info(img);
        if (inf == null) return null;
        boolean nw = inf[0] == 1;
        int S = img.w / (nw ? 56 : 40);
        if (S < 1) return null;
        int[] px = img.argb[0];
        int armR = 28 * S, armL = (nw ? 44 : 28) * S;
        int rows = 0;   // how long the sleeves are: rows of the arm's front that have cloth
        for (int r = 0; r < 12; r++) { int y = (4 + r) * S + S / 2; if (((px[y * img.w + armR + 2 * S] >>> 24) & 255) > 0) rows = r + 1; }
        int N = 16 * S, top = 2 * S;
        com.mojang.blaze3d.platform.NativeImage out = new com.mojang.blaze3d.platform.NativeImage(N, N, true);
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) out.setPixelRGBA(x, y, 0);
        java.util.function.IntBinaryOperator at = (x, y) -> px[y * img.w + x];
        for (int y = 0; y < 12 * S; y++) for (int x = 0; x < 8 * S; x++) put(out, 4 * S + x, top + y, at.applyAsInt(4 * S + x, 4 * S + y));   // the body
        for (int y = 0; y < rows * S; y++) for (int x = 0; x < 4 * S; x++) {
            put(out, x, top + y, at.applyAsInt(armR + x, 4 * S + y));   // the right sleeve, on the left as you look at it
            put(out, 12 * S + x, top + y, at.applyAsInt(nw ? armL + x : armL + 4 * S - 1 - x, 4 * S + y));   // the left one (in the old pictures both share one: mirrored)
        }
        var tex = new net.minecraft.client.renderer.texture.DynamicTexture(out);
        ResourceLocation rl = ResourceLocation.fromNamespaceAndPath("network", "tee/" + Integer.toHexString(key.hashCode()));
        Minecraft.getInstance().getTextureManager().register(rl, tex);
        TEES.put(key, rl);
        TEE_SIZE.put(key, N);
        long lum = 0; int cnt = 0;   // a dark shirt gets a white glow behind it in the slots (black on black is lost)
        for (int y = 0; y < 12 * S; y += Math.max(1, S)) for (int x = 0; x < 8 * S; x += Math.max(1, S)) { int c = at.applyAsInt(4 * S + x, 4 * S + y); if ((c >>> 24) > 100) { lum += (c >> 16 & 255) * 3 + (c >> 8 & 255) * 6 + (c & 255); cnt++; } }
        if (cnt > 0 && lum / cnt / 10 < 60) TEE_DARK.add(key);
        return rl;
    }
    static void put(com.mojang.blaze3d.platform.NativeImage out, int x, int y, int c) { out.setPixelRGBA(x, y, (c & 0xFF00FF00) | (c >> 16 & 0xFF) | (c & 0xFF) << 16); }

    static final ResourceLocation CAPSULE = ResourceLocation.fromNamespaceAndPath("network", "capsule_dyn");
    static boolean capsuleReady;

    /** The capsule's picture, painted here. */
    static RenderType capsule() {
        if (!capsuleReady) {
            NativeImage img = new NativeImage(32, 32, true);
            for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {   // a red ball with the NETWORK square on it, lit from the top left
                float dx = x - 15.5f, dy = y - 15.5f, d = (float) Math.hypot(dx, dy);
                if (d > 14) { img.setPixelRGBA(x, y, 0); continue; }
                float l = Math.max(0, Math.min(1, 1 - (float) Math.hypot(dx + 5, dy + 5) / 24));
                int r = (int) (120 + 135 * l), gr = (int) (10 + 40 * l), b = (int) (26 + 50 * l);
                float mx = Math.abs(dx - 2), my = Math.abs(dy - 2), m = Math.max(mx, my);
                if (d > 12.6f) { r = 14; gr = 14; b = 14; }
                else if (m <= 1.5f) { r = 255; gr = 31; b = 61; }
                else if (m <= 3.5f) { r = 14; gr = 14; b = 14; }
                else if (m <= 5.5f) { r = 244; gr = 244; b = 242; }
                else if (Math.hypot(dx + 7, dy + 8) < 2.2f) { r = 255; gr = 214; b = 220; }
                img.setPixelRGBA(x, y, 0xFF000000 | b << 16 | gr << 8 | r);   // ABGR
            }
            Minecraft.getInstance().getTextureManager().register(CAPSULE, new DynamicTexture(img));
            capsuleReady = true;
        }
        return RenderType.entityCutoutNoCull(CAPSULE);
    }

    /** A capsule and a loose sticker are drawn as themselves, not as the paper they are underneath. True when it did. */
    public static boolean icon(ItemStack st, ItemDisplayContext ctx, boolean left, PoseStack ps, MultiBufferSource buf, int light, BakedModel model) {
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd != null && cd.getUnsafe().getInt(Stickers.BAGSKIN) > 0 && Geo.item(st, ctx, left, ps, buf, light, model)) return true;   // a backpack taken out: the backpack, not its leather
        if (cd == null || !cd.contains(Stickers.STICKER) && !cd.contains(Stickers.CAPSULE)) return false;
        String sk = cd.getUnsafe().getCompound(Stickers.STICKER).getString("k");
        ResourceLocation teeRl = cd.contains(Stickers.CAPSULE) ? null : tee(sk);   // a shirt: drawn as a shirt
        RenderType rt = cd.contains(Stickers.CAPSULE) ? capsule() : teeRl != null ? HD.apply(teeRl) : type(sk);
        if (rt == null) return false;   // (its picture is still coming: the paper, meanwhile)
        ps.pushPose();
        model.applyTransform(ctx, ps, left);
        ps.translate(-0.5f, -0.5f, -0.5f);
        if (teeRl != null && ctx == ItemDisplayContext.GUI && TEE_DARK.contains(sk)) {   // a soft white light behind a dark shirt
            VertexConsumer gl = buf.getBuffer(RenderType.lightning());
            var m = ps.last().pose();
            float c = 0.5f, r = 0.62f, z = 0.5f - 0.05f;
            for (int k = 0; k < 16; k++) {
                double a0 = k * Math.PI / 8, a1 = (k + 1) * Math.PI / 8;
                gl.addVertex(m, c, c, z).setColor(0x90FFFFFF); gl.addVertex(m, c, c, z).setColor(0x90FFFFFF);
                gl.addVertex(m, c + r * (float) Math.cos(a1), c + r * (float) Math.sin(a1), z).setColor(0x00FFFFFF);
                gl.addVertex(m, c + r * (float) Math.cos(a0), c + r * (float) Math.sin(a0), z).setColor(0x00FFFFFF);
            }
        }
        VertexConsumer vc = buf.getBuffer(rt);
        float[][] o = {{0, 1, 0.5f + 0.004f}, {1, 1, 0.5f - 0.004f}};
        shine = cd.contains(Stickers.STICKER) && holo(cd.getUnsafe().getCompound(Stickers.STICKER).getInt("i"));
        for (int f = 0; f < 2; f++) face(ps.last(), vc, light, o[f], U[f], V[f], N[f], CUBE, f, 0.5f, 0.5f, 1, 1, 0, 0, 0);
        shine = false;
        ps.popPose();
        return true;
    }

    static int[] six(int l) { return new int[]{l, l, l, l, l, l}; }

    public static void item(ItemStack st, ItemDisplayContext ctx, PoseStack ps, MultiBufferSource buf, int light, BakedModel model) {
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        boolean g = st == ghostOn && ghost != null, has = cd != null && cd.contains(Stickers.TAG);
        if (!g && !has) return;
        if (ArmorStickers.onBody(st) && !g && !(Minecraft.getInstance().screen instanceof StickerScreen)) return;   // armour: they are on the figure wearing it (only the sticker bench shows them on the picture, to place them)
        Surf s = surf(st, model);
        if (s == null) return;
        boolean box = chest(st);
        if (box) { ps.pushPose(); chestBox(ps); }
        try { stuckOn(st, ctx, ps, buf, light, s, cd, g, has); } finally { if (box) ps.popPose(); }
    }

    static void stuckOn(ItemStack st, ItemDisplayContext ctx, PoseStack ps, MultiBufferSource buf, int light, Surf s, CustomData cd, boolean g, boolean has) {
        int n = 0, faces = s.o.length;
        if (has) {
            ListTag l = cd.getUnsafe().getList(Stickers.TAG, 10);
            for (; n < l.size(); n++) {
                CompoundTag c = l.getCompound(n);
                int f = Math.min(faces - 1, c.getInt("f"));
                if (ctx == ItemDisplayContext.GUI && s == CUBE) f = f == 0 ? 1 : f == 3 ? 2 : f == 5 ? 4 : f;   // in a slot three faces show: the ones on the hidden faces are shown on those
                RenderType rt = REVOKED.contains(c.getInt("p")) ? null : type(c.getString("k"));
                if (rt == null) continue;
                if (c.getInt("t") == 2) { shine = holo(c.getInt("i")); if (s == CUBE) charm(ps, buf, light, c.getString("k"), Math.min(5, c.getInt("f")), c.getFloat("x"), c.getFloat("y"), net.minecraft.Util.getMillis() / 50f, n); shine = false; continue; }   // a charm on a cube: it hangs from it
                boolean h = holo(c.getInt("i"));
                for (int ps2 = 0; ps2 < 2; ps2++) {   // the picture, then its light on top
                    RenderType use = ps2 == 0 ? rt : light(c.getString("k"));
                    if (use == null) break;
                    pass = ps2 == 0 ? 0 : h ? 1 : 2;
                    float lift = 0.002f + n * 0.0007f + ps2 * 0.0003f;
                    float sz = c.contains("s") ? c.getFloat("s") : 1;   // (0.72: its own size; the older ones have none)
                    if (s == CUBE) cube(ps.last(), buf.getBuffer(use), six(light), f, c.getFloat("x"), c.getFloat("y"), BIG * sz, c.getFloat("r"), lift, 0);
                    else face(ps.last(), buf.getBuffer(use), light, s.o[f], s.u[f], s.v[f], s.n[f], s, f, c.getFloat("x"), c.getFloat("y"), s.su(f) * sz, s.sv(f) * sz, c.getFloat("r"), lift, 0);
                }
                pass = 0;
            }
        }
        shine = false;
        if (g) {
            int f = Math.min(faces - 1, (Integer) ghost[1]);
            RenderType rt = type((String) ghost[0]);
            float gz = "#preview".equals(ghost[0]) ? 1 : StickerScreen.nbSize;   // (the one being set down: as big as chosen)
            if (rt != null && s == CUBE) cube(ps.last(), buf.getBuffer(rt), six(light), f, (Float) ghost[2], (Float) ghost[3], BIG * gz, (Float) ghost[4], 0.002f + n * 0.0007f, 0);
            else if (rt != null) face(ps.last(), buf.getBuffer(rt), light, s.o[f], s.u[f], s.v[f], s.n[f], s, f, (Float) ghost[2], (Float) ghost[3], s.su(f) * gz, s.sv(f) * gz, (Float) ghost[4], 0.002f + n * 0.0007f, 0);
            if (rt != null && "#preview".equals(ghost[0]) && StickerScreen.Maker.anyHolo()) {   // the one being made, holographic: its colours running, as it will be
                pass = 1;
                RenderType lr = light("#preview");
                if (s == CUBE) cube(ps.last(), buf.getBuffer(lr), six(light), f, (Float) ghost[2], (Float) ghost[3], BIG, (Float) ghost[4], 0.0026f + n * 0.0007f, 0);
                else face(ps.last(), buf.getBuffer(lr), light, s.o[f], s.u[f], s.v[f], s.n[f], s, f, (Float) ghost[2], (Float) ghost[3], s.su(f), s.sv(f), (Float) ghost[4], 0.0026f + n * 0.0007f, 0);
                pass = 0;
            }
        }
    }

    /** When not -1 and not shining: the colour every vertex gets (a patch's thickness is drawn darker). */
    static int tint = -1;

    /**
     * A charm on a block's face f at (x, y): under a ceiling block it hangs straight down from the point, on a side it
     * hangs down along the face, on top it stands up. A thread and the picture, swaying a little. Pose: the block's space.
     */
    static void charm(PoseStack ps, MultiBufferSource buf, int light, String key, int f, float x, float y, float age, int i) {
        RenderType rt = type(key);
        if (rt == null) return;
        float[] o = O[f], u = U[f], v = V[f], n = N[f];
        ps.pushPose();
        float off = n[1] < -0.5f ? 0.005f : 0.004f;   // under a block it hangs free; on top or on a side it lies against the block
        ps.translate(o[0] + u[0] * x + v[0] * y + n[0] * off, o[1] + u[1] * x + v[1] * y + n[1] * off, o[2] + u[2] * x + v[2] * y + n[2] * off);
        if (n[1] > 0.5f) {   // on top: lying on it, flat, as a charm put down on a table
            ps.mulPose(com.mojang.math.Axis.YP.rotation(i * 1.9f + x * 3));
            ps.mulPose(com.mojang.math.Axis.XP.rotationDegrees(90));
        } else if (n[1] == 0) ps.mulPose(com.mojang.math.Axis.YP.rotation((float) Math.atan2(n[0], n[2])));   // on a side: hanging down against it, still
        else {   // under: hanging free, turning slowly and swaying
            ps.mulPose(com.mojang.math.Axis.YP.rotation((float) Math.sin(age * 0.02f + i * 1.7f) * 0.7f));
            ps.mulPose(com.mojang.math.Axis.ZP.rotation((float) Math.sin(age * 0.06f + i) * 0.09f));
            ps.mulPose(com.mojang.math.Axis.XP.rotation((float) Math.cos(age * 0.05f + i * 2.3f) * 0.08f));
        }
        var pose = ps.last();
        float w = 0.008f, len = n[1] < -0.5f ? 0.22f : 0.1f, h = 0.26f;
        var th = buf.getBuffer(RenderType.entityCutoutNoCull(Backpack.TEX));
        for (float[] q : new float[][]{{-w, 0}, {w, 0}, {w, -len}, {-w, -len}, {-w, -len}, {w, -len}, {w, 0}, {-w, 0}})
            th.addVertex(pose, q[0], q[1], 0).setColor(0xFF1A1A1A).setUv(0.02f, 0.6f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
        float[] fz = {0, 0, 1}, bz = {0, 0, -1};
        float[][] q = {{-h / 2, -len, 0, 0}, {h / 2, -len, 1, 0}, {h / 2, -len - h, 1, 1}, {-h / 2, -len - h, 0, 1}};
        boolean old = shine;
        for (int ps2 = 0; ps2 < 2; ps2++) {   // the picture, then its light: holographic or a gloss
            RenderType use = ps2 == 0 ? rt : light(key);
            if (use == null) break;
            pass = ps2 == 0 ? 0 : old ? 1 : 2;
            var vc = buf.getBuffer(use);
            float z = 0.001f + ps2 * 0.0005f;
            for (int k = 3; k >= 0; k--) vert(vc, pose, q[k][0], q[k][1], z, q[k][2], q[k][3], light, fz);   // both sides: seen from anywhere
            for (int k = 0; k < 4; k++) vert(vc, pose, q[k][0], q[k][1], -z, 1 - q[k][2], q[k][3], light, bz);
        }
        pass = 0;
        ps.popPose();
    }

    /**
     * How a sticker is seen, as one number that changes when you walk, turn your head or turn the thing: the angle between
     * its face and your eye, and which way you look. (In a screen the eye is straight in front.)
     */
    static float look(org.joml.Vector3f v, org.joml.Vector3f nn) {
        boolean gui = v.lengthSquared() > 64 * 64;
        org.joml.Vector3f d = gui ? new org.joml.Vector3f(0, 0, 1) : new org.joml.Vector3f(v).normalize();
        float n2 = nn.length(); if (n2 > 0) nn = new org.joml.Vector3f(nn).div(n2);
        float yaw = 0, pitch = 0;
        var mc = Minecraft.getInstance();
        if (!gui) { var cam = mc.gameRenderer.getMainCamera(); yaw = cam.getYRot() / 60f; pitch = cam.getXRot() / 50f; }
        else if (mc.screen != null) {   // in a screen: the mouse moves it too, so looking it over (and inspecting) makes it shift
            double mx = mc.mouseHandler.xpos() / Math.max(1, mc.getWindow().getScreenWidth()), my = mc.mouseHandler.ypos() / Math.max(1, mc.getWindow().getScreenHeight());
            yaw = (float) mx * 1.2f; pitch = (float) my * 0.8f;
        }
        return nn.dot(d) * 1.5f + d.x * 1.2f + d.y * 0.9f + nn.x * 0.8f + nn.y * 0.5f + yaw + pitch;
    }

    static void vert(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float s, float t, int light, float[] n) {
        int col = tint;
        if (pass != 0) {   // light on top: only where the picture is (its texture's alpha), added to it
            org.joml.Vector3f v = pose.pose().transformPosition(x, y, z, new org.joml.Vector3f()), nn = pose.normal().transform(n[0], n[1], n[2], new org.joml.Vector3f());
            float look = look(v, nn);
            float band = (((s + t) * 0.5f + look * 1.4f + (Util.getMillis() % 3200) / 3200f) % 1f + 1f) % 1f;
            float spec = Math.max(0, 1 - Math.abs(band - 0.5f) / 0.07f);
            if (pass == 1) {   // foil (0.72.1): close bands of every colour across it that slide as it turns, a bright sheet sweeping over, sparks that come and go
                float h = s * 1.8f - t * 1.2f + look * 1.6f + (Util.getMillis() % 9000) / 9000f;
                int rgb = java.awt.Color.HSBtoRGB(h - (float) Math.floor(h), 0.7f, 1f);
                int sq = Math.round(s * 16) * 31 + Math.round(t * 16) * 17;
                float spark = (float) Math.max(0, Math.sin(sq * 12.9898 + look * 6 + Util.getMillis() / 260.0)) ;
                spark = spark > 0.93f ? (spark - 0.93f) / 0.07f : 0;
                float k = 0.38f + 0.5f * spec + 0.5f * spark;
                col = 0xFF000000 | Math.round((rgb >> 16 & 255) * k) << 16 | Math.round((rgb >> 8 & 255) * k) << 8 | Math.round((rgb & 255) * k);
            } else { int w = Math.round(150 * spec); col = 0xFF000000 | w << 16 | w << 8 | w; }
            vc.addVertex(pose, x, y, z).setColor(col).setUv(s, t).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, n[0], n[1], n[2]);
            return;
        }
        if (shine) {   // holographic: the colours depend on where it is before your eyes and which way it faces, so they run as you or it move; and a white glint crosses it
            org.joml.Vector3f v = pose.pose().transformPosition(x, y, z, new org.joml.Vector3f()), nn = pose.normal().transform(n[0], n[1], n[2], new org.joml.Vector3f());
            float look = look(v, nn);
            float h = s * 0.6f + t * 0.4f + look * 0.9f + (Util.getMillis() % 14000) / 14000f;
            col = 0xFF000000 | java.awt.Color.HSBtoRGB(h - (float) Math.floor(h), 0.16f, 1f) & 0xFFFFFF;   // only a tint: the picture stays bright (the colour itself comes in the light pass)
        }
        vc.addVertex(pose, x, y, z).setColor(col).setUv(s, t).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n[0], n[1], n[2]);
    }

    /** True when the square (corners' sticker coordinates in s, t) has some of the sticker on it, and the peeled part is not there. */
    static boolean shows(float[] s, float[] t, int i, int j, float wear) {
        if (Math.max(Math.max(s[0], s[1]), Math.max(s[2], s[3])) <= 0 || Math.min(Math.min(s[0], s[1]), Math.min(s[2], s[3])) >= 1
            || Math.max(Math.max(t[0], t[1]), Math.max(t[2], t[3])) <= 0 || Math.min(Math.min(t[0], t[1]), Math.min(t[2], t[3])) >= 1) return false;
        return wear <= 0 || (s[0] + s[2]) / 2 + (t[0] + t[2]) / 2 >= wear * 2.3f + ((i * 7 + j * 13) % 5) * 0.06f - 0.12f;   // torn off from the top-left corner down
    }

    /**
     * One sticker on a face: its middle at cu, cv (0..1 across and down the face), su by sv of the face, turned rot degrees.
     * Drawn square by square of the face's 16 x 16, only on the filled ones: cut to the face and to the thing's drawing.
     * wear (0..1): how much of it has been peeled away, from a corner, raggedly.
     */
    static void face(PoseStack.Pose pose, VertexConsumer vc, int light, float[] o, float[] u, float[] v, float[] n, Surf surf, int f, float cu, float cv, float su, float sv, float rot, float lift, float wear) {
        float cos = (float) Math.cos(Math.toRadians(rot)), sin = (float) Math.sin(Math.toRadians(rot));
        float reach = (Math.abs(cos) + Math.abs(sin)) / 2;
        int i0 = Math.max(0, (int) Math.floor((cu - su * reach) * 16)), i1 = Math.min(15, (int) Math.floor((cu + su * reach) * 16));
        int j0 = Math.max(0, (int) Math.floor((cv - sv * reach) * 16)), j1 = Math.min(15, (int) Math.floor((cv + sv * reach) * 16));
        float[] s = new float[4], t = new float[4];
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            if (!filled(surf, f, i, j)) continue;
            float[][] c = {{i / 16f, j / 16f}, {i / 16f, (j + 1) / 16f}, {(i + 1) / 16f, (j + 1) / 16f}, {(i + 1) / 16f, j / 16f}};
            for (int k = 0; k < 4; k++) {
                float du = (c[k][0] - cu) / su, dv = (c[k][1] - cv) / sv;
                s[k] = du * cos + dv * sin + 0.5f; t[k] = -du * sin + dv * cos + 0.5f;
            }
            if (!shows(s, t, i, j, wear)) continue;
            for (int k = 0; k < 4; k++)
                vert(vc, pose, o[0] + u[0] * c[k][0] + v[0] * c[k][1] + n[0] * lift, o[1] + u[1] * c[k][0] + v[1] * c[k][1] + n[1] * lift, o[2] + u[2] * c[k][0] + v[2] * c[k][1] + n[2] * lift, s[k], t[k], light, n);
        }
    }

    static float dot(float[] a, float[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    /**
     * A sticker on face f of a whole block, folded over its edges: what passes an edge goes on round the corner onto
     * the face beside it, as paper would. light: one for each face.
     */
    static void cube(PoseStack.Pose pose, VertexConsumer vc, int[] light, int f, float cu, float cv, float size, float rot, float lift, float wear) {
        float cos = (float) Math.cos(Math.toRadians(rot)), sin = (float) Math.sin(Math.toRadians(rot));
        float reach = (Math.abs(cos) + Math.abs(sin)) / 2 * size;
        float[] s = new float[4], t = new float[4], p = new float[3];
        float[][] q = new float[4][3];
        for (int g = 0; g < 6; g++) {
            float gu = dot(N[g], U[f]), gv = dot(N[g], V[f]);
            if (dot(N[g], N[f]) < -0.5f) continue;   // the face opposite: nothing reaches it
            if (g != f && (gu > 0.5f && cu + reach <= 1 || gu < -0.5f && cu - reach >= 0 || gv > 0.5f && cv + reach <= 1 || gv < -0.5f && cv - reach >= 0)) continue;
            for (int j = 0; j < 16; j++) for (int i = 0; i < 16; i++) {
                float[][] c = {{i / 16f, j / 16f}, {i / 16f, (j + 1) / 16f}, {(i + 1) / 16f, (j + 1) / 16f}, {(i + 1) / 16f, j / 16f}};
                for (int k = 0; k < 4; k++) {
                    for (int a = 0; a < 3; a++) { q[k][a] = O[g][a] + U[g][a] * c[k][0] + V[g][a] * c[k][1]; p[a] = q[k][a] - O[f][a]; }
                    float d = -dot(p, N[f]);   // how far round the edge it is: laid flat beside face f
                    float uu = dot(p, U[f]) + d * gu, vv = dot(p, V[f]) + d * gv;
                    float du = (uu - cu) / size, dv = (vv - cv) / size;
                    s[k] = du * cos + dv * sin + 0.5f; t[k] = -du * sin + dv * cos + 0.5f;
                }
                if (!shows(s, t, i, j, wear)) continue;
                for (int k = 0; k < 4; k++) vert(vc, pose, q[k][0] + N[g][0] * lift, q[k][1] + N[g][1] * lift, q[k][2] + N[g][2] * lift, s[k], t[k], light[g], N[g]);
            }
        }
    }

    /** The same fold as cube(), on any box (a double chest): face sizes in the box's own units, the sticker s.size across. */
    static void box(PoseStack.Pose pose, VertexConsumer vc, int[] light, Surf s, int f, float cu, float cv, float rot, float lift, float wear) {
        float cos = (float) Math.cos(Math.toRadians(rot)), sin = (float) Math.sin(Math.toRadians(rot)), size = s.size;
        float reach = (Math.abs(cos) + Math.abs(sin)) / 2 * size;
        float lu = (float) Math.sqrt(dot(s.u[f], s.u[f])), lv = (float) Math.sqrt(dot(s.v[f], s.v[f]));
        float[] uh = {s.u[f][0] / lu, s.u[f][1] / lu, s.u[f][2] / lu}, vh = {s.v[f][0] / lv, s.v[f][1] / lv, s.v[f][2] / lv};
        float cx = cu * lu, cy = cv * lv;
        float[] st = new float[4], tt = new float[4], p = new float[3];
        float[][] q = new float[4][3];
        for (int g = 0; g < 6; g++) {
            float gu = dot(s.n[g], uh), gv = dot(s.n[g], vh);
            if (dot(s.n[g], s.n[f]) < -0.5f) continue;
            if (g != f && (gu > 0.5f && cx + reach <= lu || gu < -0.5f && cx - reach >= 0 || gv > 0.5f && cy + reach <= lv || gv < -0.5f && cy - reach >= 0)) continue;
            for (int j = 0; j < 16; j++) for (int i = 0; i < 16; i++) {
                float[][] c = {{i / 16f, j / 16f}, {i / 16f, (j + 1) / 16f}, {(i + 1) / 16f, (j + 1) / 16f}, {(i + 1) / 16f, j / 16f}};
                for (int k = 0; k < 4; k++) {
                    for (int a = 0; a < 3; a++) { q[k][a] = s.o[g][a] + s.u[g][a] * c[k][0] + s.v[g][a] * c[k][1]; p[a] = q[k][a] - s.o[f][a]; }
                    float d = -dot(p, s.n[f]);
                    float uu = dot(p, uh) + d * gu, vv = dot(p, vh) + d * gv;
                    float du = (uu - cx) / size, dv = (vv - cy) / size;
                    st[k] = du * cos + dv * sin + 0.5f; tt[k] = -du * sin + dv * cos + 0.5f;
                }
                if (!shows(st, tt, i, j, wear)) continue;
                for (int k = 0; k < 4; k++) vert(vc, pose, q[k][0] + s.n[g][0] * lift, q[k][1] + s.n[g][1] * lift, q[k][2] + s.n[g][2] * lift, st[k], tt[k], light[g], s.n[g]);
            }
        }
    }

    /** A patch: the picture with a little thickness under it, so it stands off what it is sewn on. */
    static void patch(PoseStack.Pose pose, VertexConsumer vc, int light, Surf surf, int f, float cu, float cv, float rot, float lift) { patch(pose, vc, light, surf, f, cu, cv, rot, lift, 1); }
    /** sz: its size against the full one (0.3 .. 1). */
    static void patch(PoseStack.Pose pose, VertexConsumer vc, int light, Surf surf, int f, float cu, float cv, float rot, float lift, float sz) {
        for (int k = 0; k < 4; k++) {
            tint = k < 3 ? 0xFF2A2A2A + k * 0x00101010 : -1;
            boolean was = shine;
            if (k < 3) shine = false;
            face(pose, vc, light, surf.o[f], surf.u[f], surf.v[f], surf.n[f], surf, f, cu, cv, surf.su(f) * sz, surf.sv(f) * sz, rot, lift + k * 0.07f / 16, 0);
            shine = was;
        }
        tint = -1;
    }

    /** Where a ray (from, towards; in the thing's own space) first meets a filled square of one of its faces: {face, u, v}, or null. */
    static float[] pick(Vector3f from, Vector3f dir, Surf s) {
        float[] best = null;
        float bt = Float.MAX_VALUE;
        for (int f = 0; f < s.o.length; f++) {
            float[] o = s.o[f], n = s.n[f], fu = s.u[f], fv = s.v[f];
            float dn = dir.x * n[0] + dir.y * n[1] + dir.z * n[2];
            if (dn >= -1e-6f) continue;   // it faces away
            float t = ((o[0] - from.x) * n[0] + (o[1] - from.y) * n[1] + (o[2] - from.z) * n[2]) / dn;
            float hx = from.x + dir.x * t - o[0], hy = from.y + dir.y * t - o[1], hz = from.z + dir.z * t - o[2];
            float u = (hx * fu[0] + hy * fu[1] + hz * fu[2]) / (fu[0] * fu[0] + fu[1] * fu[1] + fu[2] * fu[2]), v = (hx * fv[0] + hy * fv[1] + hz * fv[2]) / (fv[0] * fv[0] + fv[1] * fv[1] + fv[2] * fv[2]);
            if (u < 0 || u >= 1 || v < 0 || v >= 1 || t >= bt || !filled(s, f, (int) (u * 16), (int) (v * 16))) continue;
            bt = t; best = new float[]{f, u, v};
        }
        return best;
    }

    /** Moved in from the face's edges, so the whole sticker is on it and no corner cuts it (turned as it is). */
    static void fit(Surf s, float[] h, float rot) {
        if (s == CUBE) return;   // on a block it folds round the edge instead
        int f = (int) h[0];
        float reach = (float) (Math.abs(Math.cos(Math.toRadians(rot))) + Math.abs(Math.sin(Math.toRadians(rot)))) / 2;
        float mu = Math.min(0.5f, s.su(f) * reach), mv = Math.min(0.5f, s.sv(f) * reach);
        h[1] = Math.max(mu, Math.min(1 - mu, h[1])); h[2] = Math.max(mv, Math.min(1 - mv, h[2]));
    }

    /** The stickers on the world's blocks, near you. */
    @EventBusSubscriber(modid = "network", value = Dist.CLIENT)
    public static final class Out {
        /** Shift + right click with a sticker on a block: it goes on there (the server puts it), and the notebook does not open. */
        @SubscribeEvent
        static void shiftStick(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) {
            if (!e.getLevel().isClientSide() || !e.getEntity().isShiftKeyDown()) return;
            var cd = e.getItemStack().get(DataComponents.CUSTOM_DATA);
            if (cd != null && cd.contains(Stickers.STICKER)) { e.setCanceled(true); e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS); }
        }

        /** In the game's own inventories: what is for customising has its colour behind it. */
        @SubscribeEvent
        static void slots(net.neoforged.neoforge.client.event.ContainerScreenEvent.Render.Background e) {
            var sc = e.getContainerScreen();
            for (var sl : sc.getMenu().slots) { int t = StickerScreen.tint(sl.getItem()); if (t != 0) e.getGuiGraphics().fill(sc.getGuiLeft() + sl.x, sc.getGuiTop() + sl.y, sc.getGuiLeft() + sl.x + 16, sc.getGuiTop() + sl.y + 16, t); }
        }

        @SubscribeEvent
        static void render(RenderLevelStageEvent e) {
            if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || WORLD.isEmpty()) return;   // (drawn at an earlier stage they came loose from the blocks and followed the camera: back here)
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return;
            var cam = e.getCamera().getPosition();
            PoseStack ps = e.getPoseStack();
            MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
            Set<RenderType> used = new HashSet<>();
            Direction[] dirs = {Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST, Direction.UP, Direction.DOWN};
            Set<Long> keys = new HashSet<>(WORLD.keySet()); keys.addAll(DBL.keySet());
            for (long key : keys) {
                BlockPos pos = BlockPos.of(key);
                if (pos.distToCenterSqr(cam) > 48 * 48) continue;
                var bs = mc.level.getBlockState(pos);
                if (bs.isAir()) continue;
                boolean isChest = bs.getBlock() instanceof net.minecraft.world.level.block.ChestBlock;
                boolean joined = isChest && bs.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE;
                Object[][] l = joined ? DBL.get(key) : WORLD.get(key);   // joined: the double's; alone: its own
                if (l == null) continue;
                if (joined && bs.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.RIGHT) {   // the double as one: its stickers over both halves
                    var facing = bs.getValue(net.minecraft.world.level.block.ChestBlock.FACING);
                    float lid = 0;
                    if (mc.level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.LidBlockEntity lb) { float o = 1 - lb.getOpenNess(e.getPartialTick().getGameTimeDeltaPartialTick(false)); lid = (1 - o * o * o) * 90; }
                    int lt = LevelRenderer.getLightColor(mc.level, pos.relative(facing));
                    for (int part = 0; part < 2; part++) {   // what is on the lid goes up with it; the rest stays
                        List<Object[]> sel = new ArrayList<>();
                        for (Object[] s : l) { int f = (Integer) s[1]; boolean onLid = f == 4 || f < 4 && (Float) s[3] < 5 / 14f; if (onLid == (part == 1)) sel.add(s); }
                        if (sel.isEmpty()) continue;
                        ps.pushPose();
                        ps.translate(pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z);
                        if (part == 1 && lid > 0) lidTurn(ps, facing, lid);
                        dframe(ps, facing);
                        dstickers(ps, buf, lt, sel.toArray(new Object[0][]), lid, facing, null, used);
                        ps.popPose();
                    }
                    continue;
                }
                ps.pushPose();
                ps.translate(pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z);
                boolean whole = joined && bs.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.RIGHT;   // the double, drawn whole from its right half
                if (isChest && !whole) chestBox(ps);
                float lid = 0;   // an open chest: what is on its lid goes up with it
                if (isChest && mc.level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.LidBlockEntity lb) { float o = 1 - lb.getOpenNess(e.getPartialTick().getGameTimeDeltaPartialTick(false)); lid = (1 - o * o * o) * 90; }
                int[] lt = new int[6];
                for (int g = 0; g < 6; g++) lt[g] = LevelRenderer.getLightColor(mc.level, pos.relative(dirs[g]));
                for (int i = 0; i < l.length; i++) {
                    int f = Math.max(0, Math.min(5, (Integer) l[i][1]));
                    RenderType rt = REVOKED.contains((Integer) l[i][6]) ? null : type((String) l[i][0]);
                    if (rt == null) continue;
                    if (l[i].length > 8 && (Integer) l[i][8] == 2) { used.add(rt); used.add(RenderType.entityCutoutNoCull(Backpack.TEX)); shine = holo((Integer) l[i][7]); RenderType lr = light((String) l[i][0]); if (lr != null) used.add(lr); charm(ps, buf, lt[f], (String) l[i][0], f, (Float) l[i][2], (Float) l[i][3], mc.level.getGameTime() + e.getPartialTick().getGameTimeDeltaPartialTick(false), i); shine = false; continue; }   // a charm hangs
                    boolean onLid = lid > 0 && (f == 4 || f < 4 && (Float) l[i][3] < 5 / 14f);
                    if (whole) onLid = lid > 0 && (f == 4 || f < 4 && (Float) l[i][3] < 5 / 14f);
                    if (onLid) { ps.pushPose(); lidTurn(ps, bs.getValue(net.minecraft.world.level.block.ChestBlock.FACING), lid); }
                    if (whole) {
                        ps.pushPose();
                        dchestFrame(ps, bs.getValue(net.minecraft.world.level.block.ChestBlock.FACING));
                        boolean hw = holo((Integer) l[i][7]);
                        for (int ps2 = 0; ps2 < 2; ps2++) {
                            RenderType use = ps2 == 0 ? rt : light((String) l[i][0]);
                            if (use == null) break;
                            used.add(use);
                            pass = ps2 == 0 ? 0 : hw ? 1 : 2; shine = hw;
                            box(ps.last(), buf.getBuffer(use), lt, DCHEST, f, (Float) l[i][2], (Float) l[i][3], (Float) l[i][4], 0.004f + i * 0.0012f + ps2 * 0.0004f, (Float) l[i][5]);
                        }
                        pass = 0; shine = false;
                        ps.popPose();
                        if (onLid) ps.popPose();
                        continue;
                    }
                    boolean h = holo((Integer) l[i][7]);
                    for (int ps2 = 0; ps2 < 2; ps2++) {
                        RenderType use = ps2 == 0 ? rt : light((String) l[i][0]);
                        if (use == null) break;
                        used.add(use);
                        pass = ps2 == 0 ? 0 : h ? 1 : 2;
                        cube(ps.last(), buf.getBuffer(use), lt, f, (Float) l[i][2], (Float) l[i][3], BIG * (l[i].length > 9 ? (Float) l[i][9] : 1f), (Float) l[i][4], 0.004f + i * 0.0012f + ps2 * 0.0004f, (Float) l[i][5]);   // (0.73: its own size on a block too)
                    }
                    pass = 0;
                    if (onLid) ps.popPose();
                }
                ps.popPose();
            }
            shine = false;
            for (RenderType rt : used) buf.endBatch(rt);
        }
    }
}
