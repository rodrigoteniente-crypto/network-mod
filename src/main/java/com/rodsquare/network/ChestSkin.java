package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;

/**
 * Chests' colour and skin, your side: what each chest in your world wears, the skins you have, how the game's chest is
 * drawn with them, and PERSONALIZAR on a chest of yours when you open it (to CUBOS, with that chest on the bench).
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = "network", value = net.neoforged.api.distmarker.Dist.CLIENT)
public final class ChestSkin {
    /** Place (a double chest's right half) -> {skin, colour + 1}. */
    static final Map<Long, int[]> LOOK = new HashMap<>();
    static int mine;
    /** What a chest drawn on its own wears now (the bench, the shop, a preview): null, the game's own. */
    public static int[] preview;
    /** The colour the chest being drawn is tinted with (white: none). */
    public static int tint = -1;
    static final Map<String, Material> MATS = new HashMap<>();

    static void msg(String kind, JsonObject o) {
        switch (kind) {
            case "ckMine" -> mine = NetClient.i(o, "m", 0);
            case "ckAll" -> {
                LOOK.clear();
                for (var e : NetClient.arr(o, "l")) {
                    var a = e.getAsJsonArray();
                    LOOK.put(BlockPos.asLong(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()), new int[]{a.get(3).getAsInt(), a.get(4).getAsInt()});
                }
            }
            case "ckLook" -> {
                long k = BlockPos.asLong(NetClient.i(o, "x", 0), NetClient.i(o, "y", 0), NetClient.i(o, "z", 0));
                int s = NetClient.i(o, "s", 0), c = NetClient.i(o, "c", 0);
                if (s == 0 && c == 0) LOOK.remove(k); else LOOK.put(k, new int[]{s, c});
            }
            default -> { }
        }
        var sc = net.minecraft.client.Minecraft.getInstance().screen;
        if (sc instanceof StickerScreen s) s.rebuild();   // (its colour and skin buttons follow)
        else if (sc instanceof ChestShop s) s.rebuild();
    }

    /** The chest you just opened (its screen does not say which). */
    static BlockPos opened;
    /** The chest screen that has PERSONALIZAR (its title bar leaves it room). */
    static net.minecraft.client.gui.screens.Screen button;
    static long openedAt;
    @net.neoforged.bus.api.SubscribeEvent
    static void clicked(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) {
        if (!e.getLevel().isClientSide() || !(e.getLevel().getBlockState(e.getPos()).getBlock() instanceof ChestBlock)) return;
        opened = e.getPos().immutable();
        openedAt = net.minecraft.Util.getMillis();
    }
    /** A chest of yours open (flat or in the air): PERSONALIZAR at its top, in your notebook's colour. */
    @net.neoforged.bus.api.SubscribeEvent
    static void chestScreen(net.neoforged.neoforge.client.event.ScreenEvent.Init.Post e) {
        if (!(e.getScreen() instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen cs) || opened == null || net.minecraft.Util.getMillis() - openedAt > 4000) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.level.dimension() != Plots.WORLD || !PaintGuard.mine(opened) && !mc.player.hasPermissions(2)) return;
        BlockPos at = opened;
        button = cs;
        e.addListener(new Ui.NButton(cs.getGuiLeft() + cs.getXSize() - 7 - 78, cs.getGuiTop() + 3, 78, 12, ClientEvents.vt("PERSONALIZAR"), b -> {
            mc.player.closeContainer();
            StickerScreen.hubPick = 3;
            StickerScreen.openWorld(at);
        }, false).primary(Ui.RED));
    }

    static int[] lookAt(BlockPos p) {
        if (p == null) return null;
        var lv = net.minecraft.client.Minecraft.getInstance().level;   // (0.73.3) a double chest is kept by its right half: asked by the other one, the colour seemed not to take
        if (lv != null) { var st = lv.getBlockState(p); if (st.hasProperty(ChestBlock.TYPE) && st.getValue(ChestBlock.TYPE) == ChestType.LEFT) p = p.relative(ChestBlock.getConnectedDirection(st)); }
        return LOOK.get(p.asLong());
    }
    static boolean owns(int s) { return s == 0 || (mine & 1 << s) != 0; }

    /** Called as the game draws a chest: the skin's texture (and the colour, for its parts), or the game's own. */
    public static Material material(Material m, BlockEntity be) {
        tint = -1;
        int[] lk;
        if (be.getLevel() == null || be.getBlockPos().getY() == -1000) lk = preview;   // (one drawn on its own)
        else {
            var st = be.getBlockState();
            BlockPos p = be.getBlockPos();
            if (st.hasProperty(ChestBlock.TYPE) && st.getValue(ChestBlock.TYPE) == ChestType.LEFT) p = p.relative(ChestBlock.getConnectedDirection(st));
            lk = LOOK.get(p.asLong());
        }
        if (lk == null || lk[0] == 0 && lk[1] == 0) return m;
        if (lk[1] > 0 && lk[1] <= ChestLooks.COLORS.length) tint = 0xFF000000 | ChestLooks.COLORS[lk[1] - 1];
        var st = be.getBlockState();
        ChestType t = be.getLevel() != null && st.hasProperty(ChestBlock.TYPE) ? st.getValue(ChestBlock.TYPE) : ChestType.SINGLE;
        String f = ChestLooks.FILE[Math.max(0, Math.min(ChestLooks.FILE.length - 1, lk[0]))] + (t == ChestType.LEFT ? "_left" : t == ChestType.RIGHT ? "_right" : "");
        return MATS.computeIfAbsent(f, k -> new Material(Sheets.CHEST_SHEET, ResourceLocation.fromNamespaceAndPath("network", "entity/chest/" + k)));
    }
}
