package fxterm.tabs;

import module java.base;

/** The connecting lines of a tree, for one row of a list, as SVG path data. A row's depth is 0 for a group's label (and
 *  for what is under no label), 1 for what is under a group, 2 for what is under a sub-group, and -1 for a row that is
 *  folded away. Column k (from 1) is the line that joins the rows of depth k. */
final class TreeLines {

    /** `x0` is under the arrow of a group's label, `step` the indent of a level, `height` the row's, `mid` where the
     *  elbow turns towards the row, and `stem` (0 for none) where a label's own line to its rows starts, under its arrow. */
    static String path(IntUnaryOperator depth, int row, int count, double x0, double step, double height, double mid, double stem) {
        var d = depth.applyAsInt(row);
        if (d < 0) return "";
        var s = new StringBuilder();
        // a little over the row, so that no gap shows between two rows
        var bottom = Math.ceil(height) + 1;
        for (var k = 1; k <= d; k++) {
            var x = x(x0, step, k - 1);
            var more = follows(depth, row, count, k);
            if (k < d) {
                if (more) s.append("M").append(x).append(" 0V").append(bottom);
            } else s.append("M").append(x).append(" 0V").append(more ? bottom : mid)
                    .append("M").append(x).append(' ').append(mid).append('H').append(x + step - 4);
        }
        if (stem > 0 && follows(depth, row, count, d + 1)) s.append("M").append(x(x0, step, d)).append(' ').append(stem).append('V').append(bottom);
        return s.toString();
    }

    private static double x(double x0, double step, int column) {
        return Math.floor(x0 + column * step) + 0.5;
    }

    /** True when a later row of depth k belongs to the same parent. */
    private static boolean follows(IntUnaryOperator depth, int row, int count, int k) {
        for (var i = row + 1; i < count; i++) {
            var d = depth.applyAsInt(i);
            if (d == k) return true;
            if (d >= 0 && d < k) return false;
        }
        return false;
    }

    private TreeLines() { }
}
