package com.rodsquare.network;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/**
 * Client images: PNG, JPG, WEBP and animated GIF. Files live in .minecraft/network-media named by their SHA-1,
 * decoded off-thread, capped (2.5 MB, 256 px, 48 frames) and evicted least-recently-used under a pixel budget.
 * Images that aren't on disk are asked from the server (clan map, city screens).
 */
public final class Images {
    static final int MAX_BYTES = 2_500_000, MAX_SIDE = 256, MAX_FRAMES = 48, CHUNK = 30000;
    static final long BUDGET = 48_000_000L;   // pixels kept in memory (CPU copy + one GPU copy each)

    static final class Img {
        final String key;
        final int w, h, total;
        final int[][] argb;
        final int[] delays;
        final ResourceLocation[] tex;
        String tintKey = "";
        ResourceLocation[] tinted, pixel, pixelTint;
        String pixelTintKey = "";
        int[] avg;

        Img(String key, Decoded d) {
            this.key = key; w = d.w; h = d.h; argb = d.frames; delays = d.delays;
            int t = 0;
            for (int x : delays) t += x;
            total = Math.max(1, t);
            tex = new ResourceLocation[argb.length];
        }

        long pixels() { return (long) w * h * argb.length * (tinted != null ? 2 : 1); }

        int frame(long now) {
            if (argb.length == 1 || !Settings.gifs) return 0;
            long t = now % total;
            for (int i = 0; i < delays.length; i++) { t -= delays[i]; if (t < 0) return i; }
            return 0;
        }
    }

    record Decoded(int w, int h, int[][] frames, int[] delays) {}

    static final LinkedHashMap<String, Img> LOADED = new LinkedHashMap<>(16, 0.75f, true);
    static final Set<String> DECODING = new HashSet<>(), REQUESTED = new HashSet<>(), FAILED = new HashSet<>();
    static final Map<String, byte[][]> INCOMING = new HashMap<>();

    static Path dir() { return Minecraft.getInstance().gameDirectory.toPath().resolve("network-media"); }
    static boolean valid(String key) { return key != null && key.matches("[0-9a-f]{40}"); }

    // ------------------------------------------------------------------ decoding

    static Decoded decode(byte[] b) throws Exception {
        if (b.length > MAX_BYTES) throw new IllegalArgumentException("La imagen pesa más de 2,5 MB.");
        return packed(b) ? unpack(b) : decodeRaw(b);
    }

    /** Our own little animation file, for images too heavy to send as they are (a long GIF, a huge picture): the frames
     *  already made small and few, each one a JPEG. "NWA1", width, height, frame count, then delay + length + JPEG per frame. */
    static boolean packed(byte[] b) { return b.length > 16 && b[0] == 'N' && b[1] == 'W' && b[2] == 'A' && b[3] == '1'; }

    static byte[] pack(Decoded d) throws Exception {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        java.io.DataOutputStream o = new java.io.DataOutputStream(bo);
        o.write(new byte[]{'N', 'W', 'A', '1'});
        o.writeInt(d.w()); o.writeInt(d.h()); o.writeInt(d.frames().length);
        for (int i = 0; i < d.frames().length; i++) {
            int[] px = d.frames()[i], rgb = new int[px.length];
            for (int q = 0; q < px.length; q++) { int a = px[q] >>> 24; rgb[q] = ((px[q] >> 16 & 255) * a / 255) << 16 | ((px[q] >> 8 & 255) * a / 255) << 8 | (px[q] & 255) * a / 255; }   // see-through becomes black
            BufferedImage img = new BufferedImage(d.w(), d.h(), BufferedImage.TYPE_INT_RGB);
            img.setRGB(0, 0, d.w(), d.h(), rgb, 0, d.w());
            java.io.ByteArrayOutputStream fo = new java.io.ByteArrayOutputStream();
            if (!ImageIO.write(img, "jpg", fo)) throw new IllegalArgumentException("No se pudo achicar la imagen.");
            o.writeInt(d.delays()[i]); o.writeInt(fo.size()); o.write(fo.toByteArray());
        }
        return bo.toByteArray();
    }

