package com.rodsquare.network;

import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.LocationalAudioChannel;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * The televisions' sound, through Simple Voice Chat (already in the pack): the one showing encodes what their PC plays
 * (Opus, 20 ms at a time) and the server plays it at the TV, heard near it, lower farther away. Only touched when the
 * voice chat is loaded (Tv.SVC), so nothing breaks without it.
 */
@ForgeVoicechatPlugin
public class TvVoice implements VoicechatPlugin {
    static volatile VoicechatApi api;
    static volatile VoicechatServerApi server;

    @Override
    public String getPluginId() { return "network"; }

    @Override
    public void initialize(VoicechatApi a) { api = a; }

    @Override
    public void registerEvents(EventRegistration r) {
        r.registerEvent(VoicechatServerStartedEvent.class, e -> {
            server = e.getVoicechat();
            try { server.registerVolumeCategory(server.volumeCategoryBuilder().setId("network_tv").setName("Televisiones").setDescription("El sonido de las teles de NETWORK").build()); }   // (its own volume in the voice chat's settings)
            catch (Throwable t) { NetworkMod.LOG.warn("tele: sin categoría de volumen ({})", t.toString()); }
        });
        try {   // (players' side) a TV's sound through the walls between you and it, with your room's echo
            r.registerEvent(de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent.LocationalSound.class, e -> {
                var at = e.getPosition();
                e.setRawAudio(TvRay.sound(e.getId(), at.getX(), at.getY(), at.getZ(), e.getRawAudio()));
            });
        } catch (Throwable t) { NetworkMod.LOG.warn("tele: sin sonido por rayos ({})", t.toString()); }
    }

    /** Where a TV's sound comes from; null if the voice chat is not up. Not sent back to the one showing (they hear their PC). */
    static void distance(Object ch, int d) { if (ch instanceof LocationalAudioChannel c) c.setDistance(d); }
    static Object channel(ServerLevel l, BlockPos pos, UUID streamer, java.util.function.BooleanSupplier selfToo, int hear) {
        VoicechatServerApi s = server;
        if (s == null) return null;
        LocationalAudioChannel ch = s.createLocationalAudioChannel(UUID.randomUUID(), s.fromServerLevel(l), s.createPosition(pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5));
        if (ch == null) return null;
        ch.setDistance((float) hear);
        ch.setCategory("network_tv");
        ch.setFilter(pl -> selfToo.getAsBoolean() || !pl.getUuid().equals(streamer));
        return ch;
    }

    static void send(Object ch, byte[] opus) { ((LocationalAudioChannel) ch).send(opus); }

    /** On the side showing: an Opus encoder (48 kHz, mono, 960 samples a frame), or null. */
    static Object encoder() { VoicechatApi a = api; return a == null ? null : a.createEncoder(de.maxhenkel.voicechat.api.opus.OpusEncoderMode.AUDIO); }   // (for music and films, not voices)
    static byte[] encode(Object enc, short[] pcm) { return ((OpusEncoder) enc).encode(pcm); }
    static void close(Object enc) { ((OpusEncoder) enc).close(); }
}
