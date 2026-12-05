package com.rodsquare.network;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.block.Blocks;

import static com.rodsquare.network.Ui.*;

/**
 * Crafting as a list: categories (things for your house first), search, every recipe with its materials and what
 * you have of each, and FABRICAR ×1 / ×5 / TODO. The server checks and crafts; at-risk materials make at-risk results.
 */
public class CraftScreen extends Screen {
    static final String[] CATS = {"PARA TU CASA", "LUCES", "BLOQUES", "HERRAMIENTAS", "COMBATE", "COMIDA", "REDSTONE", "VARIOS"};
    static final String[][] HOUSE = {{"stairs", "slab", "fence", "door", "trapdoor", "carpet", "bed", "banner", "glass", "pane", "bookshelf", "chest", "barrel",
        "flower_pot", "painting", "item_frame", "sign", "wall", "chair", "table", "shelf", "loom", "composter", "lectern", "bell", "armor_stand", "terracotta", "concrete", "wool", "tile", "brick", "planks", "pressure_plate", "button", "scaffolding", "ladder", "decorated_pot", "jukebox", "note_block", "smoker", "furnace", "crafting_table", "cartography", "fletching", "smithing", "stonecutter", "grindstone", "anvil"},
        {"torch", "lantern", "lamp", "candle", "glowstone", "sea_lantern", "froglight", "shroomlight", "end_rod", "campfire", "beacon", "light"}};
    static int cat = 0, scroll, selected;
    static String query = "";

    record Row(RecipeHolder<CraftingRecipe> holder, ItemStack result, int cat, String name) {}

    final List<Row> all = new ArrayList<>();
    List<Row> shown = new ArrayList<>();
    EditBox search;
    final long openedAt = Util.getMillis();
    long craftedAt;

    CraftScreen() { super(Component.literal("FABRICAR")); }

    static int category(ItemStack out, CraftingRecipe r) {
        String id = BuiltInRegistries.ITEM.getKey(out.getItem()).getPath();
        for (String k : HOUSE[1]) if (id.contains(k)) return 1;
        if (out.has(net.minecraft.core.component.DataComponents.FOOD)) return 5;
        if (r.category() == CraftingBookCategory.REDSTONE) return 6;
        if (r.category() == CraftingBookCategory.EQUIPMENT) {
            if (id.contains("sword") || id.contains("bow") || id.contains("arrow") || id.contains("shield") || id.contains("helmet") || id.contains("chestplate")
                || id.contains("leggings") || id.contains("boots") || id.contains("mace") || id.contains("trident")) return 4;
            return 3;
        }
        boolean vehicle = id.contains("boat") || id.contains("raft") || id.contains("minecart");
        if (!vehicle) for (String k : HOUSE[0]) if (id.contains(k)) return 0;
        if (r.category() == CraftingBookCategory.BUILDING) return 2;
        return 7;
    }

    @Override
    protected void init() {
        if (all.isEmpty() && minecraft.getConnection() != null) {
            for (RecipeHolder<CraftingRecipe> h : minecraft.getConnection().getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
                CraftingRecipe r = h.value();
                if (r.isSpecial()) continue;
                ItemStack out = r.getResultItem(minecraft.level.registryAccess());
                if (out.isEmpty()) continue;
                all.add(new Row(h, out, category(out, r), out.getHoverName().getString()));
            }
            all.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        }
        for (int i = 0; i < CATS.length; i++) {
            int idx = i;
            addRenderableWidget(new NButton(10, 46 + i * 19, 98, 17, ClientEvents.vt(CATS[i]), b -> { cat = idx; scroll = 0; selected = 0; filter(); rebuildWidgets(); }, i == cat)
                .accent(i == 0 ? YELLOW : RED));
        }
        search = new EditBox(font, 118, 26, listW() - 2, 14, Component.literal("buscar"));
        search.setHint(ClientEvents.mono("Buscar receta…").withColor(MUTED));
        search.setValue(query);
        search.setResponder(s -> { query = s; scroll = 0; selected = 0; filter(); });
        addRenderableWidget(search);
        filter();
        int dx = detailX(), y = height - 30, w = width - dx - 10;
        int[] times = {1, 5, 64};
        String[] names = {"FABRICAR", "×5", "TODO"};
        for (int i = 0; i < 3; i++) {
            int n = times[i];
            NButton b = new NButton(dx + (i == 0 ? 0 : w / 2 + 2 + (i - 1) * (w / 4)), y, i == 0 ? w / 2 : w / 4 - 2, 20, ClientEvents.vt(names[i]), bb -> craft(n), false);
            if (i == 0) b.primary(YELLOW);
            addRenderableWidget(b);
        }
    }

