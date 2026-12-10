package com.rodsquare.network;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** What a radio on the floor plays: its station, on or off (kept in the item too: it goes back with it). */
public class RadioBlockEntity extends BlockEntity {
    String station = "";
    boolean on;
    int vol = 100;

    public RadioBlockEntity(BlockPos pos, BlockState state) { super(NetworkMod.RADIO_BE.get(), pos, state); }

    void from(ItemStack st) {
        CompoundTag r = st.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(Radios.TAG);
        station = r.getString("s"); on = r.getBoolean("on"); vol = r.contains("v") ? r.getInt("v") : 100;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        CompoundTag c = new CompoundTag();
        c.putString("s", station); c.putBoolean("on", on); c.putInt("v", vol);
        t.put(Radios.TAG, c);   // (the loot table copies it back into the item)
    }

    @Override
    protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        CompoundTag c = t.getCompound(Radios.TAG);
        station = c.getString("s"); on = c.getBoolean("on"); vol = c.contains("v") ? c.getInt("v") : 100;
    }

    @Override
    public void onLoad() { super.onLoad(); if (level != null && !level.isClientSide) Radios.PLACED.add(this); }
    @Override
    public void setRemoved() { super.setRemoved(); Radios.PLACED.remove(this); }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveWithoutMetadata(r); }
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
