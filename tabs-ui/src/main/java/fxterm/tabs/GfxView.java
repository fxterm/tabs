package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.node.*;
import com.sun.prism.GraphicsPipeline;
import javafx.application.Platform;

/** `ctl gfx` and `ctl release` (PRP 000V): graphics memory, read, and freed without ending any process. Every terminal
 *  is a canvas backed by a texture from Prism's pool (512 MB unless prism.maxvram says otherwise); when the pool is full
 *  nothing draws and the window looks hung. Fixed operations only: nothing here runs what it is sent. */
final class GfxView {
    static final AtomicLong renderErrors = new AtomicLong();
    static volatile String lastRenderError;
    static volatile long lastRenderErrorAt;

    /** Called by DedupLog for every message, repeats included: a stack through Prism or Quantum is a render error. */
    static void sawLog(String block) {
        if (!block.contains("com.sun.prism.") && !block.contains("com.sun.javafx.tk.quantum.")) return;
        renderErrors.incrementAndGet();
        lastRenderError = block.lines().findFirst().orElse("").strip();
        lastRenderErrorAt = System.currentTimeMillis();
    }

    static void read(TabsApp app, ObjectNode out) {
        pool(out.putObject("pool"));
        var screens = out.putArray("screens");
        var total = 0L;
        for (var w : app.windows) for (var t : w.tabs) if (t.live()) total += screen(app, w, t, screens.addObject());
        out.put("screensMb", mb(total));
        var e = out.putObject("renderErrors").put("count", renderErrors.get());
        if (lastRenderError != null) e.put("last", lastRenderError).put("at", Instant.ofEpochMilli(lastRenderErrorAt).toString());
    }

    /** Runs on the control socket's thread: frees on the FX thread, collects, then waits for the renderer to hand the
     *  textures back before reading the pool again. */
    static ObjectNode release(TabsApp app) {
        var out = Control.JSON.createObjectNode().put("ok", true);
        pool(out.putObject("before"));
        out.put("limitRaisedMb", mb(raiseIfFull()));
        var done = new CompletableFuture<Integer>();
        Platform.runLater(() -> done.complete(dropCaches(app)));
        try {
            out.put("cachesDropped", done.get(15, TimeUnit.SECONDS));
        } catch (Exception e) {
            return out.put("ok", false).put("error", "the FX thread did not answer in 15 s: " + e);
        }
        System.gc();
        Platform.runLater(() -> app.windows.forEach(w -> w.stage.getScene().getRoot().requestLayout()));
        Bench.sleep(1500);
        pool(out.putObject("after"));
        return out;
    }

    /** The second, cached copy of each terminal goes; a hidden tab's goes when it is next shown. */
    static int dropCaches(TabsApp app) {
        var n = 0;
        for (var w : app.windows) for (var t : w.tabs) {
            if (!t.live()) continue;
            var c = t.widget.getTerminalPanel().getCanvas();
            if (c.isCache()) { c.setCache(false); n++; }
        }
        return n;
    }

    /** A full pool cannot be emptied from inside: JavaFX lets go of removed nodes (and their textures) only after a frame
     *  paints, and with the pool full no frame paints. So when it is 90% full the limit is raised by 256 MB, once per
     *  call, which lets the next frame paint and the old screens go. Prism's limit is a final field: reflection only. */
    static long raiseIfFull() {
        try {
            var p = GraphicsPipeline.getDefaultResourceFactory().getTextureResourcePool();
            if (p.used() < p.max() * 0.9) return 0;
            var f = com.sun.prism.impl.BaseResourcePool.class.getDeclaredField("maxSize");
            f.setAccessible(true);
            var more = 256L << 20;
            f.setLong(p, p.max() + more);
            return more;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            System.err.println("fxterm-tabs: graphics limit not raised: " + e);
            return 0;
        }
    }

    static long screen(TabsApp app, TabsWindow w, TerminalTab t, ObjectNode o) {
        var c = t.widget.getTerminalPanel().getCanvas();
        var px = (long) Math.ceil(c.getWidth() * w.stage.getOutputScaleX()) * (long) Math.ceil(c.getHeight() * w.stage.getOutputScaleY());
        var bytes = px * 4 * (c.isCache() ? 2 : 1);
        o.put("id", t.id).put("window", app.windows.indexOf(w)).put("title", t.shown()).put("shown", t == w.selected())
                .put("cached", c.isCache()).put("mb", mb(bytes));
        return bytes;
    }

    static void pool(ObjectNode o) {
        try {
            var p = GraphicsPipeline.getDefaultResourceFactory().getTextureResourcePool();
            o.put("usedMb", mb(p.used())).put("maxMb", mb(p.max())).put("targetMb", mb(p.target())).put("managedMb", mb(p.managed()));
        } catch (RuntimeException | LinkageError e) {
            o.put("error", "not readable here: " + e);
        }
    }

    static double mb(long bytes) {
        return Math.round(bytes / 104857.6) / 10.0;
    }
}
