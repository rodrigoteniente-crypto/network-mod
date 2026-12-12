package com.rodsquare.network;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.ListModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.ItemStack;

/**
 * Things that are not their inventory picture once used (0.72.1): armour is seen worn, a boat as the boat on the water.
 * In PERSONALIZAR they are shown, and stuck on, like that. Their own space: sixteenths, y down (as the game's models).
 */
final class ThingView {
    private ThingView() { }

    static boolean armor(ItemStack st) { return st.getItem() instanceof ArmorItem a && a.getEquipmentSlot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR; }
    static boolean boat(ItemStack st) { return st.getItem() instanceof BoatItem; }
    static boolean is(ItemStack st) { return armor(st) || boat(st); }
    static EquipmentSlot slot(ItemStack st) { return ((ArmorItem) st.getItem()).getEquipmentSlot(); }

    /** From the middle of the view to the thing's own space: the piece (or the boat) in the middle. */
    static void frame(PoseStack ps, ItemStack st) {
        if (boat(st)) { ps.translate(0, -1 / 16f, 0); return; }
        float cy = switch (slot(st)) { case HEAD -> -4; case CHEST -> 6; case LEGS -> 16; default -> 21; };
        ps.translate(0, -cy / 16, 0);
    }
    /** How big it is drawn, against a block. */
    static float scale(ItemStack st) { return boat(st) ? 70 : armor(st) && slot(st) == EquipmentSlot.CHEST ? 105 : 125; }   // (0.73: they filled the view and went out of it)

