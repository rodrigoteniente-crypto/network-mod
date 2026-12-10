package com.rodsquare.network;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Whose television it is (only its owner shows things on it). */
public class TvBlockEntity extends BlockEntity {
    UUID owner;
    String ownerName = "";

    public TvBlockEntity(BlockPos pos, BlockState state) { super(NetworkMod.TV_BE.get(), pos, state); }

    @Override
    protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (owner != null) t.putUUID("owner", owner);
        t.putString("name", ownerName);
    }

    @Override
    protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        owner = t.hasUUID("owner") ? t.getUUID("owner") : null;
        ownerName = t.getString("name");
    }

    @Override
    public void onLoad() { super.onLoad(); if (level != null && !level.isClientSide) Tv.TVS.add(this); }
    @Override
    public void setRemoved() { super.setRemoved(); Tv.TVS.remove(this); }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveWithoutMetadata(r); }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
