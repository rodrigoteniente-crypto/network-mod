package com.rodsquare.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static com.rodsquare.network.Ui.*;

/**
 * MI CASA on the notebook: one of your lots as the server sent it, drawn block by block from a corner and turning; its
 * chests outlined through the walls (when the scan passes, when the mouse is on the house, or always with RAYOS X, which
 * also turns the walls into a ghost); and, for the chest you pick, what it holds, the thing under the mouse turning in 3D.
 */
final class HouseView {
    private HouseView() { }

    record Box(int x, int y, int z, String name, int slots, int used, int n, List<ItemStack> items, List<Integer> counts) { }

    static final int W = 16, D = 16;
    static JsonObject data;
    static int lot, stamp, H = 1;
    static long askedAt, gotAt;
    static BlockState[] cells = new BlockState[0];
    static boolean[] boxAt = new boolean[0];
    static int[] models = new int[0], entities = new int[0];   // what is drawn: plain blocks; and the ones with a renderer of their own (chests, beds, banners)
    static final List<Box> boxes = new ArrayList<>();

    static float yaw, yawVel = 9, pitch = 30, zoom = 1, dragMoved;
    static long frameAt, selectedAt;
    static boolean xray, dragging;
    static int hover = -1, selected = -1;
    static Matrix4f L = new Matrix4f();
    static int vx, vy, vw, vh;       // where the view was drawn last: the mouse is read against it
    static int px, py, pw, chipRows;  // and the chest chips of the panel

    /** What it holds now is someone else's house (TVS EN VIVO): no chests, and MI CASA asks for yours again. */
    static boolean foreign;

    static void ask(int n, boolean force) {
        long now = Util.getMillis();
        if (!force && !foreign && n == lot && data != null && now - gotAt < 15000 || now - askedAt < 700) return;
        askedAt = now;
        NetClient.send("houseView", java.util.Map.of("n", n));
    }

