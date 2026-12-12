package com.rodsquare.network;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The system's file dialog (LWJGL tinyfd, when this PC has it); null or empty if cancelled or unavailable. */
final class Pick {
    static Path file() {
        List<Path> l = files("NETWORK · elegí una imagen", new String[]{"*.png", "*.jpg", "*.jpeg", "*.gif", "*.webp", "*.bmp"}, "Imágenes (PNG, JPG, GIF, WEBP)", false);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Files of the given kinds; many at once if asked. */
    static List<Path> files(String title, String[] kinds, String what, boolean many) {
        List<Path> out = new ArrayList<>();
        try {
            Class<?> c = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
            try (org.lwjgl.system.MemoryStack st = org.lwjgl.system.MemoryStack.stackPush()) {
                org.lwjgl.PointerBuffer f = st.mallocPointer(kinds.length);
                for (String s : kinds) f.put(st.UTF8(s));
                f.flip();
                String picked = (String) c.getMethod("tinyfd_openFileDialog", CharSequence.class, CharSequence.class, org.lwjgl.PointerBuffer.class, CharSequence.class, boolean.class)
                    .invoke(null, title, MapScreen.folder().toString() + java.io.File.separator, f, what, many);
                if (picked != null) for (String p : picked.split("\\|")) if (!p.isBlank()) out.add(Path.of(p));
            }
        } catch (Throwable t) {
            return out;
        }
        return out;
    }
}
