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

        // PRP 001A: the PRP a tab names, and a new sub-file of it
        javafx.application.Platform.startup(() -> { });
        var proj = Files.createDirectories(home.resolve("bill/prp"));
        Files.writeString(proj.resolve("proj.json"), "{\"name\":\"billing\",\"alias3\":\"bil\"}");
        Files.writeString(proj.resolve("001A00-refunds.md"), "x");
        Files.writeString(proj.resolve("000200-other.md"), "x");
        Files.writeString(proj.resolve("001A09-a.md"), "a");
        var sub = Files.createDirectories(home.resolve("bill/app/src")).toString();
        var f = PrpLink.byTitle("billing-1A-refunds", sub, List.of());
        check(f != null && f.number().equals("001A"), "the ticket in the title names the PRP, from a folder below: " + f);
        check(PrpLink.byTitle("bil-2", sub, List.of()) != null, "by the alias too");
        check(PrpLink.byTitle("billing-9-none", sub, List.of()) == null, "no such PRP: nothing");
        check(PrpLink.byTitle("other-1A", sub, List.of()) == null, "another project's ticket: nothing");
        check(PrpLink.bySession(sub.replace("src", ""), "s9") == null, "a session that names no PRP: nothing, no guess");
        var folder = proj.getParent().toString();
        Files.writeString(proj.resolve("000201.status.jsonl"), "{\"at\":\"2026-01-01T00:00:00Z\",\"session\":\"s9\"}\n");
        Files.writeString(proj.resolve("001A01.status.jsonl"), "{\"at\":\"2026-02-01T00:00:00Z\",\"session\":\"s9\"}\n");
        check(PrpLink.bySession(folder, "s9").number().equals("001A"), "the PRP the session noted last");
        var made = PrpLink.create(f, "Test run: 2?.txt");
        check(made.getFileName().toString().equals("001A0A-Test_run_2.txt"), "slot 09 is followed by 0A: " + made.getFileName());
        made = PrpLink.create(f, "");
        check(made.getFileName().toString().equals("001A0B-note.md"), "an empty name is a note: " + made.getFileName());
        var yc = Files.createDirectories(home.resolve("lane/projects/y"));
        Files.createDirectories(home.resolve("lane/sessions"));
        Files.writeString(Files.createDirectories(home.resolve("fxterm/tabs")).resolve("claude-homes.json"), "{\"homes\":[\"" + home.resolve("lane").toString().replace('\\', '/') + "\"]}");
        Files.writeString(yc.resolve("s10.jsonl"), "{\"text\":\"@prp/000200-other.md\"}\n");
        check(PrpLink.bySession(folder, "s10") != null && PrpLink.bySession(folder, "s10").number().equals("0002"), "a transcript in another claude folder");

        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
