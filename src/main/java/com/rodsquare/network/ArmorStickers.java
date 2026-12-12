package com.rodsquare.network;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Stickers on armour show on the armour the figure wears, not on the little picture of it: the helmet's on the face of
 * the head, the chestplate's on the chest, the leggings' on the thighs, the boots' on the shins; what was put on the
 * back of the picture goes on the back. Where it sat on the picture is where it sits on the armour.
 */
public final class ArmorStickers extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public ArmorStickers(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> p) { super(p); }

    /** The stickers of a worn piece are drawn here; on the picture of it (a slot, the hand) they are not. */
    static boolean onBody(ItemStack st) { return st.getItem() instanceof ArmorItem; }

    static final float S = 3.6f;   // a sticker's side on the armour, in sixteenths of a block

    @Override
    public void render(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p, float limb, float amount, float partial, float age, float yaw, float pitch) {
        if (p.isInvisible() || p.isSpectator()) return;
        var m = getParentModel();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack st = p.getItemBySlot(slot);
            if (!onBody(st)) continue;
            CustomData cd = st.get(DataComponents.CUSTOM_DATA);
            if (cd == null || !cd.contains(Stickers.TAG)) continue;
            draw(ps, buf, light, m, slot, cd.getUnsafe().getList(Stickers.TAG, 10));
        }
    }

    /** The stickers of one piece, on model m (a player's, or the piece alone in PERSONALIZAR): each where it sits on the piece. */
    static void draw(PoseStack ps, MultiBufferSource buf, int light, net.minecraft.client.model.HumanoidModel<?> m, EquipmentSlot slot, ListTag l) {
            for (int n = 0; n < l.size(); n++) {
                CompoundTag c = l.getCompound(n);
                if (StickerFx.REVOKED.contains(c.getInt("p"))) continue;
                var rt = StickerFx.type(c.getString("k"));
                if (rt == null) continue;
                boolean back = c.getInt("f") == 1;
                float u = c.getFloat("x"), v = c.getFloat("y"), sz = c.contains("s") ? c.getFloat("s") : 1;
                ModelPart part;
                float x0, x1, y0, y1, z;   // the face, in sixteenths, in the part's own space
                switch (slot) {
                    case HEAD -> { part = m.head; x0 = -5; x1 = 5; y0 = -9; y1 = 1; z = 5.05f; }
                    case CHEST -> { part = m.body; x0 = -5; x1 = 5; y0 = -1; y1 = 13; z = 3.05f; }
                    case LEGS -> { boolean right = back ? u >= 0.5f : u < 0.5f; part = right ? m.rightLeg : m.leftLeg; u = (u % 0.5f) * 2; x0 = -2.5f; x1 = 2.5f; y0 = -0.5f; y1 = 8; z = 2.55f; }
                    default -> { boolean right = back ? u >= 0.5f : u < 0.5f; part = right ? m.rightLeg : m.leftLeg; u = (u % 0.5f) * 2; x0 = -3; x1 = 3; y0 = 6; y1 = 13; z = 3.05f; }
                }
                float w = x1 - x0, h = y1 - y0, lift = n * 0.0007f;
                float[] o = back ? new float[]{x0 / 16, y0 / 16, z / 16} : new float[]{x1 / 16, y0 / 16, -z / 16};
                float[] uu = {(back ? w : -w) / 16, 0, 0}, vv = {0, h / 16, 0}, nn = {0, 0, back ? 1 : -1};
                ps.pushPose();
                part.translateAndRotate(ps);
                StickerFx.shine = StickerFx.holo(c.getInt("i"));
                StickerFx.face(ps.last(), buf.getBuffer(rt), light, o, uu, vv, nn, new StickerFx.Surf(new float[][]{o}, new float[][]{uu}, new float[][]{vv}, new float[][]{nn}, StickerFx.FULL, S, false), 0,
                    u, v, S * sz / w, S * sz / h, c.getFloat("r"), lift, 0);
                StickerFx.shine = false;
                ps.popPose();
            }
    }
}
