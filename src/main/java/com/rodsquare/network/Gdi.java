package com.rodsquare.network;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.GDI32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinGDI;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import java.util.ArrayList;
import java.util.List;

/** Windows only: the monitors, and one of them grabbed small (GDI, through the JNA that comes with the game). */
final class Gdi {
    interface G extends StdCallLibrary {
        G I = Native.load("gdi32", G.class, W32APIOptions.DEFAULT_OPTIONS);
        boolean StretchBlt(WinDef.HDC dst, int x, int y, int w, int h, WinDef.HDC src, int sx, int sy, int sw, int sh, int rop);
        int SetStretchBltMode(WinDef.HDC hdc, int mode);
        boolean SetBrushOrgEx(WinDef.HDC hdc, int x, int y, Pointer prev);
    }

    record Mon(int x, int y, int w, int h, boolean primary) {}

    /** The monitors, the main one first. */
    static List<Mon> monitors() {
        List<Mon> out = new ArrayList<>();
        User32.INSTANCE.EnumDisplayMonitors(null, null, new WinUser.MONITORENUMPROC() {
            @Override
            public int apply(WinUser.HMONITOR hMon, WinDef.HDC hdc, WinDef.RECT r, WinDef.LPARAM lp) {
                WinUser.MONITORINFO mi = new WinUser.MONITORINFO();
                User32.INSTANCE.GetMonitorInfo(hMon, mi);
                out.add(new Mon(mi.rcMonitor.left, mi.rcMonitor.top, mi.rcMonitor.right - mi.rcMonitor.left, mi.rcMonitor.bottom - mi.rcMonitor.top, (mi.dwFlags & 1) != 0));
                return 1;
            }
        }, new WinDef.LPARAM(0));
        out.sort((a, b) -> Boolean.compare(b.primary(), a.primary()));
        return out;
    }

    /** One monitor into w×h pixels (ARGB ints, its shape kept with black bars): set up once, grabbed again and again. */
    static final class Grab implements AutoCloseable {
        final WinDef.HDC screen, mem;
        final WinDef.HBITMAP bmp;
        final WinNT.HANDLE old;
        final Pointer bits;
        final int w, h, dx, dy, dw, dh;
        final Mon m;

        Grab(Mon m, int w, int h) {
            this.m = m; this.w = w; this.h = h;
            float s = Math.min(w / (float) m.w(), h / (float) m.h());
            dw = Math.max(1, Math.round(m.w() * s)); dh = Math.max(1, Math.round(m.h() * s)); dx = (w - dw) / 2; dy = (h - dh) / 2;
            screen = User32.INSTANCE.GetDC(null);
            mem = GDI32.INSTANCE.CreateCompatibleDC(screen);
            WinGDI.BITMAPINFO bi = new WinGDI.BITMAPINFO();
            bi.bmiHeader.biWidth = w; bi.bmiHeader.biHeight = -h; bi.bmiHeader.biPlanes = 1; bi.bmiHeader.biBitCount = 32; bi.bmiHeader.biCompression = WinGDI.BI_RGB;
            PointerByReference pp = new PointerByReference();
            bmp = GDI32.INSTANCE.CreateDIBSection(mem, bi, WinGDI.DIB_RGB_COLORS, pp, null, 0);
            bits = pp.getValue();
            old = GDI32.INSTANCE.SelectObject(mem, bmp);
            G.I.SetStretchBltMode(mem, 4);   // HALFTONE: shrunk smoothly
            G.I.SetBrushOrgEx(mem, 0, 0, null);
        }

        int[] grab() {
            bits.clear((long) w * h * 4);
            G.I.StretchBlt(mem, dx, dy, dw, dh, screen, m.x(), m.y(), m.w(), m.h(), 0x00CC0020);   // SRCCOPY
            return bits.getIntArray(0, w * h);
        }

        @Override
        public void close() {
            GDI32.INSTANCE.SelectObject(mem, old);
            GDI32.INSTANCE.DeleteObject(bmp);
            GDI32.INSTANCE.DeleteDC(mem);
            User32.INSTANCE.ReleaseDC(null, screen);
        }
    }
}
