package com.rodsquare.network;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.PacketDistributor;

/** Server-side feedback: toasts, sounds, particles and travel fades, all in one consistent voice. */
public final class Fx {
    static final int BONE = 0xD8C8A8, CYAN = 0x00E5FF, YELLOW = 0xFFD23F, RED = 0xFF0000, GREEN = 0x53FC18;

    static void toast(ServerPlayer p, int accent, String title, String body) {
        PacketDistributor.sendToPlayer(p, new NetworkMod.Toast(accent, title, body));
        sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 0.6f, 1.6f);
    }

    static void err(ServerPlayer p, String title, String body) {
        PacketDistributor.sendToPlayer(p, new NetworkMod.Toast(RED, title, body));
        p.displayClientMessage(net.minecraft.network.chat.Component.literal(body).withColor(RED), true);   // also over the hotbar, never missed
        sound(p, SoundEvents.AMETHYST_BLOCK_HIT, 0.8f, 0.6f);
    }

    static void sound(ServerPlayer p, SoundEvent s, float vol, float pitch) { p.playNotifySound(s, SoundSource.MASTER, vol, pitch); }

    static void burst(ServerPlayer p, ParticleOptions particle, int count) {
        ((ServerLevel) p.level()).sendParticles(particle, p.getX(), p.getY() + 1, p.getZ(), count, 0.35, 0.5, 0.35, 0.02);
    }

    /** Fade to black on the client, chime, then the actual teleport happens under the fade. */
    static void travel(ServerPlayer p) {
        PacketDistributor.sendToPlayer(p, new NetworkMod.Fade());
        sound(p, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7f, 0.8f);
    }
}
