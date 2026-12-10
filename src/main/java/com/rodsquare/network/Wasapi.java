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
    int channels, rate, block, bits;
    boolean flt, ownFmt;
    com.sun.jna.platform.win32.WinNT.HANDLE event;
    Object[] keep;   // (the completion handler's pieces, alive while Windows may call them)

    /** Method i of a COM object's table, the object first. */
    static final Guid.GUID IID_SM2 = new Guid.GUID("{77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F}"), IID_SC2 = new Guid.GUID("{BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D}"),
        IID_SAV = new Guid.GUID("{87CE5498-68D6-44E5-9215-6DA47EF883D8}");
    /** The programs muted here (by process): only these are given their sound back. */
    static final java.util.Set<Integer> MUTED = new java.util.HashSet<>();

    /**
     * AISLAR SONIDO: on, every other program is muted in Windows' mixer (what they play still reaches the TV, taken per
     * program); off, the ones muted here get their sound back. On the thread that captures (COM is set up there).
     */
    static void isolate(boolean on) {
        Pointer en = null, dev = null, sm = null, se = null;
        try {
            PointerByReference p = new PointerByReference();
            ok(Ole32.INSTANCE.CoCreateInstance(CLSID_ENUM, null, CLSCTX_ALL, IID_ENUM, p).intValue(), "enumerador"); en = p.getValue();
            ok(call(en, 4, 0, 0, p), "salida"); dev = p.getValue();
            ok(call(dev, 3, IID_SM2, CLSCTX_ALL, null, p), "sesiones"); sm = p.getValue();   // IAudioSessionManager2
            ok(call(sm, 5, p), "lista"); se = p.getValue();   // GetSessionEnumerator
            IntByReference n = new IntByReference();
            call(se, 3, n);
            int me = com.sun.jna.platform.win32.Kernel32.INSTANCE.GetCurrentProcessId();
            for (int i = 0; i < n.getValue(); i++) {
                PointerByReference c = new PointerByReference(), c2 = new PointerByReference(), v = new PointerByReference();
                if (call(se, 4, i, c) < 0 || c.getValue() == null) continue;
                Pointer ctl = c.getValue();
                if (call(ctl, 0, IID_SC2, c2) >= 0 && c2.getValue() != null) {
                    IntByReference pid = new IntByReference();
                    call(c2.getValue(), 14, pid);   // GetProcessId
                    int id = pid.getValue();
                    if (id != me && id != 0 && call(ctl, 0, IID_SAV, v) >= 0 && v.getValue() != null) {
                        IntByReference m = new IntByReference();
                        call(v.getValue(), 6, m);   // GetMute
                        if (on && m.getValue() == 0) { call(v.getValue(), 5, 1, null); MUTED.add(id); }
                        else if (!on && MUTED.contains(id)) call(v.getValue(), 5, 0, null);
                        call(v.getValue(), 2);
                    }
                    call(c2.getValue(), 2);
                }
                call(ctl, 2);
            }
            if (!on) MUTED.clear();
        } catch (Throwable t) { NetworkMod.LOG.warn("tele, aislar sonido: {}", t.toString()); }
        finally { for (Pointer q : new Pointer[]{se, sm, dev, en}) if (q != null) try { call(q, 2); } catch (Throwable ignored) { } }
    }

    // ---------------------------------------------------------------- MANDAR A LA TELE: a program to a speaker nobody hears (a virtual cable)

    /** The programs playing sound now (not this game): {pid, name}. On a thread of its own (COM). */
    static java.util.List<Object[]> programs() {
        java.util.List<Object[]> out = new java.util.ArrayList<>();
        Ole32.INSTANCE.CoInitializeEx(null, 0);
        Pointer en = null, dev = null, sm = null, se = null;
        try {
            PointerByReference p = new PointerByReference();
            ok(Ole32.INSTANCE.CoCreateInstance(CLSID_ENUM, null, CLSCTX_ALL, IID_ENUM, p).intValue(), "enumerador"); en = p.getValue();
            ok(call(en, 4, 0, 0, p), "salida"); dev = p.getValue();
            ok(call(dev, 3, IID_SM2, CLSCTX_ALL, null, p), "sesiones"); sm = p.getValue();
            ok(call(sm, 5, p), "lista"); se = p.getValue();
            IntByReference n = new IntByReference();
            call(se, 3, n);
            int me = com.sun.jna.platform.win32.Kernel32.INSTANCE.GetCurrentProcessId();
            java.util.Set<Integer> seen = new java.util.HashSet<>();
            for (int i = 0; i < n.getValue(); i++) {
                PointerByReference c = new PointerByReference(), c2 = new PointerByReference();
                if (call(se, 4, i, c) < 0 || c.getValue() == null) continue;
                if (call(c.getValue(), 0, IID_SC2, c2) >= 0 && c2.getValue() != null) {
                    IntByReference pid = new IntByReference();
                    call(c2.getValue(), 14, pid);
                    int id = pid.getValue();
                    if (id != me && id != 0 && seen.add(id)) out.add(new Object[]{id, name(id)});
                    call(c2.getValue(), 2);
                }
                call(c.getValue(), 2);
            }
        } catch (Throwable t) { NetworkMod.LOG.warn("tele, programas: {}", t.toString()); }
        finally { for (Pointer q : new Pointer[]{se, sm, dev, en}) if (q != null) try { call(q, 2); } catch (Throwable ignored) { } }
        return out;
    }

    static String name(int pid) {
        var k = com.sun.jna.platform.win32.Kernel32.INSTANCE;
        var h = k.OpenProcess(0x1000, false, pid);
        if (h == null) return "programa " + pid;
        try {
            String f = com.sun.jna.platform.win32.Kernel32Util.QueryFullProcessImageName(h, 0);
            f = f.substring(Math.max(f.lastIndexOf('\\'), f.lastIndexOf('/')) + 1);
            return f.toLowerCase().endsWith(".exe") ? f.substring(0, f.length() - 4) : f;
        } catch (Throwable t) { return "programa " + pid; }
        finally { k.CloseHandle(h); }
    }

    static final Guid.GUID PKEY_NAME = new Guid.GUID("{A45C254E-DF1C-4EFD-8020-67D146A850E0}");
    /** The virtual cable's speaker ("CABLE Input" and the like), as Windows names it: its id, or null if there is none. */
    static String cable() {
        Pointer en = null, col = null;
        try {
            PointerByReference p = new PointerByReference();
            ok(Ole32.INSTANCE.CoCreateInstance(CLSID_ENUM, null, CLSCTX_ALL, IID_ENUM, p).intValue(), "enumerador"); en = p.getValue();
            ok(call(en, 3, 0, 1, p), "salidas"); col = p.getValue();   // EnumAudioEndpoints(eRender, ACTIVE)
            IntByReference n = new IntByReference();
            call(col, 3, n);
            for (int i = 0; i < n.getValue(); i++) {
                PointerByReference d = new PointerByReference(), ps = new PointerByReference(), id = new PointerByReference();
                if (call(col, 4, i, d) < 0 || d.getValue() == null) continue;
                Pointer dev = d.getValue();
                String nm = "";
                if (call(dev, 4, 0, ps) >= 0 && ps.getValue() != null) {   // its name, from its property store
                    com.sun.jna.Memory key = new com.sun.jna.Memory(20);
                    key.write(0, PKEY_NAME.toByteArray(), 0, 16); key.setInt(16, 14);
                    com.sun.jna.Memory pv = new com.sun.jna.Memory(24);
                    pv.clear();
                    if (call(ps.getValue(), 5, key, pv) >= 0 && pv.getShort(0) == 31 && pv.getPointer(8) != null) nm = pv.getPointer(8).getWideString(0);
                    call(ps.getValue(), 2);
                }
                String low = nm.toLowerCase();
                if ((low.contains("cable") || low.contains("vb-audio")) && call(dev, 5, id) >= 0 && id.getValue() != null) {
                    String s = id.getValue().getWideString(0);
                    Ole32.INSTANCE.CoTaskMemFree(id.getValue());
                    call(dev, 2);
                    return s;
                }
                call(dev, 2);
            }
        } catch (Throwable t) { NetworkMod.LOG.warn("tele, cable: {}", t.toString()); }
        finally { for (Pointer q : new Pointer[]{col, en}) if (q != null) try { call(q, 2); } catch (Throwable ignored) { } }
        return null;
    }

    interface Combase extends com.sun.jna.win32.StdCallLibrary {
        Combase I = Native.load("combase", Combase.class);
        int WindowsCreateString(com.sun.jna.WString s, int n, PointerByReference out);
        int WindowsDeleteString(Pointer s);
        int RoGetActivationFactory(Pointer cls, Guid.GUID iid, PointerByReference out);
    }
    static final String[] POLICY_IID = {"{AB3D4648-E242-459F-B02F-541C70306324}", "{2A59116D-6C4F-45E0-A74F-707E3FEF9258}"};   // (Windows 11 / Windows 10)

    /** Program pid to the speaker id (null: back to the PC's own), as Windows' per-app setting does. False where Windows will not. */
    static boolean route(int pid, String devId) {
        PointerByReference cls = new PointerByReference(), dev = new PointerByReference(), f = new PointerByReference();
        try {
            String cn = "Windows.Media.Internal.AudioPolicyConfig";
            if (Combase.I.WindowsCreateString(new com.sun.jna.WString(cn), cn.length(), cls) < 0) return false;
            Pointer factory = null;
            for (String iid : POLICY_IID) if (Combase.I.RoGetActivationFactory(cls.getValue(), new Guid.GUID(iid), f) >= 0 && f.getValue() != null) { factory = f.getValue(); break; }
            if (factory == null) return false;
            Pointer hs = null;
            if (devId != null) {
                String full = "\\\\?\\SWD#MMDEVAPI#" + devId + "#{e6327cad-dcec-4949-ae8a-991e976a79d2}";
                if (Combase.I.WindowsCreateString(new com.sun.jna.WString(full), full.length(), dev) < 0) return false;
                hs = dev.getValue();
            }
            boolean ok = call(factory, 25, pid, 0, 0, hs) >= 0 & call(factory, 25, pid, 0, 1, hs) >= 0;   // SetPersistedDefaultAudioEndpoint: console and multimedia
            call(factory, 2);
            return ok;
        } catch (Throwable t) { NetworkMod.LOG.warn("tele, mandar a la tele: {}", t.toString()); return false; }
        finally {
            if (dev.getValue() != null) Combase.I.WindowsDeleteString(dev.getValue());
            if (cls.getValue() != null) Combase.I.WindowsDeleteString(cls.getValue());
        }
    }

    static int call(Pointer o, int i, Object... a) {
        Pointer vt = o.getPointer(0);
        Function f = Function.getFunction(vt.getPointer((long) i * Native.POINTER_SIZE), Function.ALT_CONVENTION);
        Object[] all = new Object[a.length + 1];
        all[0] = o;
        System.arraycopy(a, 0, all, 1, a.length);
        return f.invokeInt(all);
    }
    static void ok(int hr, String what) throws Exception { if (hr < 0) throw new Exception(what + " 0x" + Integer.toHexString(hr)); }

    /** Windows 11 (and 10 from build 20348): everything the PC plays except this game, so its own sounds (the TV itself, voices) are not sent back round. */
    static boolean canExclude() {
        try { return Integer.parseInt(com.sun.jna.platform.win32.Advapi32Util.registryGetStringValue(com.sun.jna.platform.win32.WinReg.HKEY_LOCAL_MACHINE, "SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion", "CurrentBuildNumber").trim()) >= 20348; }
        catch (Throwable t) { return false; }
    }

    interface Mmdev extends com.sun.jna.win32.StdCallLibrary {
        Mmdev I = Native.load("Mmdevapi", Mmdev.class);
        int ActivateAudioInterfaceAsync(com.sun.jna.WString path, Guid.GUID riid, Pointer params, Pointer handler, PointerByReference op);
    }
    interface QI extends com.sun.jna.win32.StdCallLibrary.StdCallCallback { int callback(Pointer thiz, Pointer riid, Pointer ppv); }
    interface Ref extends com.sun.jna.win32.StdCallLibrary.StdCallCallback { int callback(Pointer thiz); }
    interface Done extends com.sun.jna.win32.StdCallLibrary.StdCallCallback { int callback(Pointer thiz, Pointer op); }
    static final Guid.GUID IID_UNKNOWN = new Guid.GUID("{00000000-0000-0000-C000-000000000046}"), IID_HANDLER = new Guid.GUID("{41D949AB-9862-444A-80F6-C261334DA5EB}"),
        IID_AGILE = new Guid.GUID("{94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90}");

    /** exclude: everything but this game (throws where Windows cannot); else: all the PC plays. */
    Wasapi(boolean exclude) throws Exception {
        Ole32.INSTANCE.CoInitializeEx(null, 0);
        if (exclude) { processLoopback(); return; }
        system();
    }

    /** The game left out: Windows' "process loopback", asked for with a small COM object of ours that it calls back. */
    void processLoopback() throws Exception {
        int pid = com.sun.jna.platform.win32.Kernel32.INSTANCE.GetCurrentProcessId();
        com.sun.jna.Memory params = new com.sun.jna.Memory(12);
        params.setInt(0, 1); params.setInt(4, pid); params.setInt(8, 1);   // PROCESS_LOOPBACK, this process, EXCLUDE its tree
        com.sun.jna.Memory pv = new com.sun.jna.Memory(24);
        pv.clear(); pv.setShort(0, (short) 65); pv.setInt(8, 12); pv.setPointer(16, params);   // PROPVARIANT: VT_BLOB
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        Pointer[] got = new Pointer[1];
        int[] res = {-1};
        QI qi = new QI() { @Override public int callback(Pointer thiz, Pointer riid, Pointer ppv) {
            Guid.GUID g = new Guid.GUID(riid);
            if (g.equals(IID_UNKNOWN) || g.equals(IID_HANDLER) || g.equals(IID_AGILE)) { ppv.setPointer(0, thiz); return 0; }
            ppv.setPointer(0, null);
            return 0x80004002;   // E_NOINTERFACE
        } };
        Ref add = new Ref() { @Override public int callback(Pointer thiz) { return 2; } }, rel = new Ref() { @Override public int callback(Pointer thiz) { return 1; } };
        Done fin = new Done() { @Override public int callback(Pointer thiz, Pointer op) {
            try { IntByReference hr = new IntByReference(); PointerByReference unk = new PointerByReference(); call(op, 3, hr, unk); res[0] = hr.getValue(); got[0] = unk.getValue(); }   // GetActivateResult
            catch (Throwable t) { NetworkMod.LOG.warn("tele, sonido: {}", t.toString()); }
            finally { done.countDown(); }
            return 0;
        } };
        com.sun.jna.Memory vt = new com.sun.jna.Memory(4L * Native.POINTER_SIZE);
        vt.setPointer(0, com.sun.jna.CallbackReference.getFunctionPointer(qi));
        vt.setPointer(Native.POINTER_SIZE, com.sun.jna.CallbackReference.getFunctionPointer(add));
        vt.setPointer(2L * Native.POINTER_SIZE, com.sun.jna.CallbackReference.getFunctionPointer(rel));
        vt.setPointer(3L * Native.POINTER_SIZE, com.sun.jna.CallbackReference.getFunctionPointer(fin));
        com.sun.jna.Memory obj = new com.sun.jna.Memory(Native.POINTER_SIZE);
        obj.setPointer(0, vt);
        keep = new Object[]{qi, add, rel, fin, vt, obj, params, pv};
        PointerByReference op = new PointerByReference();
        ok(Mmdev.I.ActivateAudioInterfaceAsync(new com.sun.jna.WString("VAD\\Process_Loopback"), IID_CLIENT, pv, obj, op), "activar");
        if (!done.await(4, java.util.concurrent.TimeUnit.SECONDS)) throw new Exception("sin respuesta");
        ok(res[0], "resultado");
        client = got[0];
        if (client == null) throw new Exception("sin cliente");
        if (op.getValue() != null) call(op.getValue(), 2);
        com.sun.jna.Memory f = new com.sun.jna.Memory(20);   // ours: 48 kHz, stereo, 16 bit
        f.clear(); f.setShort(0, (short) 1); f.setShort(2, (short) 2); f.setInt(4, 48000); f.setInt(8, 192000); f.setShort(12, (short) 4); f.setShort(14, (short) 16);
        fmt = f; ownFmt = true;
        channels = 2; rate = 48000; block = 4; bits = 16; flt = false;
        event = com.sun.jna.platform.win32.Kernel32.INSTANCE.CreateEvent(null, false, false, null);
        ok(call(client, 3, 0, 0x00020000 | 0x00040000 | 0x80000000 | 0x08000000, 200_000L, 0L, fmt, null), "iniciar");   // LOOPBACK | EVENTCALLBACK | AUTOCONVERTPCM | SRC_DEFAULT_QUALITY
        ok(call(client, 13, event.getPointer()), "evento");   // SetEventHandle
        PointerByReference p = new PointerByReference();
        ok(call(client, 14, IID_CAPTURE, p), "captura"); cap = p.getValue();
        ok(call(client, 10), "arrancar");
    }

    /** Until there may be something new: Windows' signal, or a short wait. */
    void idle() throws InterruptedException {
        if (event != null) com.sun.jna.platform.win32.Kernel32.INSTANCE.WaitForSingleObject(event, 20);
        else Thread.sleep(8);
    }

    void system() throws Exception {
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
        try { if (fmt != null && !ownFmt) Ole32.INSTANCE.CoTaskMemFree(fmt); } catch (Throwable ignored) { }
        try { if (event != null) com.sun.jna.platform.win32.Kernel32.INSTANCE.CloseHandle(event); } catch (Throwable ignored) { }
        try { Ole32.INSTANCE.CoUninitialize(); } catch (Throwable ignored) { }
    }
}
