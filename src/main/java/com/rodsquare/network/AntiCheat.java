package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Fair play, decided by the server (what runs on a player's computer can always be changed, so nothing here trusts it
 * more than it must).
 *
 * Ores nobody could see are not sent: a chunk goes out with every ore that is shut in on its six sides drawn as the
 * rock next to it, and the real block follows the moment one of those sides opens. X-ray, by a mod or by a resource
 * pack, has nothing to show.
 *
 * And who comes in says what they run (mods and resource packs). The list of what is allowed is the first operator's
 * own (kept in network-allowed.txt in the server's folder: delete it to learn it again); anything else, a known cheat
 * by name, or saying nothing at all, and they are shown the door with the reason. A changed client can lie here: this
 * part stops the ordinary cheater, the first part does not depend on it.
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = "network")
public final class AntiCheat {
    static final String[] BAD = {"xray", "x-ray", "x_ray", "wurst", "meteor", "baritone", "freecam", "aristois", "bleachhack", "liquidbounce", "killaura", "cheat", "hack", "seedcrack", "nofall", "autoclick"};
    static final Path FILE = Path.of("network-allowed.txt");
    static final Map<UUID, Integer> WAITING = new HashMap<>();
    static Set<String> allowed;

    static boolean ore(BlockState s) { return s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || s.is(Blocks.ANCIENT_DEBRIS); }
    static boolean solid(BlockState s) { return s.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO); }

    /** A chunk's section as it is sent (in place of the section's own writing; the same size, so nothing else changes). */
    public static void write(LevelChunkSection sec, FriendlyByteBuf buf, LevelChunk chunk) {
        if (!(chunk.getLevel() instanceof ServerLevel lv) || !lv.getServer().isSameThread() || !sec.maybeHas(AntiCheat::ore)) { sec.write(buf); return; }
        LevelChunkSection[] all = chunk.getSections();
        int si = 0;
        while (si < all.length && all[si] != sec) si++;
        if (si == all.length) { sec.write(buf); return; }
        int y0 = chunk.getSectionYFromSectionIndex(si) << 4, x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ(), count = 0;
        PalettedContainer<BlockState> out = sec.getStates().copy();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            BlockState st = sec.getBlockState(x, y, z);
            if (!st.isAir()) count++;
            if (!ore(st)) continue;
            BlockState like = null;   // the rock it is drawn as: a neighbour in this same section, so the section's list of blocks does not grow
            boolean hidden = true;
            for (Direction d : Direction.values()) {
                int nx = x + d.getStepX(), ny = y + d.getStepY(), nz = z + d.getStepZ();
                BlockState n;
                if ((nx | ny | nz) >= 0 && nx < 16 && ny < 16 && nz < 16) { n = sec.getBlockState(nx, ny, nz); if (like == null && !ore(n)) like = n; }
                else if (nx >= 0 && nx < 16 && nz >= 0 && nz < 16) n = chunk.getBlockState(at.set(x0 + nx, y0 + ny, z0 + nz));
                else { LevelChunk o = lv.getChunkSource().getChunkNow((x0 + nx) >> 4, (z0 + nz) >> 4); n = o == null ? null : o.getBlockState(at.set(x0 + nx, y0 + ny, z0 + nz)); }
                if (n == null || !solid(n)) { hidden = false; break; }
            }
            if (hidden && like != null && solid(like)) out.getAndSetUnchecked(x, y, z, like);
        }
        buf.writeShort(count);
        out.write(buf);
        sec.getBiomes().write(buf);
    }

    /** A block changed: the ores beside it may be in sight now, so those who are near are told what they really are. */
    static void reveal(net.minecraft.world.level.LevelAccessor l, BlockPos p) {
        if (!(l instanceof ServerLevel lv) || !lv.getServer().isSameThread()) return;   // only on the server's own thread: from another, asking for a chunk can lock the server up
        for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            LevelChunk c = lv.getChunkSource().getChunkNow(n.getX() >> 4, n.getZ() >> 4);
            if (c != null && ore(c.getBlockState(n))) lv.getChunkSource().blockChanged(n);
        }
    }
    @SubscribeEvent public static void changed(BlockEvent.NeighborNotifyEvent e) { reveal(e.getLevel(), e.getPos()); }
    @SubscribeEvent public static void broken(BlockEvent.BreakEvent e) { reveal(e.getLevel(), e.getPos()); }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p && p.server.isDedicatedServer()) WAITING.put(p.getUUID(), p.server.getTickCount()); }
    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) { WAITING.remove(e.getEntity().getUUID()); }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        var s = e.getServer();
        if (s.getTickCount() % 20 != 0 || WAITING.isEmpty()) return;
        for (var w : new HashMap<>(WAITING).entrySet()) if (s.getTickCount() - w.getValue() > 400) {   // 20 s and it has not said what it runs: it is not the pack
            WAITING.remove(w.getKey());
            ServerPlayer p = s.getPlayerList().getPlayer(w.getKey());
            if (p != null) out(p, "no respondió qué mods usa", "Entrá con el modpack NETWORK, sin cambios.");
        }
    }

    /** Typed commands: players get only private messages (and the voice chat's groups); the rest is for operators. */
    static final Set<String> FREE = Set.of("msg", "tell", "w", "voicechat");

    @SubscribeEvent
    public static void command(net.neoforged.neoforge.event.CommandEvent e) {
        var src = e.getParseResults().getContext().getSource();
        if (!(src.getEntity() instanceof ServerPlayer p) || p.hasPermissions(2)) return;
        String root = e.getParseResults().getReader().getString().trim().replaceFirst("^/", "").split(" ")[0].toLowerCase(java.util.Locale.ROOT);
        if (root.contains(":")) root = root.substring(root.indexOf(':') + 1);
        if (FREE.contains(root)) return;
        e.setCanceled(true);
        Fx.err(p, "COMANDOS", "En NETWORK los comandos son sólo del admin. Podés usar /msg.");
    }

    static void out(ServerPlayer p, String why, String say) {
        NetworkMod.LOG.warn("juego limpio: {} afuera: {}", p.getGameProfile().getName(), why);
        for (ServerPlayer t : p.server.getPlayerList().getPlayers()) if (t != p && t.hasPermissions(2)) Fx.toast(t, Fx.RED, "JUEGO LIMPIO", p.getGameProfile().getName() + " afuera|" + why);
        if (!p.hasPermissions(2)) p.connection.disconnect(Component.literal("NETWORK · JUEGO LIMPIO\n\n" + say));
    }

    /** 0.58.1 -> 0.58: a fix that only touches the players' side (the third number) does not need the server restarted to let them in. */
    static String minor(String v) { int a = v.indexOf('.'), b = a < 0 ? -1 : v.indexOf('.', a + 1); return b < 0 ? v : v.substring(0, b); }

    /** What the player's game says it runs: {"m": "mod,mod,...", "p": "pack,pack,..."}. */
    static void hello(ServerPlayer p, JsonObject o) {
        if (WAITING.remove(p.getUUID()) == null) return;
        String mine = net.neoforged.fml.ModList.get().getModContainerById("network").map(c -> c.getModInfo().getVersion().toString()).orElse("?");
        String theirs = "";
        for (String m : Net.s(o, "m", "").split(",")) if (m.trim().startsWith("network@")) theirs = m.trim().substring(8);
        if (!minor(mine).equals(minor(theirs))) { out(p, "tiene el modpack " + (theirs.isEmpty() ? "viejo" : theirs) + " y el servidor " + mine, "Tu modpack es " + (theirs.isEmpty() ? "viejo" : "el " + theirs) + ". Bajá el " + mine + " de rodsquare.online/network y volvé a entrar."); return; }
        Set<String> has = new TreeSet<>();
        for (String m : Net.s(o, "m", "").split(",")) if (!m.isBlank()) has.add("m:" + m.trim());
        for (String m : Net.s(o, "p", "").split(",")) if (!m.isBlank()) has.add("p:" + m.trim());
        try {
            if (allowed == null && Files.exists(FILE)) { allowed = new TreeSet<>(Files.readAllLines(FILE)); if (allowed.stream().noneMatch(a -> a.startsWith("m:network@"))) allowed = null; }   // a list from before versions were sent: learnt again
            if (allowed == null && p.hasPermissions(2) && has.size() > 3) { allowed = new TreeSet<>(has); Files.write(FILE, has); NetworkMod.LOG.info("juego limpio: lista aprendida de {} ({} entradas)", p.getGameProfile().getName(), has.size()); }
        } catch (Exception x) { NetworkMod.LOG.warn("juego limpio: {}", x.toString()); }
        for (String h : has) {
            String low = h.toLowerCase(java.util.Locale.ROOT);
            for (String b : BAD) if (low.contains(b)) { out(p, "usa " + h, "No se puede entrar con: " + h.substring(2)); return; }
        }
        for (String h : has) if (h.startsWith("p:file/")) { out(p, "usa el paquete de recursos " + h.substring(7), "No se pueden usar paquetes de texturas (evita el x-ray). Sacá " + h.substring(7) + " en Opciones → Paquetes de recursos."); return; }   // any texture pack of one's own: out, whatever the list says
        if (allowed == null) return;
        for (String h : has) if (!allowed.contains(h) && !(h.startsWith("m:network@"))) { out(p, "tiene " + h + ", que no es del modpack", (h.startsWith("p:") ? "Sacá este paquete de recursos: " : "Sacá este mod, no es del modpack NETWORK: ") + h.substring(2)); return; }
    }
}
