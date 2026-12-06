package com.rodsquare.network;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;

/** With the ESC menu up the game behind goes black and white, and only its reds stay. */
final class Noir {
    private Noir() { }

    static PostChain chain;
    static int w, h;
    static boolean failed;
    static long startAt, lastAt;

    // shortcut: the chain is built once and not rebuilt on a resource reload (F3+T); rebuild it there if that ever matters
    static void apply(float pt) {
        if (failed) return;
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        if (now - lastAt > 200) startAt = now;
        lastAt = now;
        try {
            if (chain == null) { chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), mc.getMainRenderTarget(), ResourceLocation.fromNamespaceAndPath("network", "shaders/post/noir.json")); w = -1; }
            if (w != mc.getWindow().getWidth() || h != mc.getWindow().getHeight()) { w = mc.getWindow().getWidth(); h = mc.getWindow().getHeight(); chain.resize(w, h); }
            chain.setUniform("Amount", Ui.easeOut((now - startAt) / 350f));
            chain.process(pt);
        } catch (Exception e) { failed = true; NetworkMod.LOG.warn("noir failed: {}", e.toString()); }
        mc.getMainRenderTarget().bindWrite(false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }
}
