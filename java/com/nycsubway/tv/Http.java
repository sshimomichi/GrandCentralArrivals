package com.nycsubway.tv;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Shared GET. Gzip is negotiated by the platform; a fully read response leaves its socket pooled for reuse. */
final class Http {
    private Http() { }

    static byte[] get(String url, String userAgent) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        boolean reusable = false;
        try {
            c.setConnectTimeout(12000);
            c.setReadTimeout(12000);
            c.setRequestProperty("User-Agent", userAgent);
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code + " from " + c.getURL().getHost());
            ByteArrayOutputStream out = new ByteArrayOutputStream(256 * 1024);
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[16 * 1024];
                for (int n; (n = in.read(buf)) != -1; ) out.write(buf, 0, n);
            }
            reusable = true;
            return out.toByteArray();
        } finally {
            // Only drop the socket if the exchange failed part-way.
            if (!reusable) c.disconnect();
        }
    }
}
