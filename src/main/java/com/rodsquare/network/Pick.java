package com.rodsquare.network;

import java.nio.file.Path;

/** The system's file dialog for images (LWJGL tinyfd, when this PC has it); null if cancelled or unavailable. */
final class Pick {
    static Path file() {
        try {
            Class<?> c = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
            try (org.lwjgl.system.MemoryStack st = org.lwjgl.system.MemoryStack.stackPush()) {
                org.lwjgl.PointerBuffer f = st.mallocPointer(6);
                for (String s : new String[]{"*.png", "*.jpg", "*.jpeg", "*.gif", "*.webp", "*.bmp"}) f.put(st.UTF8(s));
                f.flip();
                String picked = (String) c.getMethod("tinyfd_openFileDialog", CharSequence.class, CharSequence.class, org.lwjgl.PointerBuffer.class, CharSequence.class, boolean.class)
                    .invoke(null, "NETWORK · elegí una imagen", MapScreen.folder().toString() + java.io.File.separator, f, "Imágenes (PNG, JPG, GIF, WEBP)", false);
                return picked == null || picked.isBlank() ? null : Path.of(picked);
            }
        } catch (Throwable t) {
            return null;
        }
    }
}
