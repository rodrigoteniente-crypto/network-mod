package com.rodsquare.network;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import static com.rodsquare.network.Ui.*;

/**
 * Standing on a house or lot for sale: a card rises with what it is, what it costs and what you have.
 * Hold [E] to buy (a quick tap still opens the inventory); the card fades out when you walk away.
 */
public final class Lots {
    static final long HOLD = 900;
    static long holdStart, changeAt;
    static boolean holding, fired, showing;

    static boolean buyable(Minecraft mc) {
        return mc.level != null && mc.level.dimension() == Plots.WORLD && NetworkMod.clientPlot.here() == NetworkMod.PlotInfo.HERE_BUYABLE;
    }

    /** In your own house with loot at risk: the same card offers to secure it. */
    static boolean securable(Minecraft mc) {
        return mc.level != null && mc.player != null && MenuScreen.mine(NetworkMod.clientPlot) && NHud.risk() > 0;
    }

    static boolean secure;

    static void holdE(Minecraft mc) {
        long now = Util.getMillis();
        boolean sec = mc.screen == null && !buyable(mc) && securable(mc);
        boolean b = (buyable(mc) || sec) && mc.screen == null;
        if (b != showing || sec != secure && b) { showing = b; changeAt = now; }
        if (b) secure = sec;
        if (!b) { holding = false; return; }
        while (mc.options.keyInventory.consumeClick()) if (!holding) { holding = true; fired = false; holdStart = now; }
        boolean down = mc.options.keyInventory.isDown();
        if (holding && down && !fired && now - holdStart > HOLD) {
            fired = true;
            if (secure) NetClient.send("secure", null);
            else PacketDistributor.sendToServer(new NetworkMod.Action(NetworkMod.BUY_LOT, ""));
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.4f, 0.5f));
        }
        if (holding && !down) {
            holding = false;
            if (!fired && now - holdStart < HOLD) mc.setScreen(new InventoryScreen(mc.player));
        }
    }

    /** House number of the lot under the player (0 = plain lot), from the lot map. */
    static int house(Minecraft mc) {
        Integer i = Plots.lotIndex(mc.player.getBlockX(), Plots.OX), j = Plots.lotIndex(mc.player.getBlockZ(), Plots.OZ);
        if (i == null || j == null) return 0;
        for (String part : NetworkMod.clientLots.split(";")) {
            String[] v = part.split(",");
            if (v.length >= 4 && v[0].equals(i.toString()) && v[1].equals(j.toString())) try { return Integer.parseInt(v[3]); } catch (NumberFormatException ignored) { }
        }
        return 0;
    }

    static void draw(GuiGraphics g, Minecraft mc, long now) {
        long t = now - changeAt;
        float a = showing ? easeOut(t / 350f) : 1 - easeOut(t / 300f);
        if (a <= 0.01f || mc.player == null) return;
        if (secure) { drawSecure(g, mc, now, a); return; }
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        boolean first = pi.myLots() == 0, takeover = !pi.host().isEmpty();
        int price = first ? Plots.HOME_PRICE : Plots.LOT_PRICE;
        int have = mc.player.getInventory().countItem(Items.DIAMOND);
        int num = house(mc);
        String head = takeover ? "LOTE DE " + pi.host().toUpperCase() : num > 0 ? "CASA " + String.format("%02d", num) : first ? "LOTE LIBRE" : "LOTE VECINO";
        String what = takeover ? "Su casa se muda entera a un lote libre y este pasa a ser tuyo."
            : first ? (num > 0 ? "Casa lista para vivir. Acá asegurás tu botín y mejorás tu progreso." : "Tu primer lote: acá construís, asegurás tu botín y mejorás.")
            : "Pegado a tu terreno: sumalo para agrandar tu casa.";
        int W = g.guiWidth(), cw = Math.min(260, W - 40), x = W / 2 - cw / 2, h = 62;
        int y = g.guiHeight() - 58 - h + Math.round((1 - a) * 14);
        g.fill(x, y, x + cw, y + h, alpha(0xF0070707, a));
        g.renderOutline(x, y, cw, h, alpha(LINE, a));
        g.fill(x, y, x + 4, y + h, alpha(YELLOW, a));
        label(g, "EN VENTA", x + 12, y + 6, 1f, alpha(YELLOW, a));
        label(g, head, x + 12, y + 16, 1.6f, alpha(TEXT, a));
        // price chip
        String pr = String.valueOf(price);
        int px = x + cw - 12 - width(pr, 1.6f) - 14;
        ClientEvents.icon(g, Items.DIAMOND, px, y + 12, 0.75f);
        label(g, pr, px + 14, y + 12, 1.6f, alpha(have >= price ? CYAN : RED, a));
        g.drawString(mc.font, ClientEvents.mono(what), x + 12, y + 33, alpha(SOFT, a), false);
        // hold-to-buy bar
        float hold = holding && !fired ? Math.min(1, (now - holdStart) / (float) HOLD) : fired ? 1 : 0;
        int by = y + h - 14;
        String chip = "E", act = have >= price || mc.player.hasPermissions(2) ? "MANTENÉ PARA COMPRAR" : "TE FALTAN " + (price - have) + " DIAMANTES";
        g.fill(x + 12, by - 1, x + 12 + width(chip, 1) + 8, by + 9, alpha(TEXT, a));
        label(g, chip, x + 16, by, 1f, alpha(INK, a));
        label(g, act, x + 12 + width(chip, 1) + 14, by, 1f, alpha(have >= price ? TEXT : MUTED, a));
        int bw = 70, bx = x + cw - 12 - bw;
        g.fill(bx, by + 3, bx + bw, by + 5, alpha(LINE, a));
        g.fill(bx, by + 3, bx + Math.round(bw * hold), by + 5, alpha(YELLOW, a));
    }

    /** In your house with loot at risk: what you'd secure and the fee. */
    static void drawSecure(GuiGraphics g, Minecraft mc, long now, float a) {
        int risk = NHud.risk(), have = mc.player.getInventory().countItem(Items.DIAMOND);
        int W = g.guiWidth(), cw = Math.min(260, W - 40), x = W / 2 - cw / 2, h = 62;
        int y = g.guiHeight() - 58 - h + Math.round((1 - a) * 14);
        g.fill(x, y, x + cw, y + h, alpha(0xF0070707, a));
        g.renderOutline(x, y, cw, h, alpha(LINE, a));
        g.fill(x, y, x + 4, y + h, alpha(RED, a));
        label(g, "TU CASA", x + 12, y + 6, 1f, alpha(YELLOW, a));
        label(g, "ASEGURAR BOTÍN", x + 12, y + 16, 1.6f, alpha(TEXT, a));
        String pr = String.valueOf(Loot.FEE);
        int px = x + cw - 12 - width(pr, 1.6f) - 14;
        ClientEvents.icon(g, Items.DIAMOND, px, y + 12, 0.75f);
        label(g, pr, px + 14, y + 12, 1.6f, alpha(have >= Loot.FEE ? CYAN : RED, a));
        g.drawString(mc.font, ClientEvents.mono(risk + (risk == 1 ? " objeto en riesgo pasa" : " objetos en riesgo pasan") + " a estar a salvo y se guarda tu progreso."), x + 12, y + 33, alpha(SOFT, a), false);
        float hold = holding && !fired ? Math.min(1, (now - holdStart) / (float) HOLD) : fired ? 1 : 0;
        int by = y + h - 14;
        String act = have >= Loot.FEE || mc.player.hasPermissions(2) ? "MANTENÉ PARA ASEGURAR" : "TE FALTAN " + (Loot.FEE - have) + " DIAMANTES";
        g.fill(x + 12, by - 1, x + 12 + width("E", 1) + 8, by + 9, alpha(TEXT, a));
        label(g, "E", x + 16, by, 1f, alpha(INK, a));
        label(g, act, x + 12 + width("E", 1) + 14, by, 1f, alpha(TEXT, a));
        int bw = 70, bx = x + cw - 12 - bw;
        g.fill(bx, by + 3, bx + bw, by + 5, alpha(LINE, a));
        g.fill(bx, by + 3, bx + Math.round(bw * hold), by + 5, alpha(RED, a));
    }
}
