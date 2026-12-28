package com.akezhan.phone;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** One answer of a server. */
public final class Web {
    public final long status, whole, from;
    public final String kind;
    private final HttpURLConnection line;
    private final InputStream in;

    private Web(HttpURLConnection line, long asked) throws IOException {
        this.line = line;
        status = line.getResponseCode();
        final String k = line.getContentType(); kind = k == null ? "" : k;
        final String range = line.getHeaderField("Content-Range"); final long length = line.getContentLengthLong();
        // A server which knows no ranges begins at the beginning.
        from = status == 206 ? asked : 0;
        long all = -1;
        if (range != null && range.lastIndexOf('/') >= 0) try { all = Long.parseLong(range.substring(range.lastIndexOf('/') + 1).trim()); } catch (NumberFormatException e) { /* a star: nobody knows */ }
        whole = all >= 0 ? all : status < 300 && length >= 0 ? from + length : -1;
        in = status < 300 ? line.getInputStream() : null;
    }

    public static Web open(String address, long from, String agent) {
        String url = address;
        try {
            for (int i = 0; i < 8; i++) {
                final HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(20_000); c.setReadTimeout(30_000);
                c.setInstanceFollowRedirects(false);
                if (!agent.isEmpty()) c.setRequestProperty("User-Agent", agent);
                // The places in the file have to be those of the file and not of something packed.
                c.setRequestProperty("Accept-Encoding", "identity");
                c.setRequestProperty("Range", "bytes=" + from + "-");
                final int s = c.getResponseCode();
                if (s == 301 || s == 302 || s == 303 || s == 307 || s == 308) {
                    final String to = c.getHeaderField("Location"); c.disconnect();
                    if (to == null) throw new IOException("HTTP " + s + " without a place");
                    final URL next = new URL(new URL(url), to);
                    if (!next.getProtocol().startsWith("http")) throw new IOException("a redirect to " + next.getProtocol());
                    url = next.toString(); continue;
                }
                return new Web(c, from);
            }
            throw new IOException("too many redirects");
        } catch (IOException e) { throw Sounds.fail(e.getClass().getSimpleName() + ": " + e.getMessage()); }
    }

    /** -1 at the end. */
    public long read(byte[] into) { try { return in == null ? -1 : in.read(into); } catch (IOException e) { throw Sounds.fail(e.getClass().getSimpleName() + ": " + e.getMessage()); } }
    public void close() { try { line.disconnect(); } catch (RuntimeException e) { /* somebody else has closed it */ } }
}