    static final Map<Boolean, HumanoidModel<?>> ARMOR = new HashMap<>();
    static HumanoidModel<?> model(boolean inner) {
        return ARMOR.computeIfAbsent(inner, k -> { var m = new HumanoidModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(k ? ModelLayers.PLAYER_INNER_ARMOR : ModelLayers.PLAYER_OUTER_ARMOR)); m.young = false; return m; });   // (a model starts as a child's: drawn half the size and lower, so the stickers floated over it)
    }
    static final Map<String, ListModel<Boat>> BOATS = new HashMap<>();

    /** The faces stickers go on, in its own space (scaled to blocks): {o, u, v, n} each. Armour: front then back (legs and boots: each leg, right then left). A boat: its two long sides. */
    static StickerFx.Surf surf(ItemStack st) {
        if (boat(st)) return surf(new float[][][]{{{-14, -3, 10}, {28, 0, 0}, {0, 6, 0}, {0, 0, 1}}, {{14, -3, -10}, {-28, 0, 0}, {0, 6, 0}, {0, 0, -1}}}, 5);
        float x0, x1, y0, y1, z;
        switch (slot(st)) {
            case HEAD -> { x0 = -5; x1 = 5; y0 = -9; y1 = 1; z = 5.05f; }
            case CHEST -> { x0 = -5; x1 = 5; y0 = -1; y1 = 13; z = 3.05f; }
            case LEGS -> { x0 = -2.5f; x1 = 2.5f; y0 = 11.5f; y1 = 20; z = 2.55f; }
            default -> { x0 = -3; x1 = 3; y0 = 18; y1 = 25; z = 3.05f; }
        }
        float w = x1 - x0, h = y1 - y0;
        if (slot(st) == EquipmentSlot.HEAD || slot(st) == EquipmentSlot.CHEST)
            return surf(new float[][][]{{{x1, y0, -z}, {-w, 0, 0}, {0, h, 0}, {0, 0, -1}}, {{x0, y0, z}, {w, 0, 0}, {0, h, 0}, {0, 0, 1}}}, ArmorStickers.S);
        float[] leg = {-1.9f, 1.9f};   // right leg, left leg (their pivots)
        return surf(new float[][][]{{{leg[0] + x1, y0, -z}, {-w, 0, 0}, {0, h, 0}, {0, 0, -1}}, {{leg[1] + x1, y0, -z}, {-w, 0, 0}, {0, h, 0}, {0, 0, -1}},
            {{leg[0] + x0, y0, z}, {w, 0, 0}, {0, h, 0}, {0, 0, 1}}, {{leg[1] + x0, y0, z}, {w, 0, 0}, {0, h, 0}, {0, 0, 1}}}, ArmorStickers.S);
    }
    static StickerFx.Surf surf(float[][][] f, float size) {
        int n = f.length;
        float[][] o = new float[n][], u = new float[n][], v = new float[n][], nn = new float[n][];
        for (int i = 0; i < n; i++) { o[i] = d16(f[i][0]); u[i] = d16(f[i][1]); v[i] = d16(f[i][2]); nn[i] = f[i][3]; }
        return new StickerFx.Surf(o, u, v, nn, StickerFx.FULL, size / 16, false);
    }
    static float[] d16(float[] a) { return new float[]{a[0] / 16, a[1] / 16, a[2] / 16}; }

    /** A point picked on surf(st), as it is kept: {face (0 front, 1 back), u across the whole piece, v}. */
    static float[] kept(ItemStack st, float[] h) {
        if (h == null || boat(st) || slot(st) == EquipmentSlot.HEAD || slot(st) == EquipmentSlot.CHEST) return h;
        int f = (int) h[0];
        float u = h[1] * 0.5f;
        return switch (f) { case 0 -> new float[]{0, u, h[2]}; case 1 -> new float[]{0, 0.5f + u, h[2]}; case 2 -> new float[]{1, 0.5f + u, h[2]}; default -> new float[]{1, u, h[2]}; };
    }

    /** The thing, in its own space, with what is on it (and the one being set down, if any). */
    static void show(PoseStack ps, MultiBufferSource buf, ItemStack st, ListTag on, int light) {
        var mc = Minecraft.getInstance();
        if (boat(st)) {
            String id = BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
            boolean chest = id.contains("chest");
            String type = id.replace("_chest_boat", "").replace("_chest_raft", "").replace("_boat", "").replace("_raft", "");
            Boat.Type bt = Boat.Type.byName(type);
            ListModel<Boat> m = BOATS.computeIfAbsent(id, k -> {
                var layer = chest ? ModelLayers.createChestBoatModelName(bt) : ModelLayers.createBoatModelName(bt);
                var root = mc.getEntityModels().bakeLayer(layer);
                return bt == Boat.Type.BAMBOO ? (chest ? new net.minecraft.client.model.ChestRaftModel(root) : new net.minecraft.client.model.RaftModel(root)) : chest ? new net.minecraft.client.model.ChestBoatModel(root) : new net.minecraft.client.model.BoatModel(root);
            });
            ResourceLocation tex = ResourceLocation.withDefaultNamespace((chest ? "textures/entity/chest_boat/" : "textures/entity/boat/") + bt.getName() + ".png");
            m.renderToBuffer(ps, buf.getBuffer(m.renderType(tex)), light, OverlayTexture.NO_OVERLAY);
            StickerFx.Surf s = surf(st);
            for (int n = 0; n < on.size(); n++) {   // on its sides
                CompoundTag c = on.getCompound(n);
                if (StickerFx.REVOKED.contains(c.getInt("p"))) continue;
                RenderType rt = StickerFx.type(c.getString("k"));
                if (rt == null) continue;
                int f = Math.min(1, c.getInt("f"));
                float sz = c.contains("s") ? c.getFloat("s") : 1;
                StickerFx.shine = StickerFx.holo(c.getInt("i"));
                StickerFx.face(ps.last(), buf.getBuffer(rt), light, s.o()[f], s.u()[f], s.v()[f], s.n()[f], s, f, c.getFloat("x"), c.getFloat("y"), s.su(f) * sz, s.sv(f) * sz, c.getFloat("r"), 0.002f + n * 0.0007f, 0);
                StickerFx.shine = false;
            }
            return;
        }
        EquipmentSlot slot = slot(st);
        boolean inner = slot == EquipmentSlot.LEGS;
        HumanoidModel<?> m = model(inner);
        m.setAllVisible(false);
        switch (slot) {
            case HEAD -> { m.head.visible = true; m.hat.visible = true; }
            case CHEST -> { m.body.visible = true; m.rightArm.visible = true; m.leftArm.visible = true; }
            case LEGS -> { m.body.visible = true; m.rightLeg.visible = true; m.leftLeg.visible = true; }
            default -> { m.rightLeg.visible = true; m.leftLeg.visible = true; }
        }
        var mat = ((ArmorItem) st.getItem()).getMaterial().value();
        for (var layer : mat.layers()) {
            int col = layer.dyeable() ? net.minecraft.world.item.component.DyedItemColor.getOrDefault(st, -6265536) : -1;
            ResourceLocation tex = net.neoforged.neoforge.client.ClientHooks.getArmorTexture(mc.player, st, layer, inner, slot);
            m.renderToBuffer(ps, buf.getBuffer(RenderType.armorCutoutNoCull(tex)), light, OverlayTexture.NO_OVERLAY, col);
        }
        if (st.hasFoil()) m.renderToBuffer(ps, buf.getBuffer(RenderType.armorEntityGlint()), light, OverlayTexture.NO_OVERLAY);
        m.setAllVisible(true);
        ArmorStickers.draw(ps, buf, light, model(false), slot, on);   // (on the outer layer's places, as worn)
    }

    /** What is on it, plus the one being set down: as a list. */
    static ListTag with(ItemStack st, Object[] ghost, float size) {
        ListTag l = Stickers.data(st).getList(Stickers.TAG, 10).copy();
        if (ghost != null) {
            CompoundTag c = new CompoundTag();
            c.putString("k", (String) ghost[0]); c.putInt("f", (Integer) ghost[1]); c.putFloat("x", (Float) ghost[2]); c.putFloat("y", (Float) ghost[3]); c.putFloat("r", (Float) ghost[4]); c.putFloat("s", size);
            l.add(c);
        }
        return l;
    }
}
