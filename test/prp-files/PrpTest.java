package fxterm.tabs;

import module java.base;

/** PRP files under both namings: the folder is found, the session's PRP is picked, a reply gets the next slot.
 *  Own user.home, no window. Exit 0 passed, 1 a check failed. */
public class PrpTest {

    static int failed = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed++;
    }

    public static void main(String[] a) throws Exception {
        var home = Files.createTempDirectory("fxp");
        System.setProperty("user.home", home.toString());
        var prp = Files.createDirectories(home.resolve("new/prp"));
        Files.writeString(prp.resolve("000100-first.md"), "---\nprp_status: in_progress\n---\n");
        Files.writeString(prp.resolve("000200-done.md"), "---\nprp_status: closed\n---\n");
        Files.writeString(prp.resolve("000103-notes.md"), "n");
        var cwd = prp.getParent().toString();
        check(prp.equals(Quote.prpDir(cwd)), "a folder with new names is a prp folder: " + Quote.prpDir(cwd));
        check("0001".equals(Quote.prpOf(prp, null)), "the open PRP, not the closed one: " + Quote.prpOf(prp, null));
        var projects = Files.createDirectories(home.resolve(".claude/projects/x"));
        Files.writeString(projects.resolve("s1.jsonl"), "{\"text\":\"@prp\\\\000200-done.md\"}\n");
        check("0002".equals(Quote.prpOf(prp, "s1")), "the PRP the transcript names: " + Quote.prpOf(prp, "s1"));
        var reply = Quote.replyFile(cwd, null).getFileName().toString();
        check(reply.equals("000104-reply.md"), "a reply takes the next slot: " + reply);

        var old = Files.createDirectories(home.resolve("old/prp"));
        Files.writeString(old.resolve("07-prp-x.md"), "x");
        reply = Quote.replyFile(old.getParent().toString(), null).getFileName().toString();
        check(reply.equals("07-prp.01.reply.md"), "the old naming still works: " + reply);

        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
