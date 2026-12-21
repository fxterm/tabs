package fxterm.tabs;

import module java.base;

/** The project a transcript's tool calls worked in. Exit 0 passed, 1 failed. */
public class TranscriptGuessTest {

    static int failed;

    static void is(Object expected, Object got, String what) {
        var ok = Objects.equals(expected, got);
        if (!ok) failed++;
        System.out.println((ok ? "ok    " : "FAIL  ") + what + (ok ? "" : ": expected " + expected + ", got " + got));
    }

    static String call(Path f) {
        return "{\"type\":\"assistant\",\"content\":[{\"type\":\"tool_use\",\"input\":{\"file_path\":\"" + f.toString().replace("\\", "\\\\") + "\"}}]}";
    }

    public static void main(String[] a) throws IOException {
        var ws = Files.createTempDirectory("fxg").toRealPath().resolve("code");
        var app = Files.createDirectories(ws.resolve("org1/app/prp")).getParent();
        Files.writeString(app.resolve("prp/proj.json"), "{}");
        var other = Files.createDirectories(ws.resolve("org 2"));
        var lines = new ArrayList<String>();
        for (var i = 0; i < 4; i++) lines.add(call(app.resolve("src/A.java")));
        lines.add(call(other.resolve("b.txt")));
        for (var i = 0; i < 9; i++) lines.add("{\"type\":\"user\",\"content\":\"see " + other.toString().replace("\\", "\\\\") + "\"}");
        is(app, TranscriptGuess.most(lines.stream(), List.of(ws)), "the project of most tool calls, not of most mentions");
        is(null, TranscriptGuess.most(lines.stream().limit(2), List.of(ws)), "too little to say");
        var spread = new ArrayList<String>();
        for (var i = 0; i < 3; i++) for (var d : List.of("x", "y", "z")) spread.add(call(Files.createDirectories(ws.resolve(d)).resolve("f")));
        is(null, TranscriptGuess.most(spread.stream(), List.of(ws)), "worked all over: nothing offered");
        for (var i = 0; i < 8; i++) spread.add(call(other.resolve("c/d.txt")));
        is(other, TranscriptGuess.most(spread.stream(), List.of(ws)), "a folder with a space in its name, no proj.json");
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
