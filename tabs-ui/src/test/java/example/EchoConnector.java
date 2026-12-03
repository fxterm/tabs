package example;

import module java.base;
import com.techsenger.jeditermfx.core.TtyConnector;

/** A stand-in for a remote shell: what is typed comes back, a line at a time, with a prompt. An embedding app plugs
 *  its own connector (a relay, an SSH channel) in the same place. */
public final class EchoConnector implements TtyConnector {

    final BlockingQueue<String> out = new LinkedBlockingQueue<>();
    volatile boolean connected = true;
    String pending = "";

    public EchoConnector() {
        out.add("connected to an example remote\r\n$ ");
    }

    @Override public int read(char[] buf, int offset, int length) throws IOException {
        try {
            if (pending.isEmpty()) pending = out.take();
        } catch (InterruptedException e) {
            return -1;
        }
        if (!connected) return -1;
        var n = Math.min(length, pending.length());
        pending.getChars(0, n, buf, offset);
        pending = pending.substring(n);
        return n;
    }

    @Override public void write(byte[] bytes) {
        write(new String(bytes, StandardCharsets.UTF_8));
    }

    @Override public void write(String s) {
        out.add(s.replace("\r", "\r\n$ "));
    }

    @Override public boolean isConnected() { return connected; }
    @Override public boolean ready() { return !pending.isEmpty() || !out.isEmpty(); }
    @Override public int waitFor() { return 0; }
    @Override public String getName() { return "example remote"; }

    @Override public void close() {
        connected = false;
        out.add("");
    }
}
