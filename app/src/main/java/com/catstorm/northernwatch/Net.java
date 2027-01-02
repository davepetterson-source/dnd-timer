package com.catstorm.northernwatch;

import java.io.*;
import java.net.*;
import java.util.*;

/** Downloads, never asking the same address twice within 3 minutes (AuroraWatch's rule). */
final class Net {
    private static final Map<String, String> body = new HashMap<>();
    private static final Map<String, Long> when = new HashMap<>();
    private static final List<String> HOSTS = Arrays.asList(
            "aurorawatch-api.lancs.ac.uk", "services.swpc.noaa.gov", "api.open-meteo.com");

    static synchronized String cached(String url) {
        Long t = when.get(url);
        return t != null && System.currentTimeMillis() - t < 180_000 ? body.get(url) : null;
    }

    static String get(String url) throws IOException {
        String c = cached(url);
        if (c != null) return c;
        URL u = new URL(url);
        if (!u.getProtocol().equals("https") || !HOSTS.contains(u.getHost())) throw new IOException("blocked");
        HttpURLConnection h = (HttpURLConnection) u.openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(20000);
        h.setRequestProperty("User-Agent", "NorthernWatch (personal Android app)");
        try {
            if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] b = new byte[16384];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            }
            String s = out.toString("UTF-8");
            synchronized (Net.class) { body.put(url, s); when.put(url, System.currentTimeMillis()); }
            return s;
        } finally {
            h.disconnect();
        }
    }
}