    static void onData(JsonObject o) {
        if (o == null) return;
        foreign = false;
        int was = lot;
        data = o; gotAt = Util.getMillis(); stamp++;
        lot = NetClient.i(o, "n", 0);
        H = Math.max(1, NetClient.i(o, "h", 1));
        cells = new BlockState[W * D * H];
        JsonArray runs = NetClient.arr(o, "runs");
        int at = 0;
        for (int i = 0; i + 1 < runs.size() && at < cells.length; i += 2) {
            int id = runs.get(i).getAsInt(), c = runs.get(i + 1).getAsInt();
            BlockState st = id == 0 ? null : Block.stateById(id);
            if (st != null && (st.isAir() || st.getRenderShape() == RenderShape.INVISIBLE)) st = null;
            for (int j = 0; j < c && at < cells.length; j++) cells[at++] = st;
        }
        STUCK.clear();
        for (JsonElement je : NetClient.arr(o, "st")) {
            JsonObject t = je.getAsJsonObject();
            STUCK.add(new Object[]{NetClient.i(t, "x", 0), NetClient.i(t, "y", 0), NetClient.i(t, "z", 0), StickerScreen.world(NetClient.arr(t, "l")), StickerScreen.world(NetClient.arr(t, "d"))});
        }
        boxes.clear();
        boxAt = new boolean[cells.length];
        for (JsonElement je : NetClient.arr(o, "chests")) {
            JsonObject b = je.getAsJsonObject();
            List<ItemStack> items = new ArrayList<>();
            List<Integer> counts = new ArrayList<>();
            for (JsonElement ie : NetClient.arr(b, "items")) {
                JsonArray ia = ie.getAsJsonArray();
                ItemStack st = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(ia.get(0).getAsString())));
                if (st.isEmpty()) continue;
                items.add(st); counts.add(ia.get(1).getAsInt());
            }
            int x = NetClient.i(b, "x", 0), y = NetClient.i(b, "y", 0), z = NetClient.i(b, "z", 0);
            String name = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(NetClient.s(b, "b", "minecraft:chest"))).getName().getString();
            boxes.add(new Box(x, y, z, name, NetClient.i(b, "slots", 27), NetClient.i(b, "used", 0), NetClient.i(b, "n", 0), items, counts));
            int idx = (y * D + z) * W + x;
            if (idx >= 0 && idx < boxAt.length) boxAt[idx] = true;
        }
        // only what can be seen is drawn: a block walled in on its six sides is left out
        List<Integer> m = new ArrayList<>(), e = new ArrayList<>();
        for (int i = 0; i < cells.length; i++) {
            BlockState st = cells[i];
            if (st == null) continue;
            int x = i % W, z = i / W % D, y = i / (W * D);
            if (st.getRenderShape() != RenderShape.MODEL) { e.add(i); continue; }
            if (boxAt[i] || !solid(x + 1, y, z) || !solid(x - 1, y, z) || !solid(x, y + 1, z) || y > 0 && !solid(x, y - 1, z) || !solid(x, y, z + 1) || !solid(x, y, z - 1)) m.add(i);
        }
        models = m.stream().mapToInt(Integer::intValue).toArray();
        entities = e.stream().mapToInt(Integer::intValue).toArray();
        if (was != lot || selected >= boxes.size()) selected = -1;
        hover = -1;
    }

    static boolean solid(int x, int y, int z) {
        if (x < 0 || z < 0 || x >= W || z >= D || y < 0 || y >= H) return false;
        BlockState st = cells[(y * D + z) * W + x];
        return st != null && st.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    static boolean has() { return data != null && NetClient.i(data, "lots", 0) > 0 && cells.length > 0; }

    // ------------------------------------------------------------------ the house, in 3D

    static void draw(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float a, long now) {
        vx = x; vy = y; vw = w; vh = h;
        Minecraft mc = Minecraft.getInstance();
        g.fill(x, y, x + w, y + h, alpha(0xFF090909, a));
        g.renderOutline(x, y, w, h, alpha(LINE, a));
        corners(g, x, y, w, h, alpha(RED, a));
        if (!has()) {
            body(g, data == null ? "Leyendo tu casa…" : foreign ? "Su tele no está en una casa." : "Todavía no tenés casa.", x + 12, y + h / 2 - 4, alpha(MUTED, a));
            return;
        }
        float dt = frameAt == 0 ? 0 : Math.min(0.1f, (now - frameAt) / 1000f);
        frameAt = now;
        boolean over = mx >= x && mx < x + w && my >= y && my < y + h;
        float idle = over || selected >= 0 || xray || dragging ? 0 : 9;   // it turns by itself, slowly, until you look into it
        yawVel += (idle - yawVel) * (1 - (float) Math.exp(-2.5f * dt));
        if (!dragging) yaw += yawVel * dt;
        float diag = (W + D) * 0.7071f, sp = (float) Math.sin(Math.toRadians(pitch)), cp = (float) Math.cos(Math.toRadians(pitch));
        float s = Math.min(w * 0.92f / diag, h * 0.86f / (diag * sp + H * cp)) * zoom;
        L = new Matrix4f().translate(x + w / 2f, y + h / 2f, 0).scale(s, -s, s).rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(225 + yaw)).translate(-W / 2f, -H / 2f, -D / 2f);

        g.flush();
        DeckScreen.clip(g, x + 1, y + 1, x + w - 1, y + h - 1);
        RenderSystem.clear(256, Minecraft.ON_OSX);   // (depth, inside the cut-out only) the model sorts against itself, wherever it falls in depth
        if (a > 0.5f) {
            PoseStack ps = g.pose();
            ps.pushPose();
            ps.translate(x + w / 2f, y + h / 2f, 0);
            ps.scale(s, -s, s);
            ps.mulPose(Axis.XP.rotationDegrees(pitch));
            ps.mulPose(Axis.YP.rotationDegrees(225 + yaw));
            ps.translate(-W / 2f, -H / 2f, -D / 2f);
            var buf = g.bufferSource();
            var br = mc.getBlockRenderer();
            // (with RAYOS X the ground and the chests stay solid: only the house itself turns into a ghost)
            // lit from above, with a fill from the front-left: the top brightest, then the left wall, then the right one (the game's light for icons left every wall dark)
            RenderSystem.setShaderLights(new Vector3f(0, -1, 0.2f).normalize(), new Vector3f(-0.35f, 0, 0.94f).normalize());
            for (int i : entities) {
                at(ps, i);
                if (cells[i].getBlock() instanceof TvBlock) TvRenderer.draw(ps, buf, cells[i].getValue(TvBlock.FACING),   // a TV: as in the world, with its picture when it comes
                    new BlockPos(NetClient.i(data, "x0", 0) + i % W, NetClient.i(data, "g", 0) + i / (W * D), NetClient.i(data, "z0", 0) + i / W % D), "", 0xF000F0);
                else if (!bigChest(mc, cells[i], ps, buf)) br.renderSingleBlock(cells[i], ps, buf, 0xF000F0, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
                ps.popPose();
            }
            for (int i : models) if (!xray || boxAt[i] || i < W * D) { at(ps, i); br.renderSingleBlock(cells[i], ps, buf, 0xF000F0, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null); ps.popPose(); }
            stickers(ps, buf);
            g.flush();
            if (xray) {   // the walls as a ghost: every layer shows through the ones in front (no depth written), the chests stay solid
                RenderType ghost = RenderType.entityTranslucentEmissive(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS);
                RenderSystem.setShaderColor(1, 1, 1, 0.26f);
                for (int i : models) if (!boxAt[i] && i >= W * D) {
                    BlockState st = cells[i];
                    var model = br.getBlockModel(st);
                    int c = mc.getBlockColors().getColor(st, null, null, 0);
                    at(ps, i);
                    for (RenderType rt : model.getRenderTypes(st, RandomSource.create(42), ModelData.EMPTY))
                        br.getModelRenderer().renderModel(ps.last(), buf.getBuffer(ghost), st, model, (c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, 0xF000F0, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, rt);
                    ps.popPose();
                }
                g.flush();
                RenderSystem.setShaderColor(1, 1, 1, 1);
            }
            ps.popPose();
            com.mojang.blaze3d.platform.Lighting.setupFor3DItems();   // the light the rest of the page expects
        }
        RenderSystem.clear(256, Minecraft.ON_OSX);   // and what follows is drawn over it

        // the scan: a red frame that climbs the house every few seconds; each chest lights as it passes and fades after
        long t = now % 6000;
        if (t < 1500 && !xray) ring(g, t / 1500f * H, alpha(RED, 0.6f * (1 - t / 1500f) * a));
        hover = -1;
        float best = Math.max(7, s * 0.9f);
        for (int i = 0; over && i < boxes.size(); i++) {
            Box b = boxes.get(i);
            Vector3f c = L.transformPosition(b.x() + 0.5f, b.y() + 0.5f, b.z() + 0.5f, new Vector3f());
            float dd = (float) Math.hypot(c.x - mx, c.y - my);
            if (dd < best) { best = dd; hover = i; }
        }
        for (int i = 0; i < boxes.size(); i++) {
            Box b = boxes.get(i);
            float lit = (b.y() + 0.5f) / H * 1500, pulse = t >= lit ? Math.max(0, 1 - (t - lit) / 2400f) : 0;
            float wa = i == selected || i == hover ? 1 : Math.max(pulse * 0.9f, Math.max(over ? 0.5f : 0, xray ? 0.8f : 0));
            if (wa > 0.03f) wire(g, b, alpha(i == selected ? TEXT : i == hover ? YELLOW : BONE, wa * a));
        }
        tag(g, selected, TEXT, a);
        if (hover != selected) tag(g, hover, YELLOW, a);
        DeckScreen.unclip(g);
        label(g, foreign ? "SU CASA" : "LOTE " + (lot + 1) + " DE " + NetClient.i(data, "lots", 1) + (xray ? "  ·  RAYOS X" : ""), x + 6, y + 5, 1f, alpha(xray ? RED : SOFT, a));
        body(g, foreign ? "arrastrá: girar · rueda: acercar" : "arrastrá: girar · rueda: acercar · click en un cofre", x + 6, y + h - 12, alpha(MUTED, a));
    }

    /** Over a chest: its number and how many things it holds. */
    static void tag(GuiGraphics g, int i, int color, float a) {
        if (i < 0 || i >= boxes.size()) return;
        Box b = boxes.get(i);
        Vector3f c = L.transformPosition(b.x() + 0.5f, b.y() + 1.6f, b.z() + 0.5f, new Vector3f());
        String tag = "Nº " + (i + 1) + " · " + b.n();
        int tw = width(tag, 1f), tx = Math.max(vx + 3, Math.min(vx + vw - tw - 7, Math.round(c.x) - tw / 2)), ty = Math.max(vy + 3, Math.round(c.y) - 11);
        g.fill(tx - 3, ty - 2, tx + tw + 3, ty + 9, alpha(0xF0070707, a));
        label(g, tag, tx, ty, 1f, alpha(color, a));
    }

    /** The stickers and charms on the house's blocks, as in the world: {x, y, z, own, the double chest's}. */
    static final List<Object[]> STUCK = new ArrayList<>();
    static void stickers(PoseStack ps, net.minecraft.client.renderer.MultiBufferSource buf) {
        float age = Util.getMillis() / 50f;
        for (Object[] e : STUCK) {
            int x = (Integer) e[0], y = (Integer) e[1], z = (Integer) e[2];
            if (x < 0 || z < 0 || y < 0 || x >= W || z >= D || y >= H) continue;
            BlockState st = cells[(y * D + z) * W + x];
            if (st == null) continue;
            boolean chest = st.getBlock() instanceof net.minecraft.world.level.block.ChestBlock;
            Object[][] own = (Object[][]) e[3], dbl = (Object[][]) e[4];
            ps.pushPose(); ps.translate(x, y, z);
            if (chest && dbl.length > 0 && st.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.RIGHT) {
                ps.pushPose(); StickerFx.dframe(ps, st.getValue(net.minecraft.world.level.block.ChestBlock.FACING)); StickerFx.dstickers(ps, buf, 0xF000F0, dbl, 0, null, null, null); ps.popPose();
            }
            if (chest) StickerFx.chestBox(ps);
            for (int i = 0; i < own.length; i++) {
                Object[] s = own[i];
                int f = Math.max(0, Math.min(5, (Integer) s[1]));
                if (s.length > 8 && (Integer) s[8] == 2) { StickerFx.shine = StickerFx.holo((Integer) s[7]); StickerFx.charm(ps, buf, 0xF000F0, (String) s[0], f, (Float) s[2], (Float) s[3], age, i); StickerFx.shine = false; continue; }
                RenderType rt = StickerFx.type((String) s[0]);
                if (rt != null) StickerFx.cube(ps.last(), buf.getBuffer(rt), StickerFx.six(0xF000F0), f, (Float) s[2], (Float) s[3], StickerFx.BIG * (s.length > 9 ? (Float) s[9] : 1f), (Float) s[4], 0.004f + i * 0.0012f, (Float) s[5]);
            }
            ps.popPose();
        }
    }

    /** Half of a double chest, drawn as that half (0.72.1: drawn alone, each half was a small chest of its own). False: not one, draw it as usual. */
    static final java.util.Map<BlockState, net.minecraft.world.level.block.entity.BlockEntity> HALVES = new java.util.HashMap<>();
    static boolean bigChest(Minecraft mc, BlockState st, PoseStack ps, net.minecraft.client.renderer.MultiBufferSource buf) {
        if (!(st.getBlock() instanceof net.minecraft.world.level.block.ChestBlock cb) || st.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.SINGLE || mc.level == null) return false;
        var be = HALVES.computeIfAbsent(st, s -> cb.newBlockEntity(new BlockPos(0, -2000, 0), s));   // (out of the world: nothing next to it there, so it stays shut and takes our light)
        if (be == null) return false;
        be.setLevel(mc.level);
        var r = mc.getBlockEntityRenderDispatcher().getRenderer(be);
        if (r == null) return false;
        r.render(be, 0, ps, buf, 0xF000F0, OverlayTexture.NO_OVERLAY);
        return true;
    }

    static void at(PoseStack ps, int i) { ps.pushPose(); ps.translate(i % W, i / (W * D), i / W % D); }

    static void seg(GuiGraphics g, float x0, float y0, float z0, float x1, float y1, float z1, int color) {
        Vector3f p = L.transformPosition(x0, y0, z0, new Vector3f()), q = L.transformPosition(x1, y1, z1, new Vector3f());
        line(g, Math.round(p.x), Math.round(p.y), Math.round(q.x), Math.round(q.y), color);
    }

    /** The twelve edges of a chest's block, straight onto the picture: walls or not, they are seen. */
    static void wire(GuiGraphics g, Box b, int color) {
        float x = b.x() - 0.04f, y = b.y() - 0.04f, z = b.z() - 0.04f, e = 1.08f, ex = e, ez = e;
        int ci = (b.y() * D + b.z()) * W + b.x();
        BlockState st = ci >= 0 && ci < cells.length ? cells[ci] : null;
        if (st != null && st.getBlock() instanceof net.minecraft.world.level.block.ChestBlock && st.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {   // a double one: round both halves (0.72.2)
            var d = net.minecraft.world.level.block.ChestBlock.getConnectedDirection(st);
            if (d.getStepX() != 0) { ex += 1; if (d.getStepX() < 0) x -= 1; }
            if (d.getStepZ() != 0) { ez += 1; if (d.getStepZ() < 0) z -= 1; }
        }
        for (int k = 0; k < 2; k++) {
            float yy = y + k * e;
            seg(g, x, yy, z, x + ex, yy, z, color); seg(g, x + ex, yy, z, x + ex, yy, z + ez, color);
            seg(g, x + ex, yy, z + ez, x, yy, z + ez, color); seg(g, x, yy, z + ez, x, yy, z, color);
        }
        seg(g, x, y, z, x, y + e, z, color); seg(g, x + ex, y, z, x + ex, y + e, z, color);
        seg(g, x + ex, y, z + ez, x + ex, y + e, z + ez, color); seg(g, x, y, z + ez, x, y + e, z + ez, color);
    }

    static void ring(GuiGraphics g, float yy, int color) {
        seg(g, 0, yy, 0, W, yy, 0, color); seg(g, W, yy, 0, W, yy, D, color); seg(g, W, yy, D, 0, yy, D, color); seg(g, 0, yy, D, 0, yy, 0, color);
    }

    // ------------------------------------------------------------------ the mouse

    static boolean inView(double mx, double my) { return mx >= vx && mx < vx + vw && my >= vy && my < vy + vh; }

    /** A press on the house starts a drag (a press that does not move picks the chest under it); on a chip, picks that chest. */
    static boolean down(double mx, double my) {
        if (!has()) return false;
        int chip = chipAt(mx, my);
        if (chip >= 0) { pick(chip == selected ? -1 : chip); return true; }
        if (!inView(mx, my)) return false;
        dragging = true; dragMoved = 0;
        return true;
    }
    static void drag(double dx, double dy) {
        yaw += (float) dx * 0.9f;
        pitch = Math.max(12, Math.min(72, pitch + (float) dy * 0.4f));
        dragMoved += (float) (Math.abs(dx) + Math.abs(dy));
        yawVel = 0;
    }
    static void up() {
        if (!dragging) return;
        dragging = false;
        if (dragMoved < 3) pick(hover);
    }
    static boolean wheel(double mx, double my, double sy) {
        if (!has() || !inView(mx, my)) return false;
        zoom = Math.max(0.6f, Math.min(4f, zoom * (sy > 0 ? 1.15f : 0.87f)));
        return true;
    }
    static void pick(int i) { if (i != selected) { selected = i; selectedAt = Util.getMillis(); } }

    static int chipAt(double mx, double my) {
        int n = Math.min(8, boxes.size()), cw = pw / 4;
        for (int i = 0; i < n; i++) {
            int cx = px + i % 4 * cw, cy = py + i / 4 * 18;
            if (mx >= cx && mx < cx + cw - 2 && my >= cy && my < cy + 16) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------------ the numbers, and the chest you picked

    static void panel(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float a, long now, int rank, int houses) {
        Minecraft mc = Minecraft.getInstance();
        if (!has()) return;
        int lvl = NetClient.i(data, "lvl", 1), area = NetClient.i(data, "area", 8);
        String[][] st = {
            {"NIVEL", lvl + " de " + Plots.LOT_MAX}, {"MEDIDA", area + "×" + area},
            {"CONSTRUIDO", NetClient.i(data, "built", 0) + " bloques"}, {"ALTURA", (H - 1) + (H - 1 == 1 ? " bloque" : " bloques")},
            {"COFRES", String.valueOf(boxes.size())}, {"GUARDADO", NetClient.i(data, "stored", 0) + " objetos"},
            {"PAGASTE", NetClient.i(data, "paid", 0) + " · venta " + NetClient.i(data, "sell", 0)}, {"PUESTO", "#" + rank + " de " + Math.max(1, houses)}};
        int cw = (w - 4) / 2;
        for (int i = 0; i < st.length; i++) {
            int cx = x + i % 2 * (cw + 4), cy = y + i / 2 * 21;
            g.fill(cx, cy, cx + cw, cy + 18, alpha(0xFF101010, a));
            g.fill(cx, cy, cx + 2, cy + 18, alpha(i == 6 ? CYAN : i == 7 ? YELLOW : LINE, a));
            label(g, st[i][0], cx + 6, cy + 5, 0.9f, alpha(MUTED, a));
            if (i == 6 && a > 0.5f) ClientEvents.icon(g, Items.DIAMOND, cx + 8 + width(st[i][0], 0.9f), cy + 5, 0.5f);   // what it cost, in diamonds
            var val = ClientEvents.mono(st[i][1]);
            g.drawString(mc.font, val, cx + cw - 5 - mc.font.width(val), cy + 5, alpha(TEXT, a), false);
        }
        int y0 = y + 4 * 21 + 6;
        label(g, "COFRES · " + boxes.size(), x, y0, 1.1f, alpha(TEXT, a));
        if (boxes.isEmpty()) { body(g, "No hay cofres en este lote.", x, y0 + 16, alpha(MUTED, a)); return; }
        // one chip per chest (the first eight; the rest are picked on the house itself)
        px = x; py = y0 + 14; pw = w;
        int n = Math.min(8, boxes.size()), chipW = w / 4;
        chipRows = (n + 3) / 4;
        for (int i = 0; i < n; i++) {
            int cx = px + i % 4 * chipW, cy = py + i / 4 * 18;
            boolean on = i == selected, hot = i == hover || mx >= cx && mx < cx + chipW - 2 && my >= cy && my < cy + 16;
            g.fill(cx, cy, cx + chipW - 2, cy + 16, alpha(on ? TEXT : hot ? 0xFF262626 : 0xFF141414, a));
            g.renderOutline(cx, cy, chipW - 2, 16, alpha(on ? TEXT : hot ? YELLOW : LINE, a));
            label(g, "Nº " + (i + 1) + " · " + boxes.get(i).n(), cx + 5, cy + 4, 1f, alpha(on ? INK : SOFT, a));
        }
        if (boxes.size() > 8) label(g, "+" + (boxes.size() - 8), x + w - width("+" + (boxes.size() - 8), 1f), y0, 1f, alpha(MUTED, a));
        int ya = py + chipRows * 18 + 4;
        if (selected < 0 || selected >= boxes.size()) {
            body(g, "Elegí un cofre: acá o sobre la casa.", x, ya + 2, alpha(SOFT, a));
            body(g, "Sus contornos se ven con el barrido,", x, ya + 16, alpha(MUTED, a));
            body(g, "con el mouse sobre la casa o con RAYOS X.", x, ya + 26, alpha(MUTED, a));
            return;
        }
        Box b = boxes.get(selected);
        label(g, b.name().toUpperCase() + "  ·  " + b.used() + "/" + b.slots() + " espacios  ·  " + b.n() + " objetos", x, ya, 1f, alpha(YELLOW, a));
        long age = now - selectedAt;
        if (age < 650) {   // it is looked into: a bar, a moment
            body(g, "ANALIZANDO…", x, ya + 16, alpha(SOFT, a));
            g.fill(x, ya + 28, x + w, ya + 30, alpha(LINE, a));
            g.fill(x, ya + 28, x + (int) (w * age / 650f), ya + 30, alpha(YELLOW, a));
            return;
        }
        if (b.items().isEmpty()) { body(g, "Está vacío.", x, ya + 16, alpha(MUTED, a)); return; }
        int cell = 15, cols = (w - 62) / cell, rows = Math.max(1, (y + h - (ya + 14) - 14) / cell), hot = -1;
        for (int i = 0; i < Math.min(b.items().size(), cols * rows); i++) {
            int cx = x + i % cols * cell, cy = ya + 14 + i / cols * cell;
            boolean ov = mx >= cx && mx < cx + cell && my >= cy && my < cy + cell;
            if (ov) hot = i;
            g.fill(cx, cy, cx + cell - 1, cy + cell - 1, alpha(0xFF0C0C0C, a));
            g.renderOutline(cx, cy, cell - 1, cell - 1, alpha(ov ? TEXT : LINE, a));
            if (a > 0.5f) {
                g.pose().pushPose();
                g.pose().translate(cx + 1, cy + 1, 0);
                g.pose().scale(0.75f, 0.75f, 1);
                g.renderItem(b.items().get(i), 0, 0);
                g.pose().popPose();
            }
        }
        // the thing under the mouse (or the one there is most of), turning
        int show = hot >= 0 ? hot : 0;
        ItemStack it = b.items().get(show);
        if (a > 0.5f) spin(g, it, x + w - 30, ya + 44, now);
        String nm = it.getHoverName().getString().toUpperCase() + " ×" + b.counts().get(show);
        label(g, nm.length() > 34 ? nm.substring(0, 33) + "…" : nm, x, y + h - 10, 1f, alpha(TEXT, a));
        if (b.items().size() > cols * rows) label(g, "+" + (b.items().size() - cols * rows), x + w - 60, y + h - 10, 1f, alpha(MUTED, a));
    }

    /** An item on a turntable: the 3D model itself, not its flat icon. */
    static void spin(GuiGraphics g, ItemStack st, float cx, float cy, long now) {
        Minecraft mc = Minecraft.getInstance();
        boolean block = mc.getItemRenderer().getModel(st, mc.level, null, 0).isGui3d();
        float size = block ? 62 : 40;   // (in a frame a block is drawn at half its size)
        PoseStack ps = g.pose();
        g.flush();
        ps.pushPose();
        ps.translate(cx, cy, 200);
        ps.scale(size, -size, size);
        ps.mulPose(Axis.XP.rotationDegrees(18));
        ps.mulPose(Axis.YP.rotationDegrees(now % 6000 / 6000f * 360));
        mc.getItemRenderer().renderStatic(st, ItemDisplayContext.FIXED, 0xF000F0, OverlayTexture.NO_OVERLAY, ps, g.bufferSource(), mc.level, 0);
        g.flush();
        ps.popPose();
    }
}
