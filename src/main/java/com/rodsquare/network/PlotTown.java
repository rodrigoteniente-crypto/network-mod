package com.rodsquare.network;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * The plot city's first neighbourhood: 30 numbered houses ready to claim around the entrance street,
 * a market block owned by the city with stalls and people walking around it.
 */
public final class PlotTown {
    static final int HOUSES = 30;
    static int MARKET_BI = -1, MARKET_BJ = 0;

    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }
    static BlockState b(Block blk) { return blk.defaultBlockState(); }

    /** Queue: market block, then 30 houses on the free lots nearest the entrance street. */
    static void build(ServerLevel l) {
        Plots d = Plots.get(l.getServer());
        // the market takes a whole block that nobody owns yet, as close to the entrance as possible
        search:
        for (int r = 1; r < 8; r++) for (int bi = -r; bi <= r; bi++) for (int bj = -r; bj <= r; bj++) {
            if (Math.max(Math.abs(bi), Math.abs(bj)) != r) continue;
            for (int i = 0; i < Plots.PER; i++) for (int j = 0; j < Plots.PER; j++) if (d.lots.containsKey(Plots.key(bi * Plots.PER + i, bj * Plots.PER + j))) continue search;
            MARKET_BI = bi; MARKET_BJ = bj;
            break search;
        }
        Lobby.PENDING.add(() -> market(l, d));
        java.util.List<Long> spots = new java.util.ArrayList<>();
        for (int r = 0; r < 6 && spots.size() < HOUSES; r++)
            for (int bi = -r; bi <= r && spots.size() < HOUSES; bi++) for (int bj = -r; bj <= r && spots.size() < HOUSES; bj++) {
                if (Math.max(Math.abs(bi), Math.abs(bj)) != r || bi == MARKET_BI && bj == MARKET_BJ) continue;
                // the outer ring of each block faces a street: put houses there, leave the middle lots as gardens to grow into
                for (int i = 0; i < Plots.PER && spots.size() < HOUSES; i++) for (int j = 0; j < Plots.PER && spots.size() < HOUSES; j++) {
                    if (i != 0 && i != Plots.PER - 1 && j != 0 && j != Plots.PER - 1) continue;
                    if ((i + j) % 2 == 1) continue;
                    long k = Plots.key(bi * Plots.PER + i, bj * Plots.PER + j);
                    if (!d.lots.containsKey(k) && !d.houses.containsKey(k)) spots.add(k);
                }
            }
        int n = 1;
        for (long k : spots) { int num = n++; Lobby.PENDING.add(() -> { d.ensureBuilt(l, k); house(l, k, num); d.houses.put(k, num); d.setDirty(); }); }
    }

    static final Block[][] STYLES = {
        {Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_LOG, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_DOOR},
        {Blocks.BRICKS, Blocks.STONE_BRICKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_DOOR},
        {Blocks.WHITE_TERRACOTTA, Blocks.STRIPPED_SPRUCE_LOG, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.SPRUCE_DOOR},
        {Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.RED_SANDSTONE_STAIRS, Blocks.RED_SANDSTONE_SLAB, Blocks.ACACIA_DOOR},
        {Blocks.LIGHT_GRAY_CONCRETE, Blocks.POLISHED_ANDESITE, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.IRON_DOOR}};

    /**
     * A small cabin that fits the starting 8×8 square (the lot's centre): one room with bed, chest, table and furnace,
     * lit windows, a gabled roof, stepping stones to the street and a garden around that becomes buildable as the
     * house levels up.
     */
    static void house(ServerLevel l, long k, int num) {
        int x0 = Plots.lotX(Plots.ki(k)), z0 = Plots.lotZ(Plots.kj(k)), g = Plots.GROUND;
        Block[] st = STYLES[num % STYLES.length];
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            set(l, x, g, z, b(Blocks.GRASS_BLOCK));
            for (int y = g + 1; y <= g + 12; y++) set(l, x, y, z, b(Blocks.AIR));
        }
        int hx = x0 + 5, hz = z0 + 5;   // walls from (5,5) to (10,9)
        for (int x = hx; x <= hx + 5; x++) for (int z = hz; z <= hz + 4; z++) {
            boolean edge = x == hx || x == hx + 5 || z == hz || z == hz + 4;
            boolean corner = (x == hx || x == hx + 5) && (z == hz || z == hz + 4);
            set(l, x, g, z, b(Blocks.SPRUCE_PLANKS));
            for (int y = g + 1; y <= g + 3; y++) set(l, x, y, z, edge ? b(corner ? st[1] : st[0]) : b(Blocks.AIR));
            if (!edge) set(l, x, g + 4, z, b(Blocks.SPRUCE_PLANKS));   // ceiling
        }
        // windows (the room is lit, so they glow at night) and the door
        for (int[] w : new int[][]{{hx, hz + 2}, {hx + 5, hz + 2}, {hx + 2, hz}, {hx + 3, hz}, {hx + 4, hz + 4}}) set(l, w[0], g + 2, w[1], b(Blocks.GLASS_PANE));
        int dx = hx + 2, dz = hz + 4;
        set(l, dx, g + 1, dz, b(st[4]).setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(l, dx, g + 2, dz, b(st[4]).setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        // gabled roof along x with a one-block overhang (stays inside the 8×8 square)
        for (int x = hx - 1; x <= hx + 6; x++) {
            set(l, x, g + 4, hz - 1, b(st[2]).setValue(StairBlock.FACING, Direction.SOUTH));
            set(l, x, g + 4, hz + 5, b(st[2]).setValue(StairBlock.FACING, Direction.NORTH));
            set(l, x, g + 5, hz, b(st[2]).setValue(StairBlock.FACING, Direction.SOUTH));
            set(l, x, g + 5, hz + 4, b(st[2]).setValue(StairBlock.FACING, Direction.NORTH));
            set(l, x, g + 6, hz + 1, b(st[2]).setValue(StairBlock.FACING, Direction.SOUTH));
            set(l, x, g + 6, hz + 3, b(st[2]).setValue(StairBlock.FACING, Direction.NORTH));
            set(l, x, g + 6, hz + 2, b(st[3]).setValue(net.minecraft.world.level.block.SlabBlock.TYPE, SlabType.BOTTOM));
        }
        for (int x : new int[]{hx, hx + 5}) {   // gable ends
            for (int z = hz + 1; z <= hz + 3; z++) set(l, x, g + 5, z, b(st[0]));
            set(l, x, g + 6, hz + 2, b(st[0]));
        }
        // inside: bed, chest, crafting table, furnace and a hanging lamp
        set(l, hx + 1, g + 1, hz + 1, b(Blocks.RED_BED).setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.NORTH)
            .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        set(l, hx + 1, g + 1, hz + 2, b(Blocks.RED_BED).setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.NORTH)
            .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
        set(l, hx + 3, g + 1, hz + 1, b(Blocks.CHEST));
        set(l, hx + 4, g + 1, hz + 1, b(Blocks.CRAFTING_TABLE));
        set(l, hx + 4, g + 1, hz + 2, b(Blocks.FURNACE).setValue(net.minecraft.world.level.block.FurnaceBlock.FACING, Direction.WEST));
        set(l, hx + 3, g + 3, hz + 2, b(Blocks.LANTERN).setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
        // stepping stones to the street and a lamp post at the edge of the square
        for (int z = dz + 1; z < z0 + 16; z += 1) if ((z - dz) % 2 == 1) set(l, dx, g, z, b(Blocks.POLISHED_ANDESITE));
        set(l, dx + 2, g + 1, z0 + 11, b(Blocks.SPRUCE_FENCE)); set(l, dx + 2, g + 2, z0 + 11, b(Blocks.SPRUCE_FENCE)); set(l, dx + 2, g + 3, z0 + 11, b(Blocks.LANTERN));
        // garden around the square: flowers, a hedge and a small tree; it becomes yours as the house grows
        Block[] flowers = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.OXEYE_DAISY, Blocks.ALLIUM};
        for (int i = 0; i < 16; i += 3) { set(l, x0 + i, g + 1, z0 + 1, b(flowers[(i + num) % flowers.length])); set(l, x0 + 1, g + 1, z0 + i, b(flowers[(i + num + 2) % flowers.length])); }
        for (int z = z0 + 3; z < z0 + 13; z++) set(l, x0 + 14, g + 1, z, b(Blocks.AZALEA_LEAVES).setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        set(l, x0 + 2, g + 1, z0 + 13, b(Blocks.SPRUCE_LOG)); set(l, x0 + 2, g + 2, z0 + 13, b(Blocks.SPRUCE_LOG));
        for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) set(l, x0 + 2 + ax, g + 3, z0 + 13 + az, b(Blocks.FLOWERING_AZALEA_LEAVES).setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        set(l, x0 + 1, g + 1, z0 + 1, b(Blocks.YELLOW_BANNER));   // for sale until someone claims it
    }

    /** 0.24: lots for sale get grass instead of dirt, and unclaimed houses become the small cabins. */
    static void refresh(ServerLevel l) {
        Plots d = Plots.get(l.getServer());
        for (int bi = -3; bi <= 3; bi++) for (int bj = -3; bj <= 3; bj++) for (int i = 0; i < Plots.PER; i++) for (int j = 0; j < Plots.PER; j++) {
            long k = Plots.key(bi * Plots.PER + i, bj * Plots.PER + j);
            if (d.lots.containsKey(k)) continue;
            Lobby.PENDING.add(() -> {
                if (d.lots.containsKey(k)) return;
                Integer num = d.houses.get(k);
                if (num != null) house(l, k, num); else Plots.floor(l, k, false);
            });
        }
    }

    /** The market: stalls with awnings, crates and people walking between them. */
    static void market(ServerLevel l, Plots d) {
        for (int i = 0; i < Plots.PER; i++) for (int j = 0; j < Plots.PER; j++) d.lots.put(Plots.key(MARKET_BI * Plots.PER + i, MARKET_BJ * Plots.PER + j), Plots.CITY);
        d.setDirty();
        d.ensureBuilt(l, Plots.key(MARKET_BI * Plots.PER, MARKET_BJ * Plots.PER));
        int x0 = Plots.lotX(MARKET_BI * Plots.PER), z0 = Plots.lotZ(MARKET_BJ * Plots.PER), g = Plots.GROUND, size = Plots.PER * Plots.LOT;
        for (int x = x0; x < x0 + size; x++) for (int z = z0; z < z0 + size; z++) {
            set(l, x, g, z, (x + z) % 2 == 0 ? b(Blocks.POLISHED_ANDESITE) : b(Blocks.SMOOTH_STONE));
            for (int y = g + 1; y <= g + 6; y++) set(l, x, y, z, b(Blocks.AIR));
        }
        Block[] awnings = {Blocks.RED_WOOL, Blocks.YELLOW_WOOL, Blocks.WHITE_WOOL, Blocks.LIGHT_GRAY_WOOL};
        Block[] goods = {Blocks.MELON, Blocks.PUMPKIN, Blocks.HAY_BLOCK, Blocks.CHEST, Blocks.BEE_NEST, Blocks.MOSS_BLOCK};
        int n = 0;
        for (int sx = x0 + 6; sx < x0 + size - 6; sx += 12) for (int sz = z0 + 6; sz < z0 + size - 6; sz += 12) {
            Block aw = awnings[n % awnings.length];
            for (int x = sx; x < sx + 5; x++) for (int z = sz; z < sz + 3; z++) {
                set(l, x, g + 4, z, b(aw));
                if ((x == sx || x == sx + 4) && (z == sz || z == sz + 2)) for (int y = g + 1; y <= g + 3; y++) set(l, x, y, z, b(Blocks.SPRUCE_FENCE));
            }
            for (int x = sx + 1; x < sx + 4; x++) { set(l, x, g + 1, sz, b(Blocks.SPRUCE_SLAB).setValue(net.minecraft.world.level.block.SlabBlock.TYPE, SlabType.TOP)); set(l, x, g + 2, sz, b(goods[Math.floorMod(x + n, goods.length)])); }
            set(l, sx + 2, g + 3, sz + 1, b(Blocks.LANTERN).setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
            n++;
        }
        for (int i = 0; i < 4; i++) set(l, x0 + size / 2 - 2 + i, g + 1, z0 + size / 2, b(Blocks.WATER_CAULDRON));
        // people: nitwits and the jobless, no trades, they just live here
        for (int i = 0; i < 10; i++) {
            Villager v = EntityType.VILLAGER.create(l);
            if (v == null) continue;
            v.moveTo(x0 + 8 + (i * 7) % (size - 16) + 0.5, g + 1, z0 + 8 + (i * 13) % (size - 16) + 0.5, i * 36, 0);
            v.setVillagerData(v.getVillagerData().setType(VillagerType.PLAINS).setProfession(i % 2 == 0 ? VillagerProfession.NITWIT : VillagerProfession.NONE));
            v.setInvulnerable(true);
            v.setPersistenceRequired();
            v.addTag("network_npc");
            l.addFreshEntity(v);
        }
    }
}
