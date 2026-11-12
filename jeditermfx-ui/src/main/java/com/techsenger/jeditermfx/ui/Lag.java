package com.techsenger.jeditermfx.ui;

/** fxterm-tabs fork: typing lag, measured all the time in every panel (PRP 27). A key press starts the clock; `echo` is how long
 *  until the program's answer reached the screen buffer (the program's and the pty's share), `drawn` until the repaint after
 *  it finished on the FX thread (Tabs' share is the difference), `frame` is what each repaint cost the FX thread. The last
 *  256 samples of each are kept. */
public final class Lag {

    static final int N = 256;
    final long[][] ring = new long[3][N];
    final int[] count = new int[3];
    volatile long keyAt;
    volatile boolean waitEcho, waitDrawn;

    public static final int ECHO = 0, DRAWN = 1, FRAME = 2;

    public void key() {
        keyAt = System.nanoTime();
        waitEcho = true;
        waitDrawn = false;
    }

    public void echoed() {
        if (!waitEcho) return;
        waitEcho = false;
        var d = System.nanoTime() - keyAt;
        if (d < 3_000_000_000L) { add(ECHO, d); waitDrawn = true; }
    }

    public void drawn(long frameStart) {
        var now = System.nanoTime();
        add(FRAME, now - frameStart);
        if (waitDrawn) { waitDrawn = false; add(DRAWN, now - keyAt); }
    }

    synchronized void add(int which, long nanos) {
        ring[which][count[which]++ % N] = nanos;
    }

    /** The recent samples of one kind, in milliseconds, oldest first or not: sorted ascending. */
    public synchronized double[] ms(int which) {
        var n = Math.min(count[which], N);
        var out = new double[n];
        for (var i = 0; i < n; i++) out[i] = ring[which][i] / 1e6;
        java.util.Arrays.sort(out);
        return out;
    }
}
