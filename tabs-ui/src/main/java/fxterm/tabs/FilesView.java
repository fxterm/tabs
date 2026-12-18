package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;

/** `ctl files id= [open=true|false] [refresh=true] [only=<folder>]`: the Files panel of a tab as {open, root, pinned, text, rows}; rows are the
 *  top level of the tree as {name, dir, note}. open= opens or closes the panel (what F5 does), refresh=true is its ↻ button, only=<folder> is
 *  "Show this folder only". Reads the tree as it is now, so after an action the rows fill in a moment later (the folders are read off the UI thread). */
final class FilesView {

    static void read(TerminalTab t, JsonNode r, ObjectNode out) {
        if (!t.live()) throw new IllegalArgumentException("tab " + t.id + " is not running");
        if (r.has("open") && r.path("open").asBoolean() != (t.files != null)) t.toggleFiles();
        var f = t.files;
        if (f != null && r.path("refresh").asBoolean(false)) { f.pinned = false; f.load(); }
        if (f != null && r.has("only")) { f.pinned = true; f.show(Path.of(r.path("only").asText())); }
        out.put("open", f != null);
        if (f == null) return;
        out.put("root", f.root == null ? null : f.root.toString()).put("pinned", f.pinned).put("text", f.where.getText());
        var rows = out.putArray("rows");
        if (f.tree.getRoot() == null) return;
        for (var k : f.tree.getRoot().getChildren())
            if (k instanceof FilesPane.Node n) rows.addObject().put("name", n.note != null ? "" : n.getValue().getFileName().toString()).put("dir", n.dir).put("note", n.note);
    }
}
