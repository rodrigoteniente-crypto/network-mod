package com.rodsquare.network;

import io.netty.buffer.ByteBuf;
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
    public static final int GO_PLOT = 0, GO_SPAWN = 1, DEPOSIT = 2, WITHDRAW = 3, GO_WORLD = 4,
        INVITE = 5, UNINVITE = 6, VISIT = 7, UPGRADE = 8, INTERACT = 9, BUY_LOT = 10, OPEN = 11;
    public static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    // client-side state pushed by the server
    public static volatile long clientBalance;
    public static volatile PlotInfo clientPlot = PlotInfo.NONE;

    public record Balance(long v) implements CustomPacketPayload {
        public static final Type<Balance> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "balance"));
        public static final StreamCodec<ByteBuf, Balance> CODEC = ByteBufCodecs.VAR_LONG.map(Balance::new, Balance::v);
        @Override public Type<Balance> type() { return TYPE; }
    }

    /** Action with an optional text argument (player name). */
    public record Action(int id, String arg) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "action"));
        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Action::id, ByteBufCodecs.stringUtf8(32), Action::arg, Action::new);
        @Override public Type<Action> type() { return TYPE; }
    }

    /** Plot the player stands in (host empty = none) + their own invite list, for HUD and menu. */
    /** state = myLots * 4 + HERE_*. */
    public record PlotInfo(String host, int guests, int limit, String myGuests, String invitedTo, int state) implements CustomPacketPayload {
        static final int HERE_NONE = 0, HERE_BUYABLE = 1, HERE_FREE = 2, HERE_OWNED = 3;
        static final PlotInfo NONE = new PlotInfo("", 0, 0, "", "", 0);
        int myLots() { return state >> 2; }
        int here() { return state & 3; }
        public static final Type<PlotInfo> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "plot"));
        public static final StreamCodec<ByteBuf, PlotInfo> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, PlotInfo::host, ByteBufCodecs.VAR_INT, PlotInfo::guests, ByteBufCodecs.VAR_INT, PlotInfo::limit,
            ByteBufCodecs.STRING_UTF8, PlotInfo::myGuests, ByteBufCodecs.STRING_UTF8, PlotInfo::invitedTo, ByteBufCodecs.VAR_INT, PlotInfo::state, PlotInfo::new);
        @Override public Type<PlotInfo> type() { return TYPE; }
    }

    public record Toast(int accent, String title, String body) implements CustomPacketPayload {
        public static final Type<Toast> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "toast"));
        public static final StreamCodec<ByteBuf, Toast> CODEC = StreamCodec.composite(ByteBufCodecs.INT, Toast::accent, ByteBufCodecs.STRING_UTF8, Toast::title, ByteBufCodecs.STRING_UTF8, Toast::body, Toast::new);
        @Override public Type<Toast> type() { return TYPE; }
    }

    public record Fade() implements CustomPacketPayload {
        public static final Type<Fade> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "fade"));
        public static final StreamCodec<ByteBuf, Fade> CODEC = StreamCodec.unit(new Fade());
        @Override public Type<Fade> type() { return TYPE; }
    }

    public record Ranking(String csv) implements CustomPacketPayload {
        public static final Type<Ranking> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "ranking"));
        public static final StreamCodec<ByteBuf, Ranking> CODEC = ByteBufCodecs.STRING_UTF8.map(Ranking::new, Ranking::csv);
        @Override public Type<Ranking> type() { return TYPE; }
    }

    public static volatile String clientRanking = "";
    public static volatile boolean clientLive;
    public static volatile String clientLots = "";

    public record LotMap(String csv) implements CustomPacketPayload {
        public static final Type<LotMap> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "lots"));
        public static final StreamCodec<ByteBuf, LotMap> CODEC = ByteBufCodecs.STRING_UTF8.map(LotMap::new, LotMap::csv);
        @Override public Type<LotMap> type() { return TYPE; }
    }

    public record Live(boolean on) implements CustomPacketPayload {
        public static final Type<Live> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "live"));
        public static final StreamCodec<ByteBuf, Live> CODEC = ByteBufCodecs.BOOL.map(Live::new, Live::on);
        @Override public Type<Live> type() { return TYPE; }
    }

    public record Msg(String kind, String json) implements CustomPacketPayload {
        public static final Type<Msg> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "msg"));
        public static final StreamCodec<ByteBuf, Msg> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Msg::kind, ByteBufCodecs.stringUtf8(1 << 20), Msg::json, Msg::new);
        @Override public Type<Msg> type() { return TYPE; }
    }

    /** A slice of a file (images, GIFs) moving between client and server; key = content hash. */
    public record Blob(String key, int part, int total, byte[] data) implements CustomPacketPayload {
        public static final Type<Blob> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "blob"));
        public static final StreamCodec<ByteBuf, Blob> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Blob::key, ByteBufCodecs.VAR_INT, Blob::part,
            ByteBufCodecs.VAR_INT, Blob::total, ByteBufCodecs.byteArray(40000), Blob::data, Blob::new);
        @Override public Type<Blob> type() { return TYPE; }
    }

    /** A piece of a television's picture (JPEG), from the one showing to the server and on to those near the TV. */
    public record TvFrame(long pos, int frame, int part, int parts, byte[] data) implements CustomPacketPayload {
        public static final Type<TvFrame> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "tvf"));
        public static final StreamCodec<ByteBuf, TvFrame> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, TvFrame::pos, ByteBufCodecs.VAR_INT, TvFrame::frame, ByteBufCodecs.VAR_INT, TvFrame::part,
            ByteBufCodecs.VAR_INT, TvFrame::parts, ByteBufCodecs.byteArray(32000), TvFrame::data, TvFrame::new);
        @Override public Type<TvFrame> type() { return TYPE; }
    }
    /** 20 ms of a television's sound (Opus), to the server (which plays it at the TV through the voice chat). */
    public record TvAudio(long pos, byte[] data) implements CustomPacketPayload {
        public static final Type<TvAudio> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "tva"));
        public static final StreamCodec<ByteBuf, TvAudio> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, TvAudio::pos, ByteBufCodecs.byteArray(4000), TvAudio::data, TvAudio::new);
        @Override public Type<TvAudio> type() { return TYPE; }
    }

    /** MODO JUEGO: a player's joystick (its buttons as bits) for seat 2-4 of a TV, to the server and on to the one showing. */
    public record TvPad(long pos, int seat, int bits) implements CustomPacketPayload {
        public static final Type<TvPad> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("network", "tvp"));
        public static final StreamCodec<ByteBuf, TvPad> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, TvPad::pos, ByteBufCodecs.VAR_INT, TvPad::seat, ByteBufCodecs.VAR_INT, TvPad::bits, TvPad::new);
        @Override public Type<TvPad> type() { return TYPE; }
    }

    public static final net.neoforged.neoforge.registries.DeferredRegister.Blocks BLOCKS = net.neoforged.neoforge.registries.DeferredRegister.createBlocks("network");
    public static final net.neoforged.neoforge.registries.DeferredRegister.Items ITEMS = net.neoforged.neoforge.registries.DeferredRegister.createItems("network");
    public static final net.neoforged.neoforge.registries.DeferredBlock<ComputerBlock> COMPUTER = BLOCKS.register("computer",
        () -> new ComputerBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().strength(-1f, 3600000f).lightLevel(s -> 10)
            .sound(net.minecraft.world.level.block.SoundType.METAL).noLootTable().noOcclusion()
        .lightLevel(s -> s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT) ? 10 : 1)));
    static { ITEMS.registerSimpleBlockItem(COMPUTER); }
    public static final net.neoforged.neoforge.registries.DeferredBlock<TvBlock> TV = BLOCKS.register("tv",
        () -> new TvBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().strength(1.2f, 6f).sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion()));
    public static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.BlockItem> TV_ITEM = ITEMS.registerSimpleBlockItem(TV);
    public static final net.neoforged.neoforge.registries.DeferredBlock<RadioBlock> RADIO = BLOCKS.register("radio",
        () -> new RadioBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().strength(0.6f, 3f).sound(net.minecraft.world.level.block.SoundType.WOOD).noOcclusion()));
    public static final net.neoforged.neoforge.registries.DeferredItem<RadioItem> RADIO_ITEM = ITEMS.register("radio", () -> new RadioItem(RADIO.get(), new net.minecraft.world.item.Item.Properties().stacksTo(1)));
    public static final net.neoforged.neoforge.registries.DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES =
        net.neoforged.neoforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, "network");
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<TvBlockEntity>> TV_BE =
        BLOCK_ENTITIES.register("tv", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(TvBlockEntity::new, TV.get()).build(null));
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<RadioBlockEntity>> RADIO_BE =
        BLOCK_ENTITIES.register("radio", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(RadioBlockEntity::new, RADIO.get()).build(null));

    /** Client UI queues; filled on the main thread by the payload handlers. */
    public static final java.util.ArrayDeque<Toast> toasts = new java.util.ArrayDeque<>();
    public static volatile long fadeAt;

    static void action(ServerPlayer p, int id, String arg) {
        switch (id) {
            case DEPOSIT, WITHDRAW -> Audit.alert(p, 2, "banco-cerrado", "pidió " + (id == DEPOSIT ? "depositar" : "retirar") + ": el banco está cerrado (solo un cliente modificado lo manda)");   // (old balances still come back at login)
            case INTERACT -> Lobby.interact(p);
            default -> Plots.handle(p, id, arg);
        }
    }

    public NetworkMod(IEventBus modBus) {
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) try {   // new players: the voice chat starts set up, its English setup screen never cuts the arrival
            java.nio.file.Path vc = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("voicechat/voicechat-client.properties");
            java.nio.file.Path once = vc.resolveSibling("network-voz");   // the microphone opens by itself when you speak: with the setup skipped it was left on a key nobody knew (done once; after that it is the player's choice)
            if (!java.nio.file.Files.exists(vc)) { java.nio.file.Files.createDirectories(vc.getParent()); java.nio.file.Files.writeString(vc, "onboarding_finished=true\nmicrophone_activation_type=VOICE\n"); java.nio.file.Files.writeString(once, ""); }
            else if (!java.nio.file.Files.exists(once)) { java.nio.file.Files.writeString(vc, java.nio.file.Files.readString(vc).replace("microphone_activation_type=PTT", "microphone_activation_type=VOICE")); java.nio.file.Files.writeString(once, ""); }
        } catch (Exception ignored) { }
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("9")
            .playToServer(Action.TYPE, Action.CODEC, (a, ctx) -> ctx.enqueueWork(() -> action((ServerPlayer) ctx.player(), a.id(), a.arg())))
            .playToClient(Balance.TYPE, Balance.CODEC, (b, ctx) -> clientBalance = b.v())
            .playToClient(PlotInfo.TYPE, PlotInfo.CODEC, (b, ctx) -> clientPlot = b)
            .playToClient(Toast.TYPE, Toast.CODEC, (t, ctx) -> ctx.enqueueWork(() -> { if (toasts.size() < 6) toasts.add(t); }))
            .playToClient(Ranking.TYPE, Ranking.CODEC, (r, ctx) -> clientRanking = r.csv())
            .playToClient(Live.TYPE, Live.CODEC, (r, ctx) -> clientLive = r.on())
            .playToClient(LotMap.TYPE, LotMap.CODEC, (r, ctx) -> clientLots = r.csv())
            .playToClient(Fade.TYPE, Fade.CODEC, (f, ctx) -> fadeAt = net.minecraft.Util.getMillis())
            .playBidirectional(Msg.TYPE, Msg.CODEC, (m, ctx) -> {
                if (ctx.flow() == net.minecraft.network.protocol.PacketFlow.CLIENTBOUND) NetClient.msg(m);
                else Net.msg((ServerPlayer) ctx.player(), m);
            })
            .playBidirectional(Blob.TYPE, Blob.CODEC, (b, ctx) -> {
                if (ctx.flow() == net.minecraft.network.protocol.PacketFlow.CLIENTBOUND) NetClient.blob(b);
                else Media.blob((ServerPlayer) ctx.player(), b);
            })
            .playBidirectional(TvFrame.TYPE, TvFrame.CODEC, (f, ctx) -> {
                if (ctx.flow() == net.minecraft.network.protocol.PacketFlow.CLIENTBOUND) TvClient.frame(f);
                else Tv.frame((ServerPlayer) ctx.player(), f);
            })
            .playToServer(TvAudio.TYPE, TvAudio.CODEC, (a, ctx) -> Tv.audio((ServerPlayer) ctx.player(), a))
            .playBidirectional(TvPad.TYPE, TvPad.CODEC, (pd, ctx) -> {
                if (ctx.flow() == net.minecraft.network.protocol.PacketFlow.CLIENTBOUND) TvPadIn.apply(pd);
                else Tv.pad((ServerPlayer) ctx.player(), pd);
            }));
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        NeoForge.EVENT_BUS.register(Tv.class);
        NeoForge.EVENT_BUS.register(Loot.class);
        NeoForge.EVENT_BUS.register(Computers.class);
        NeoForge.EVENT_BUS.register(Social.class);
        NeoForge.EVENT_BUS.register(Radio.class);
        NeoForge.EVENT_BUS.register(Plots.class);
        NeoForge.EVENT_BUS.register(Economy.class);
        NeoForge.EVENT_BUS.register(Lobby.class);
        NeoForge.EVENT_BUS.register(Seats.class);
        NeoForge.EVENT_BUS.register(Feed.class);
        NeoForge.EVENT_BUS.register(Ledger.class);
        NeoForge.EVENT_BUS.register(Persist.class);
        NeoForge.EVENT_BUS.register(Watch.class);
    }
}