    int listW() { return Math.min(220, (width - 128) / 2); }
    int detailX() { return 118 + listW() + 10; }
    int rows() { return Math.max(1, (height - 50 - 10) / 20); }

    void filter() {
        String q = query.toLowerCase().trim();
        shown = new ArrayList<>();
        for (Row r : all) if (q.isEmpty() ? r.cat() == cat : r.name().toLowerCase().contains(q)) shown.add(r);
        selected = Math.max(0, Math.min(selected, shown.size() - 1));
    }

    /** Materials grouped by what they look like: item -> needed. */
    static Map<Ingredient, Integer> needs(CraftingRecipe r) {
        Map<Ingredient, Integer> m = new LinkedHashMap<>();
        outer:
        for (Ingredient ing : r.getIngredients()) {
            if (ing.isEmpty()) continue;
            for (var en : m.entrySet()) if (same(en.getKey(), ing)) { en.setValue(en.getValue() + 1); continue outer; }
            m.put(ing, 1);
        }
        return m;
    }

    static boolean same(Ingredient a, Ingredient b) {
        ItemStack[] x = a.getItems(), y = b.getItems();
        if (x.length != y.length) return false;
        for (int i = 0; i < x.length; i++) if (!ItemStack.isSameItem(x[i], y[i])) return false;
        return true;
    }

    int have(Ingredient ing) {
        int n = 0;
        for (ItemStack s : minecraft.player.getInventory().items) if (!s.isEmpty() && ing.test(s)) n += s.getCount();
        return n;
    }

    /** How many times the inventory can make it (the same greedy plan the server uses). */
    int max(CraftingRecipe r) {
        var inv = minecraft.player.getInventory().items;
        int[] left = new int[inv.size()];
        for (int i = 0; i < left.length; i++) left[i] = inv.get(i).getCount();
        int made = 0;
        while (made < 64) {
            for (Ingredient ing : r.getIngredients()) {
                if (ing.isEmpty()) continue;
                int found = -1;
                for (int i = 0; i < left.length && found < 0; i++) if (left[i] > 0 && ing.test(inv.get(i))) found = i;
                if (found < 0) return made;
                left[found]--;
            }
            made++;
        }
        return made;
    }

    static boolean big(CraftingRecipe r) {
        if (r instanceof ShapedRecipe s) return s.getWidth() > 2 || s.getHeight() > 2;
        return r.getIngredients().size() > 4;
    }

    boolean nearTable() {
        BlockPos c = minecraft.player.blockPosition();
        for (BlockPos b : BlockPos.betweenClosed(c.offset(-5, -3, -5), c.offset(5, 3, 5))) if (minecraft.level.getBlockState(b).is(Blocks.CRAFTING_TABLE)) return true;
        return false;
    }

    void craft(int times) {
        if (shown.isEmpty()) return;
        Row r = shown.get(selected);
        NetClient.send("craft", java.util.Map.of("id", r.holder().id().toString(), "times", times));
        craftedAt = Util.getMillis();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float in = easeOut((now - openedAt) / 260f);
        g.fill(0, 0, width, height, alpha(0xF2070707, in));
        Loading.grain(g, width, height, 0.4f);
        g.fill(0, 0, 112, height, SIDEBAR);
        label(g, "FABRICAR", 10, 10, 2f, TEXT);
        body(g, "K para cerrar", 10, 28, MUTED);
        int lx = 118, ly = 46, lw = listW();
        int end = Math.min(shown.size(), scroll + rows());
        for (int i = scroll; i < end; i++) {
            Row r = shown.get(i);
            int y = ly + (i - scroll) * 20;
            boolean hot = mx >= lx && mx < lx + lw && my >= y && my < y + 19, sel = i == selected;
            int can = max(r.holder().value());
            g.fill(lx, y, lx + lw, y + 19, sel ? ACTIVE : hot ? 0xFF121212 : PANEL);
            if (sel) g.fill(lx, y, lx + 3, y + 19, YELLOW);
            g.renderItem(r.result(), lx + 5, y + 1);
            String n = r.name().length() > 24 ? r.name().substring(0, 23) + "…" : r.name();
            g.drawString(font, ClientEvents.mono(n), lx + 25, y + 6, can > 0 ? TEXT : MUTED, false);
            if (can > 0) { String c = "×" + can; g.drawString(font, ClientEvents.vt(c), lx + lw - 6 - font.width(ClientEvents.vt(c)), y + 6, GREEN, false); }
        }
        if (shown.isEmpty()) body(g, query.isEmpty() ? "Nada en esta categoría." : "Ninguna receta con ese nombre.", lx, ly + 4, MUTED);
        if (shown.size() > rows()) {   // scrollbar
            int th = height - 60, bh = Math.max(10, th * rows() / shown.size()), by = ly + (th - bh) * scroll / Math.max(1, shown.size() - rows());
            g.fill(lx + lw + 2, ly, lx + lw + 4, ly + th, LINE);
            g.fill(lx + lw + 2, by, lx + lw + 4, by + bh, SOFT);
        }
        detail(g, now);
        super.render(g, mx, my, pt);
    }

