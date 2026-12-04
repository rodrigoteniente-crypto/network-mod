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
    public static final int GO_PLOT = 0, GO_SPAWN = 1, DEPOSIT = 2, WITHDRAW = 3, GO_WORLD = 4;
    public static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** Client-side copy of the deposited balance, updated by the server. */
    public static volatile long clientBalance;

    public record Balance(long v) implements CustomPacketPayload {
        public static final Type<Balance> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "balance"));
        public static final StreamCodec<FriendlyByteBuf, Balance> CODEC = ByteBufCodecs.VAR_LONG.<FriendlyByteBuf>cast().map(Balance::new, Balance::v);
        @Override public Type<Balance> type() { return TYPE; }
    }

    public record Action(int id) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "action"));
        public static final StreamCodec<FriendlyByteBuf, Action> CODEC = ByteBufCodecs.VAR_INT.<FriendlyByteBuf>cast().map(Action::new, Action::id);
        @Override public Type<Action> type() { return TYPE; }
    }

    public NetworkMod(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("2")
            .playToServer(Action.TYPE, Action.CODEC, (a, ctx) -> ctx.enqueueWork(() -> {
                ServerPlayer p = (ServerPlayer) ctx.player();
                switch (a.id()) {
                    case DEPOSIT -> Economy.deposit(p);
                    case WITHDRAW -> Economy.withdraw(p);
                    default -> Plots.handle(p, a.id());
                }
            }))
            .playToClient(Balance.TYPE, Balance.CODEC, (b, ctx) -> clientBalance = b.v()));
        NeoForge.EVENT_BUS.register(Plots.class);
        NeoForge.EVENT_BUS.register(Economy.class);
        NeoForge.EVENT_BUS.register(Lobby.class);
    }
}
