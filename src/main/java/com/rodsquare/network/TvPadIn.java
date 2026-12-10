package com.rodsquare.network;

import com.sun.jna.platform.win32.BaseTSD;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import net.minecraft.client.Minecraft;

/**
 * MODO JUEGO, on the PC of the one showing: each seated player's joystick becomes keys of their own (pressed in the game
 * that has the focus: the emulator, once each player's keys are set in it). Never while Minecraft itself has the focus.
 */
final class TvPadIn {
    private TvPadIn() { }

    /** The controls, in the order of the bits: X O □ △, L1 R1 L2 R2, SELECT START, ↑ ↓ ← →, L3 R3, the left stick ↑ ↓ ← →. */
    static final String[] PAD = {"X", "CÍRCULO", "CUADRADO", "TRIÁNGULO", "L1", "R1", "L2", "R2", "SELECT", "START", "↑", "↓", "←", "→", "L3", "R3", "ANALÓG ↑", "ANALÓG ↓", "ANALÓG ←", "ANALÓG →"};
    /** Seat 2, 3 and 4: a key each (scan codes), and their names to set them in the emulator. */
    static final int[][] SC = {
        {0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19},
        {0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x2C, 0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x32, 0x33, 0x34, 0x35},
        {0x3B, 0x3C, 0x3D, 0x3E, 0x3F, 0x40, 0x41, 0x42, 0x43, 0x44, 0x57, 0x58, 0x52, 0x4F, 0x50, 0x51, 0x4B, 0x4C, 0x4D, 0x47}};
    static final String[][] KEY = {
        {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"},
        {"A", "S", "D", "F", "G", "H", "J", "K", "L", "Ñ", "Z", "X", "C", "V", "B", "N", "M", ",", ".", "-"},
        {"F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12", "NUM 0", "NUM 1", "NUM 2", "NUM 3", "NUM 4", "NUM 5", "NUM 6", "NUM 7"}};
    static final int[] HELD = new int[3];

    /** A seated player's buttons now (main thread): the keys that changed go down or up. */
    static void apply(NetworkMod.TvPad pd) {
        int s = pd.seat() - 2;
        if (s < 0 || s > 2 || !TvClient.streaming || TvClient.game == 0 || !com.sun.jna.Platform.isWindows()) return;
        int bits = Minecraft.getInstance().isWindowActive() ? 0 : pd.bits();   // (Minecraft in front: nothing pressed in it)
        int diff = bits ^ HELD[s];
        if (diff == 0) return;
        try {
            java.util.List<WinUser.INPUT> l = new java.util.ArrayList<>();
            for (int b = 0; b < 20; b++) if ((diff >> b & 1) != 0) l.add(key(SC[s][b], (bits >> b & 1) == 0));
            WinUser.INPUT[] arr = (WinUser.INPUT[]) new WinUser.INPUT().toArray(l.size());
            for (int i = 0; i < l.size(); i++) { arr[i].type = l.get(i).type; arr[i].input.setType("ki"); arr[i].input.ki.wScan = l.get(i).input.ki.wScan; arr[i].input.ki.dwFlags = l.get(i).input.ki.dwFlags; arr[i].write(); }
            User32.INSTANCE.SendInput(new WinDef.DWORD(arr.length), arr, arr[0].size());
            HELD[s] = bits;
        } catch (Throwable t) { NetworkMod.LOG.warn("modo juego, teclas: {}", t.toString()); }
    }

    static WinUser.INPUT key(int sc, boolean up) {
        WinUser.INPUT in = new WinUser.INPUT();
        in.type = new WinDef.DWORD(WinUser.INPUT.INPUT_KEYBOARD);
        in.input.setType("ki");
        in.input.ki.wScan = new WinDef.WORD(sc);
        in.input.ki.dwFlags = new WinDef.DWORD(0x0008 | (up ? 0x0002 : 0) | (sc == 0x52 || sc == 0x4F || sc == 0x50 || sc == 0x51 || sc == 0x4B || sc == 0x4C || sc == 0x4D || sc == 0x47 ? 0 : 0));   // SCANCODE (| KEYUP)
        in.input.ki.time = new WinDef.DWORD(0);
        in.input.ki.dwExtraInfo = new BaseTSD.ULONG_PTR(0);
        return in;
    }

    /** All let go (the game ends, or the transmission). */
    static void release() { for (int s = 0; s < 3; s++) if (HELD[s] != 0) apply(new NetworkMod.TvPad(0, s + 2, 0)); }
}