    static Decoded unpack(byte[] b) throws Exception {
        java.io.DataInputStream in = new java.io.DataInputStream(new ByteArrayInputStream(b));
        in.skipBytes(4);
        int w = in.readInt(), h = in.readInt(), n = in.readInt();
        if (w < 1 || h < 1 || w > MAX_SIDE || h > MAX_SIDE || n < 1 || n > MAX_FRAMES) throw new IllegalArgumentException("Animación inválida.");
        int[][] frames = new int[n][];
        int[] delays = new int[n];
        for (int i = 0; i < n; i++) {
            delays[i] = Math.max(20, in.readInt());
            int len = in.readInt();
            if (len < 0 || len > b.length) throw new IllegalArgumentException("Animación inválida.");
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(in.readNBytes(len)));
            if (img == null || img.getWidth() != w || img.getHeight() != h) throw new IllegalArgumentException("Animación inválida.");
            frames[i] = img.getRGB(0, 0, w, h, null, 0, w);
        }
        return new Decoded(w, h, frames, delays);
    }

    static Decoded decodeRaw(byte[] b) throws Exception {
        boolean gif = b.length > 4 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F';
        boolean webp = b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
        List<BufferedImage> frames = new ArrayList<>();
        List<Integer> delays = new ArrayList<>();
        if (gif) gif(b, frames, delays);
        else if (webp) {
            ImageReader r = new com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi().createReaderInstance();
            try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(b))) {
                r.setInput(in);
                int n = 1;
                try { n = Math.max(1, r.getNumImages(true)); } catch (Exception ignored) { }
                for (int i = 0; i < Math.min(n, 200); i++) { frames.add(r.read(i)); delays.add(100); }
            } finally { r.dispose(); }
        } else {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(b));
            if (img == null) throw new IllegalArgumentException("Formato no soportado: usá PNG, JPG, WEBP o GIF.");
            frames.add(img); delays.add(1000);
        }
        if (frames.isEmpty()) throw new IllegalArgumentException("La imagen está vacía.");
        // too many frames: keep every n-th and add up the delays so the speed stays the same
        int step = (frames.size() + MAX_FRAMES - 1) / MAX_FRAMES;
        List<BufferedImage> keep = new ArrayList<>();
        List<Integer> kd = new ArrayList<>();
        for (int i = 0; i < frames.size(); i += step) {
            int d = 0;
            for (int j = i; j < Math.min(frames.size(), i + step); j++) d += delays.get(j);
            keep.add(frames.get(i)); kd.add(Math.max(20, d));
        }
        int sw = keep.get(0).getWidth(), sh = keep.get(0).getHeight();
        float sc = Math.min(1f, MAX_SIDE / (float) Math.max(sw, sh));
        if (sw * 16 == sh * 56 && sw % 56 == 0 && sw <= 896) sc = 1;   // a garment (see TeeMaker): its own size, whole
        int w = Math.max(1, Math.round(sw * sc)), h = Math.max(1, Math.round(sh * sc));
        int[][] out = new int[keep.size()][];
        for (int i = 0; i < keep.size(); i++) {
            BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = dst.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(keep.get(i), 0, 0, w, h, null);
            g.dispose();
            out[i] = dst.getRGB(0, 0, w, h, null, 0, w);
        }
        return new Decoded(w, h, out, kd.stream().mapToInt(Integer::intValue).toArray());
    }

    static Node child(Node n, String name) {
        for (Node c = n.getFirstChild(); c != null; c = c.getNextSibling()) if (c.getNodeName().equals(name)) return c;
        return null;
    }

    static int attr(Node n, String name, int def) {
        if (n == null) return def;
        NamedNodeMap m = n.getAttributes();
        Node a = m == null ? null : m.getNamedItem(name);
        try { return a == null ? def : Integer.parseInt(a.getNodeValue()); } catch (NumberFormatException e) { return def; }
    }

    /** GIF frames are patches: composite them on a canvas honouring offsets and disposal. */
    /** A copy no bigger than MAX_SIDE on its longest side. */
    static BufferedImage small(BufferedImage src) {
        float sc = Math.min(1f, MAX_SIDE / (float) Math.max(src.getWidth(), src.getHeight()));
        BufferedImage dst = new BufferedImage(Math.max(1, Math.round(src.getWidth() * sc)), Math.max(1, Math.round(src.getHeight() * sc)), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, dst.getWidth(), dst.getHeight(), null);
        g.dispose();
        return dst;
    }

    static void gif(byte[] b, List<BufferedImage> frames, List<Integer> delays) throws Exception {
        ImageReader r = ImageIO.getImageReadersByFormatName("gif").next();
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(b))) {
            r.setInput(in, false);
            int n = r.getNumImages(true);
            int W = 0, H = 0;
            IIOMetadata sm = r.getStreamMetadata();
            if (sm != null) {
                Node lsd = child(sm.getAsTree("javax_imageio_gif_stream_1.0"), "LogicalScreenDescriptor");
                W = attr(lsd, "logicalScreenWidth", 0); H = attr(lsd, "logicalScreenHeight", 0);
            }
            BufferedImage canvas = null, previous = null;
            for (int i = 0; i < Math.min(n, 400); i++) {
                BufferedImage f = r.read(i);
                Node root = r.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
                Node desc = child(root, "ImageDescriptor"), gce = child(root, "GraphicControlExtension");
                int x = attr(desc, "imageLeftPosition", 0), y = attr(desc, "imageTopPosition", 0);
                if (canvas == null) canvas = new BufferedImage(W > 0 ? W : f.getWidth(), H > 0 ? H : f.getHeight(), BufferedImage.TYPE_INT_ARGB);
                String disposal = "none";
                if (gce != null && gce.getAttributes().getNamedItem("disposalMethod") != null) disposal = gce.getAttributes().getNamedItem("disposalMethod").getNodeValue();
                int delay = attr(gce, "delayTime", 10) * 10;
                if (disposal.equals("restoreToPrevious")) previous = copy(canvas);
                Graphics2D g = canvas.createGraphics();
                g.drawImage(f, x, y, null);
                g.dispose();
                frames.add(small(canvas));   // kept small as we go: a long GIF whole at full size would not fit in memory
                delays.add(delay <= 10 ? 100 : delay);
                if (disposal.equals("restoreToBackgroundColor")) {
                    Graphics2D c = canvas.createGraphics();
                    c.setComposite(java.awt.AlphaComposite.Clear);
                    c.fillRect(x, y, f.getWidth(), f.getHeight());
                    c.dispose();
                } else if (disposal.equals("restoreToPrevious") && previous != null) canvas = previous;
            }
        } finally { r.dispose(); }
    }

    static BufferedImage copy(BufferedImage s) {
        BufferedImage c = new BufferedImage(s.getWidth(), s.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = c.createGraphics(); g.drawImage(s, 0, 0, null); g.dispose();
        return c;
    }

    // ------------------------------------------------------------------ files, upload, download

    static String sha1(byte[] b) {
        try { return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-1").digest(b)); } catch (Exception e) { return ""; }
    }

    /** Copies a file from the PC into the media folder after checking it decodes. Returns its key. */
    static String importFile(Path p) throws Exception {
        long size = Files.size(p);
        if (size > 60_000_000) throw new IllegalArgumentException("El archivo pesa más de 60 MB.");
        byte[] b = Files.readAllBytes(p);
        if (b.length > MAX_BYTES) b = pack(decodeRaw(b));   // too heavy to send as it is: the same animation, small and with fewer frames
        if (b.length > MAX_BYTES) throw new IllegalArgumentException("Aun achicada pesa más de 2,5 MB.");
        Decoded d = decode(b);
        String key = sha1(b);
        Files.createDirectories(dir());
        Path to = dir().resolve(key);
        if (!Files.exists(to)) Files.write(to, b);
        install(key, d);
        return key;
    }

    /** Sends one of our files to the server so the clan (or the whole city, for admins) can see it. */
    static void upload(String key) {
        try {
            byte[] all = Files.readAllBytes(dir().resolve(key));
            int total = Math.max(1, (all.length + CHUNK - 1) / CHUNK);
            for (int i = 0; i < total; i++)
                PacketDistributor.sendToServer(new NetworkMod.Blob(key, i, total, java.util.Arrays.copyOfRange(all, i * CHUNK, Math.min(all.length, (i + 1) * CHUNK))));
        } catch (Exception e) { NetworkMod.LOG.warn("upload failed: {}", e.toString()); }
    }

    static void receive(NetworkMod.Blob b) {
        if (!valid(b.key()) || b.total() <= 0 || b.total() > MAX_BYTES / CHUNK + 2 || b.part() < 0 || b.part() >= b.total()) return;
        byte[][] parts = INCOMING.computeIfAbsent(b.key(), k -> new byte[b.total()][]);
        if (parts.length != b.total()) return;
        parts[b.part()] = b.data();
        for (byte[] p : parts) if (p == null) return;
        INCOMING.remove(b.key());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) out.writeBytes(p);
        byte[] all = out.toByteArray();
        if (!sha1(all).equals(b.key())) { FAILED.add(b.key()); return; }
        try { Files.createDirectories(dir()); Files.write(dir().resolve(b.key()), all); } catch (Exception e) { NetworkMod.LOG.warn("media cache write failed: {}", e.toString()); }
        decodeAsync(b.key(), all);
    }

    static void decodeAsync(String key, byte[] bytes) {
        if (!DECODING.add(key)) return;
        Util.backgroundExecutor().execute(() -> {
            try {
                Decoded d = decode(bytes);
                Minecraft.getInstance().execute(() -> { DECODING.remove(key); install(key, d); });
            } catch (Exception e) {
                Minecraft.getInstance().execute(() -> { DECODING.remove(key); FAILED.add(key); });
            }
        });
    }

    static void install(String key, Decoded d) {
        Img old = LOADED.remove(key);
        if (old != null) release(old);
        LOADED.put(key, new Img(key, d));
        evict();
    }

    static void evict() {
        long sum = 0;
        for (Img i : LOADED.values()) sum += i.pixels();
        Iterator<Img> it = LOADED.values().iterator();
        while (sum > BUDGET && LOADED.size() > 1 && it.hasNext()) {   // oldest first (access order)
            Img i = it.next();
            sum -= i.pixels();
            release(i);
            it.remove();
        }
    }

    static void release(Img i) {
        var tm = Minecraft.getInstance().getTextureManager();
        for (ResourceLocation r : i.tex) if (r != null) tm.release(r);
        if (i.tinted != null) for (ResourceLocation r : i.tinted) if (r != null) tm.release(r);
        if (i.pixel != null) for (ResourceLocation r : i.pixel) if (r != null) tm.release(r);
        if (i.pixelTint != null) for (ResourceLocation r : i.pixelTint) if (r != null) tm.release(r);
    }

    /** The image if it's ready; otherwise starts loading it (disk, then server) and returns null. */
    static Img get(String key) {
        if (!valid(key)) return null;
        Img i = LOADED.get(key);
        if (i != null || DECODING.contains(key) || FAILED.contains(key)) return i;
        Path p = dir().resolve(key);
        if (Files.exists(p)) {
            try { decodeAsync(key, Files.readAllBytes(p)); } catch (Exception e) { FAILED.add(key); }
        } else if (REQUESTED.add(key) && Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new NetworkMod.Blob(key, -1, 0, new byte[0]));
        }
        return null;
    }

    // ------------------------------------------------------------------ drawing

    static ResourceLocation upload(String key, int frame, int[] argb, int w, int h, String suffix) {
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, w, h, false);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int c = argb[y * w + x];
            img.setPixelRGBA(x, y, (c & 0xFF00FF00) | (c >> 16 & 0xFF) | (c & 0xFF) << 16);   // ARGB -> ABGR
        }
        ResourceLocation rl = ResourceLocation.fromNamespaceAndPath("network", "media/" + key + "/" + frame + suffix);
        Minecraft.getInstance().getTextureManager().register(rl, new DynamicTexture(img));
        return rl;
    }

    /** hue in degrees (-180..180), saturation and contrast as multipliers (1 = unchanged). */
    static int[] tint(int[] src, float hue, float sat, float con) {
        int[] out = new int[src.length];
        float[] hsb = new float[3];
        for (int i = 0; i < src.length; i++) {
            int c = src[i], a = c >>> 24;
            if (a == 0) continue;
            java.awt.Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, hsb);
            float hh = (hsb[0] + hue / 360f + 1) % 1f, ss = Math.min(1, hsb[1] * sat);
            int rgb = java.awt.Color.HSBtoRGB(hh, ss, hsb[2]);
            int r = cont(rgb >> 16 & 255, con), g = cont(rgb >> 8 & 255, con), b = cont(rgb & 255, con);
            out[i] = a << 24 | r << 16 | g << 8 | b;
        }
        return out;
    }

    static int cont(int v, float con) { return Math.max(0, Math.min(255, Math.round((v - 127.5f) * con + 127.5f))); }

    static ResourceLocation texture(Img i, int f, float hue, float sat, float con) {
        if (Math.abs(hue) < 0.5f && Math.abs(sat - 1) < 0.01f && Math.abs(con - 1) < 0.01f) {
            if (i.tex[f] == null) i.tex[f] = upload(i.key, f, i.argb[f], i.w, i.h, "");
            return i.tex[f];
        }
        String tk = Math.round(hue) + ":" + Math.round(sat * 100) + ":" + Math.round(con * 100);
        if (!tk.equals(i.tintKey)) {   // one tinted copy per image: drop the previous one
            if (i.tinted != null) for (ResourceLocation r : i.tinted) if (r != null) Minecraft.getInstance().getTextureManager().release(r);
            i.tinted = new ResourceLocation[i.argb.length];
            i.tintKey = tk;
        }
        if (i.tinted[f] == null) i.tinted[f] = upload(i.key, f, tint(i.argb[f], hue, sat, con), i.w, i.h, "_t" + tk.hashCode());
        return i.tinted[f];
    }

    /** Draws the image (current GIF frame) stretched to w x h with its top-left at the current pose origin. */
    static boolean draw(GuiGraphics g, String key, float w, float h, float hue, float sat, float con, float alpha) {
        Img i = get(key);
        if (i == null) {
            long t = Util.getMillis();
            g.fill(0, 0, Math.max(1, Math.round(w)), Math.max(1, Math.round(h)), Ui.alpha(0xFF141414, alpha));
            int s = Math.max(2, Math.round(Math.min(w, h) / 6));
            int px = Math.round(w / 2 - s / 2f + (float) Math.sin(t / 200.0) * s), py = Math.round(h / 2 - s / 2f);
            g.fill(px, py, px + s, py + s, Ui.alpha(FAILED.contains(key) ? 0xFFFF1F3D : 0xFFD8C8A8, alpha));
            return false;
        }
        ResourceLocation rl = texture(i, i.frame(Util.getMillis()), hue, sat, con);
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, alpha);
        g.pose().pushPose();
        g.pose().scale(w / i.w, h / i.h, 1);
        g.blit(rl, 0, 0, 0, 0, i.w, i.h, i.w, i.h);
        g.pose().popPose();
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        return true;
    }

    static float aspect(String key) { Img i = get(key); return i == null ? 1 : i.w / (float) i.h; }

    /** Average colour of a frame (RGB), brightened a little: the light a screen showing it throws around. */
    static int average(Img i, int f) {
        if (i.avg == null) i.avg = new int[i.argb.length];
        if (i.avg[f] == 0) {
            long r = 0, g = 0, b = 0, n = 0;
            int[] px = i.argb[f];
            for (int k = 0; k < px.length; k += 7) {
                int c = px[k], a = c >>> 24;
                if (a < 32) continue;
                r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; n++;
            }
            if (n == 0) n = 1;
            int rr = (int) (r / n), gg = (int) (g / n), bb = (int) (b / n), mx = Math.max(1, Math.max(rr, Math.max(gg, bb)));
            float lift = Math.min(2.2f, 200f / mx);   // keep the hue, push the brightness so dark GIFs still light the square
            i.avg[f] = 0xFF000000 | Math.min(255, Math.round(rr * lift)) << 16 | Math.min(255, Math.round(gg * lift)) << 8 | Math.min(255, Math.round(bb * lift));
        }
        return i.avg[f] & 0xFFFFFF;
    }

    /** A blocky copy of a frame (at most `side` pixels across, drawn without smoothing): images on the map look pixel-art. */
    static ResourceLocation pixelated(Img i, int f, int side, float hue, float sat, float con) {
        boolean plain = Math.abs(hue) < 0.5f && Math.abs(sat - 1) < 0.01f && Math.abs(con - 1) < 0.01f;
        if (!plain) {
            String tk = Math.round(hue) + ":" + Math.round(sat * 100) + ":" + Math.round(con * 100);
            if (!tk.equals(i.pixelTintKey) || i.pixelTint == null) {
                if (i.pixelTint != null) for (ResourceLocation r : i.pixelTint) if (r != null) Minecraft.getInstance().getTextureManager().release(r);
                i.pixelTint = new ResourceLocation[i.argb.length];
                i.pixelTintKey = tk;
            }
            if (i.pixelTint[f] == null) {
                int[] px = blocky(i, f, side);
                float sc = Math.min(1f, side / (float) Math.max(i.w, i.h));
                i.pixelTint[f] = upload(i.key, f, tint(px, hue, sat, con), Math.max(1, Math.round(i.w * sc)), Math.max(1, Math.round(i.h * sc)), "_pt" + tk.hashCode());
            }
            return i.pixelTint[f];
        }
        if (i.pixel == null) i.pixel = new ResourceLocation[i.argb.length];
        if (i.pixel[f] == null) {
            float sc = Math.min(1f, side / (float) Math.max(i.w, i.h));
            i.pixel[f] = upload(i.key, f, blocky(i, f, side), Math.max(1, Math.round(i.w * sc)), Math.max(1, Math.round(i.h * sc)), "_px");
        }
        return i.pixel[f];
    }

    /** The frame shrunk to at most `side` px across by averaging blocks. */
    static int[] blocky(Img i, int f, int side) {
        {
            float sc = Math.min(1f, side / (float) Math.max(i.w, i.h));
            int w = Math.max(1, Math.round(i.w * sc)), h = Math.max(1, Math.round(i.h * sc));
            int[] src = i.argb[f], out = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {   // box average of each block, so it doesn't shimmer
                int x0 = x * i.w / w, x1 = Math.max(x0 + 1, (x + 1) * i.w / w), y0 = y * i.h / h, y1 = Math.max(y0 + 1, (y + 1) * i.h / h);
                long a = 0, r = 0, g = 0, b = 0, n = 0;
                for (int yy = y0; yy < y1; yy++) for (int xx = x0; xx < x1; xx++) { int c = src[yy * i.w + xx]; a += c >>> 24; r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; n++; }
                out[y * w + x] = (int) (a / n) << 24 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
            }
            return out;
        }
    }

    /** How many squares across an image has on the map: still pixel-art, but you can tell what it is. */
    static final int MAP_SIDE = 112;

    /** Like draw, but blocky: how images look on the map. */
    static boolean drawPixel(GuiGraphics g, String key, float w, float h, float hue, float sat, float con, float alpha) {
        Img i = get(key);
        if (i == null) return draw(g, key, w, h, hue, sat, con, alpha);
        ResourceLocation rl = pixelated(i, i.frame(Util.getMillis()), MAP_SIDE, hue, sat, con);
        float sc = Math.min(1f, MAP_SIDE / (float) Math.max(i.w, i.h));
        int pw = Math.max(1, Math.round(i.w * sc)), ph = Math.max(1, Math.round(i.h * sc));
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, alpha);
        g.pose().pushPose();
        g.pose().scale(w / pw, h / ph, 1);
        g.blit(rl, 0, 0, 0, 0, pw, ph, pw, ph);
        g.pose().popPose();
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        return true;
    }
}
