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

    /** Runs on the control socket's thread: room for the next frame, a GC, then a moment for the renderer to paint and
     *  hand the old screens back before the pool is read again. */
    static ObjectNode release(TabsApp app) {
        var out = Control.JSON.createObjectNode().put("ok", true);
        pool(out.putObject("before"));
        out.put("limitRaisedMb", mb(raiseIfFull()));
        System.gc();
        Platform.runLater(() -> app.windows.forEach(w -> w.stage.getScene().getRoot().requestLayout()));
        Bench.sleep(1500);
        pool(out.putObject("after"));
        return out;
    }

    /** A full pool cannot be emptied from inside: JavaFX lets go of removed nodes (and their textures) only after a frame
     *  paints, and with the pool full no frame paints. So while frames fail (render errors in the last 10 s), or at 90%,
     *  the limit is raised by 256 MB, once per call, which lets the next frame paint and the old screens go. A frame
     *  fails before 90% when one screen no longer fits in what is left. Prism's limit is a final field: reflection only. */
    static long raiseIfFull() {
        try {
            var p = GraphicsPipeline.getDefaultResourceFactory().getTextureResourcePool();
            var failing = System.currentTimeMillis() - lastRenderErrorAt < 10_000;
            if (!failing && p.used() < p.max() * 0.9) return 0;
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
        var bytes = px * 4;
        o.put("id", t.id).put("window", app.windows.indexOf(w)).put("title", t.shown()).put("shown", t == w.selected())
                .put("mb", mb(bytes));
        return bytes;
    }

    /** The footer's chip beside the RAM ones: the pool in use of its limit. Grey, amber from 60%, red from 85% or while
     *  render errors come (a window that stopped drawing). Hidden where the pool cannot be read. */
    static void chip(javafx.scene.control.Label gpu, javafx.scene.shape.Circle dot) {
        try {
            var p = GraphicsPipeline.getDefaultResourceFactory().getTextureResourcePool();
            var share = (double) p.used() / p.max();
            var failing = System.currentTimeMillis() - lastRenderErrorAt < 10_000;
            var colour = failing || share >= 0.85 ? "#e5534b" : share >= 0.6 ? "#d4aa3a" : "#8b949e";
            gpu.setText("GPU " + Math.round(p.used() / 1048576.0) + " / " + Math.round(p.max() / 1048576.0) + " MB");
            gpu.setStyle(Footer.chip(colour));
            dot.setFill(javafx.scene.paint.Color.web(colour));
            gpu.getTooltip().setText("Graphics memory: what the screens use of JavaFX's limit. When it is full the window stops drawing;"
                    + " `fxterm-tabs ctl gfx` shows who holds what, `ctl release` gives it room."
                    + (renderErrors.get() > 0 ? "\nRender errors since start: " + renderErrors.get() + ", last: " + lastRenderError : ""));
            gpu.setVisible(true);
            gpu.setManaged(true);
        } catch (RuntimeException | LinkageError e) {
            gpu.setVisible(false);
            gpu.setManaged(false);
        }
    }

    /** The pool in use, for the RAM watch to notice a change; 0 where it cannot be read. */
    static long used() {
        try {
            return GraphicsPipeline.getDefaultResourceFactory().getTextureResourcePool().used();
        } catch (RuntimeException | LinkageError e) {
            return 0;
        }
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
