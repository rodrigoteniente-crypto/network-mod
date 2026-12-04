package com.rodsquare.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod("network")
public class NetworkMod {
    public static final int GO_PLOT = 0, GO_SPAWN = 1;

    public record Action(int id) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "action"));
        public static final StreamCodec<FriendlyByteBuf, Action> CODEC = ByteBufCodecs.VAR_INT.<FriendlyByteBuf>cast().map(Action::new, Action::id);
        @Override public Type<Action> type() { return TYPE; }
    }

    public NetworkMod(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1").playToServer(Action.TYPE, Action.CODEC,
            (a, ctx) -> ctx.enqueueWork(() -> Plots.handle((ServerPlayer) ctx.player(), a.id()))));
        NeoForge.EVENT_BUS.register(Plots.class);
    }
}
