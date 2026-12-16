package app.tether;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Talks to the Tether relay. Call these from a background thread. */
final class RelayClient {
    static final class Frame {
        final int status;
        final byte[] jpeg;
        final String etag;

        Frame(int status, byte[] jpeg, String etag) {
            this.status = status;
            this.jpeg = jpeg;
            this.etag = etag;
        }
    }

    private final String base;
    private final String token;

    RelayClient(String relayUrl, String token) {
        this.base = trimSlash(relayUrl.trim());
        this.token = token;
    }

    static String trimSlash(String url) {
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return url;
    }

    /**
     * Fetches the current screen. Pass the etag of the frame already on screen, or null.
     * A 304 reply means it hasn't changed, so there are no bytes to download.
     */
    Frame fetchFrame(String haveEtag) throws IOException {
        HttpURLConnection conn = open("/frame");
        if (haveEtag != null) conn.setRequestProperty("If-None-Match", haveEtag);
        try {
            int code = conn.getResponseCode();
            String etag = conn.getHeaderField("ETag");
            if (code != 200) return new Frame(code, null, etag);
            try (InputStream in = conn.getInputStream()) {
                return new Frame(code, readAll(in), etag);
            }
        } finally {
            conn.disconnect();
        }
    }

    int send(String json) throws IOException {
        HttpURLConnection conn = open("/command");
        try {
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setFixedLengthStreamingMode(body.length);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(body);
            }
            return conn.getResponseCode();
        } finally {
            conn.disconnect();
        }
    }

    private HttpURLConnection open(String path) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(base + path).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        conn.setUseCaches(false);
        conn.setRequestProperty("x-token", token);
        return conn;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(64 * 1024);
        byte[] chunk = new byte[16 * 1024];
        int n;
        while ((n = in.read(chunk)) != -1) buf.write(chunk, 0, n);
        return buf.toByteArray();
    }
}