    void detail(GuiGraphics g, long now) {
        int x = detailX(), y = 26, w = width - x - 10;
        panel(g, x, y, w, height - y - 40, 1);
        if (shown.isEmpty()) return;
        Row r = shown.get(selected);
        CraftingRecipe rec = r.holder().value();
        g.pose().pushPose();
        g.pose().translate(x + 10, y + 10, 0);
        g.pose().scale(2, 2, 1);
        g.renderItem(r.result(), 0, 0);
        g.renderItemDecorations(font, r.result(), 0, 0);
        g.pose().popPose();
        String nm = r.name().toUpperCase();
        float ns = Math.min(1.4f, (w - 56) / (float) Math.max(1, font.width(ClientEvents.vt(nm))));
        g.pose().pushPose(); g.pose().translate(x + 48, y + 12, 0); g.pose().scale(ns, ns, 1);
        g.drawString(font, ClientEvents.vt(nm), 0, 0, TEXT, false);
        g.pose().popPose();
        body(g, CATS[r.cat()].toLowerCase() + (r.result().getCount() > 1 ? "  ·  da " + r.result().getCount() : ""), x + 48, y + 28, MUTED);
        int ly = y + 50;
        label(g, "MATERIALES", x + 10, ly, 1f, SOFT);
        ly += 12;
        for (var en : needs(rec).entrySet()) {
            ItemStack[] opts = en.getKey().getItems();
            if (opts.length == 0) continue;
            ItemStack show = opts[(int) (now / 1000 % opts.length)];   // tags cycle through their options
            int have = have(en.getKey()), need = en.getValue();
            g.renderItem(show, x + 10, ly);
            String mat = show.getHoverName().getString();
            g.drawString(font, ClientEvents.mono(mat.length() > 22 ? mat.substring(0, 21) + "…" : mat), x + 30, ly + 4, SOFT, false);
            String c = Math.min(have, 999) + " / " + need;
            g.drawString(font, ClientEvents.vt(c), x + w - 12 - font.width(ClientEvents.vt(c)), ly + 4, have >= need ? GREEN : RED, false);
            ly += 18;
            if (ly > height - 90) break;
        }
        int can = max(rec);
        String note = big(rec) && !nearTable() ? "Necesita una mesa de crafteo cerca." : can > 0 ? "Podés hacer " + can + (can == 1 ? " vez." : " veces.") : "Te faltan materiales.";
        body(g, note, x + 10, height - 56, big(rec) && !nearTable() ? YELLOW : can > 0 ? GREEN : MUTED);
        if (r.cat() == 0) body(g, "Ideal para tu casa en PARCELAS.", x + 10, height - 66, YELLOW);
        if (now - craftedAt < 600) g.renderOutline(x, y, w, height - y - 40, alpha(YELLOW, 1 - (now - craftedAt) / 600f));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int lx = 118, ly = 46, lw = listW();
        if (mx >= lx && mx < lx + lw && my >= ly) {
            int i = scroll + (int) ((my - ly) / 20);
            if (i < shown.size() && i < scroll + rows()) {
                if (i == selected && button == 0 && Util.getMillis() - lastClick < 300) craft(1);
                selected = i; lastClick = Util.getMillis(); click();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    long lastClick;

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Math.max(0, Math.min(Math.max(0, shown.size() - rows()), scroll - (int) Math.signum(sy) * 2));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientEvents.CRAFT.matches(key, scan) && !search.isFocused()) { onClose(); return true; }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN) { selected = Math.min(shown.size() - 1, selected + 1); if (selected >= scroll + rows()) scroll++; return true; }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP) { selected = Math.max(0, selected - 1); if (selected < scroll) scroll = selected; return true; }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER && !shown.isEmpty()) { craft(hasShiftDown() ? 64 : 1); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
}
