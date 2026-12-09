package com.rodsquare.network.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Client: players only get "Suyo", "Nueva pintura" and "Marco"; the Jugadores and Paquetes de datos tabs are gone. The server enforces it too. */
@Pseudo
@Mixin(targets = "net.conczin.immersive_paintings.client.gui.ImmersivePaintingScreen")
public abstract class PaintScreenMixin extends Screen {
    protected PaintScreenMixin(Component c) { super(c); }

    private static boolean network$op() { var pl = Minecraft.getInstance().player; return pl != null && pl.hasPermissions(2); }

    private static boolean network$hidden(String s) { s = s.toLowerCase(); return s.contains("player") || s.contains("datapack") || s.contains("jugador") || s.contains("paquete"); }

    @Inject(method = "setPage", at = @At("HEAD"), cancellable = true, require = 0)
    private void network$page(@Coerce Object page, CallbackInfo ci) {
        if (network$op() || !(page instanceof Enum<?> e) || !(e.name().equals("PLAYERS") || e.name().equals("DATAPACKS"))) return;
        ci.cancel();
        try {
            for (var m : getClass().getMethods()) if (m.getName().equals("setPage")) { m.invoke(this, Enum.valueOf(e.getDeclaringClass().asSubclass(Enum.class), "YOURS")); return; }
        } catch (Exception ignored) { }
    }

    @Inject(method = {"rebuild", "init"}, at = @At("TAIL"), require = 0)
    private void network$tabs(CallbackInfo ci) {
        if (network$op()) return;
        for (var w : java.util.List.copyOf(children())) {
            if (!(w instanceof AbstractWidget b)) continue;
            Component m = b.getMessage();
            String key = m.getContents() instanceof TranslatableContents t ? t.getKey() : "";
            if (network$hidden(key) || network$hidden(m.getString())) removeWidget(w);
        }
    }
}
