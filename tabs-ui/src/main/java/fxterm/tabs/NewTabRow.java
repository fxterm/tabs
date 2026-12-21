package fxterm.tabs;

/** One line of the new-tab popup: a folder, and where the popup knows it from (this tab, default, open, recent,
 *  project, typed). `isDefault`: Enter on it opens the default folder, as F2 does. */
record NewTabRow(String path, String source, boolean isDefault) {

    /** The folder's own name; the whole path for a drive root. */
    String name() {
        var n = java.nio.file.Path.of(path).getFileName();
        return n == null ? path : n.toString();
    }
}
