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

    /** A small two-storey house with a gabled roof, lit windows, a garden path and a numbered post. */
    static void house(ServerLevel l, long k, int num) {
        int x0 = Plots.lotX(Plots.ki(k)), z0 = Plots.lotZ(Plots.kj(k)), g = Plots.GROUND;
        Block[] st = STYLES[num % STYLES.length];
        int w = 9, dpt = 7, hx = x0 + 3, hz = z0 + 3, wallTop = g + 7;
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            set(l, x, g, z, b(Blocks.GRASS_BLOCK));
            for (int y = g + 1; y <= g + 14; y++) set(l, x, y, z, b(Blocks.AIR));
        }
        for (int x = hx; x < hx + w; x++) for (int z = hz; z < hz + dpt; z++) for (int y = g + 1; y <= wallTop; y++) {
            boolean edgeX = x == hx || x == hx + w - 1, edgeZ = z == hz || z == hz + dpt - 1;
            boolean corner = edgeX && edgeZ;
            if (y == g + 4) { set(l, x, y, z, b(st[0])); continue; }   // floor between storeys
            if (!edgeX && !edgeZ) { set(l, x, y, z, y == g + 1 ? b(Blocks.SPRUCE_PLANKS) : b(Blocks.AIR)); continue; }
            BlockState s = corner ? b(st[1]) : b(st[0]);
            int along = edgeZ ? x - hx : z - hz;
            if (!corner && (y == g + 2 || y == g + 3 || y == g + 5 || y == g + 6) && along % 3 == 1) s = b(Blocks.GLASS_PANE);
            set(l, x, y, z, s);
        }
        for (int x = hx + 1; x < hx + w - 1; x++) for (int z = hz + 1; z < hz + dpt - 1; z++) set(l, x, g + 1, z, b(Blocks.SPRUCE_PLANKS));
        // gabled roof along x
        for (int step = 0; step <= dpt / 2; step++) {
            int y = wallTop + 1 + step;
            for (int x = hx - 1; x <= hx + w; x++) {
                set(l, x, y, hz - 1 + step, b(st[2]).setValue(StairBlock.FACING, Direction.SOUTH));
                set(l, x, y, hz + dpt - step, b(st[2]).setValue(StairBlock.FACING, Direction.NORTH));
            }
            if (hz - 1 + step >= hz + dpt - step - 1) for (int x = hx - 1; x <= hx + w; x++) set(l, x, y, hz + dpt / 2, b(st[3]).setValue(net.minecraft.world.level.block.SlabBlock.TYPE, SlabType.BOTTOM));
        }
        for (int step = 0; step < dpt / 2; step++) for (int z = hz + step; z <= hz + dpt - 1 - step; z++) {   // gable ends
            set(l, hx, wallTop + 1 + step, z, b(st[0])); set(l, hx + w - 1, wallTop + 1 + step, z, b(st[0]));
        }
        // door on the south side, path to the lot edge, lamp post with the house number's light
        int dx = hx + w / 2, dz = hz + dpt - 1;
        set(l, dx, g + 1, dz, b(st[4]).setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(l, dx, g + 2, dz, b(st[4]).setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        for (int z = dz + 1; z < z0 + 16; z++) set(l, dx, g, z, b(Blocks.DIRT_PATH));
        set(l, dx + 1, g + 1, dz + 1, b(Blocks.LANTERN));
        set(l, dx - 2, g + 1, z0 + 14, b(Blocks.SPRUCE_FENCE)); set(l, dx - 2, g + 2, z0 + 14, b(Blocks.SPRUCE_FENCE)); set(l, dx - 2, g + 3, z0 + 14, b(Blocks.LANTERN));
        // inside: bed, table, empty chest, furnace, light
        set(l, hx + 1, g + 2, hz + 1, b(Blocks.CRAFTING_TABLE));
        set(l, hx + 2, g + 2, hz + 1, b(Blocks.CHEST));
        set(l, hx + 3, g + 2, hz + 1, b(Blocks.FURNACE));
        set(l, hx + w - 2, g + 3, hz + 1, b(Blocks.LANTERN));
        set(l, hx + 1, g + 5, hz + 1, b(Blocks.RED_BED).setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.SOUTH)
            .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        set(l, hx + 1, g + 5, hz + 2, b(Blocks.RED_BED).setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.SOUTH)
            .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
        set(l, hx + w / 2, g + 6, hz + dpt / 2, b(Blocks.LANTERN));
        set(l, hx + w - 2, g + 5, hz + 1, b(Blocks.LADDER).setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.SOUTH));
        for (int y = g + 2; y <= g + 3; y++) set(l, hx + w - 2, y, hz + 1, b(Blocks.LADDER).setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.SOUTH));
        set(l, hx + w - 2, g + 4, hz + 1, b(Blocks.AIR));
        // garden: flowers and a hedge
        Block[] flowers = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.OXEYE_DAISY};
        for (int i = 0; i < 6; i++) set(l, x0 + 1 + i * 2, g + 1, z0 + 1, b(flowers[(i + num) % flowers.length]));
        for (int z = z0 + 11; z < z0 + 16; z++) set(l, x0, g + 1, z, b(Blocks.AZALEA_LEAVES).setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        set(l, x0 + 1, g + 1, z0 + 1, b(Blocks.YELLOW_BANNER));   // for sale until someone claims it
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
