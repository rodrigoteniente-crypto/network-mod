package com.rodsquare.network;

import com.sun.jna.Function;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Guid;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;

/**
 * Windows only: what the PC is playing right now (its default output), as Windows' own "loopback" capture gives it —
 * no extra device to switch on. COM through JNA, method by method on the interfaces' tables.
 */
final class Wasapi implements AutoCloseable {
    static final Guid.GUID CLSID_ENUM = new Guid.GUID("{BCDE0395-E52F-467C-8E3D-C4579291692E}"), IID_ENUM = new Guid.GUID("{A95664D2-9614-4F35-A746-DE8DB63617E6}"),
        IID_CLIENT = new Guid.GUID("{1CB9AD4C-DBFA-4C32-B178-C2F568A703B2}"), IID_CAPTURE = new Guid.GUID("{C8ADBD64-E71E-48A0-A4DE-185C395CD317}");
    static final int CLSCTX_ALL = 23;

    Pointer en, dev, client, cap, fmt;
    final int channels, rate, block, bits;
    final boolean flt;

    /** Method i of a COM object's table, the object first. */
    static int call(Pointer o, int i, Object... a) {
        Pointer vt = o.getPointer(0);
        Function f = Function.getFunction(vt.getPointer((long) i * Native.POINTER_SIZE), Function.ALT_CONVENTION);
        Object[] all = new Object[a.length + 1];
        all[0] = o;
        System.arraycopy(a, 0, all, 1, a.length);
        return f.invokeInt(all);
    }
    static void ok(int hr, String what) throws Exception { if (hr < 0) throw new Exception(what + " 0x" + Integer.toHexString(hr)); }

    Wasapi() throws Exception {
        Ole32.INSTANCE.CoInitializeEx(null, 0);
        PointerByReference p = new PointerByReference();
        ok(Ole32.INSTANCE.CoCreateInstance(CLSID_ENUM, null, CLSCTX_ALL, IID_ENUM, p).intValue(), "enumerador"); en = p.getValue();
        ok(call(en, 4, 0, 0, p), "salida"); dev = p.getValue();   // GetDefaultAudioEndpoint(eRender, eConsole)
        ok(call(dev, 3, IID_CLIENT, CLSCTX_ALL, null, p), "cliente"); client = p.getValue();   // Activate
        ok(call(client, 8, p), "formato"); fmt = p.getValue();   // GetMixFormat
        int tag = fmt.getShort(0) & 0xFFFF;
        channels = Math.max(1, fmt.getShort(2)); rate = fmt.getInt(4); block = fmt.getShort(12); bits = fmt.getShort(14);
        flt = tag == 3 || tag == 0xFFFE && fmt.getInt(24) == 3;   // IEEE float (plain, or "extensible" with that subtype)
        ok(call(client, 3, 0, 0x00020000, 10_000_000L, 0L, fmt, null), "iniciar");   // Initialize(shared, LOOPBACK, 1 s)
        ok(call(client, 14, IID_CAPTURE, p), "captura"); cap = p.getValue();   // GetService
        ok(call(client, 10), "arrancar");   // Start
    }

    /** Whatever was played since the last time: mono, at the device's rate (none while the PC plays nothing). */
    float[] read() {
        float[] out = new float[0];
        int n = 0;
        IntByReference next = new IntByReference();
        if (call(cap, 5, next) < 0) return out;   // GetNextPacketSize
        while (next.getValue() > 0) {
            PointerByReference data = new PointerByReference();
            IntByReference frames = new IntByReference(), flags = new IntByReference();
            if (call(cap, 3, data, frames, flags, null, null) < 0) break;   // GetBuffer
            int fr = frames.getValue();
            boolean silent = (flags.getValue() & 2) != 0;
            Pointer d = data.getValue();
            if (n + fr > out.length) out = java.util.Arrays.copyOf(out, Math.max(n + fr, out.length * 2));
            for (int i = 0; i < fr; i++) {
                float s = 0;
                if (!silent) for (int c = 0; c < channels; c++) {
                    long at = (long) i * block + (long) c * (bits / 8);
                    s += flt && bits == 32 ? d.getFloat(at) : bits == 16 ? d.getShort(at) / 32768f : bits == 32 ? d.getInt(at) / 2147483648f : 0;
                }
                out[n++] = s / channels;
            }
            call(cap, 4, fr);   // ReleaseBuffer
            if (call(cap, 5, next) < 0) break;
        }
        return n == out.length ? out : java.util.Arrays.copyOf(out, n);
    }

    @Override
    public void close() {
        try { if (client != null) call(client, 11); } catch (Throwable ignored) { }   // Stop
        for (Pointer o : new Pointer[]{cap, client, dev, en}) try { if (o != null) call(o, 2); } catch (Throwable ignored) { }   // Release
        try { if (fmt != null) Ole32.INSTANCE.CoTaskMemFree(fmt); } catch (Throwable ignored) { }
        try { Ole32.INSTANCE.CoUninitialize(); } catch (Throwable ignored) { }
    }
}
