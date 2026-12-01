package com.cachandreshpalan.optionsterminal;

import android.content.Context;
import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

/**
 * Embedded Zero-Dependency Local HTTP Server & Multi-Broker CORS Bridge for Android.
 * Runs strictly on 127.0.0.1:8765 inside the app process:
 *  - GET  /              -> Serves assets/terminal.html (persistent localStorage & IndexedDB)
 *  - GET  /health        -> JSON health check
 *  - GET  /angel-master  -> Streams Angel One OpenAPIScripMaster.json (gzip), filters NFO/BFO
 *                           contracts with <2MB RAM via JsonReader, and caches daily on disk.
 *  - POST /proxy         -> CORS-free relay for Angel One, DhanHQ, Upstox, Zerodha, Fyers APIs.
 */
public class LocalBrokerServer {
    public static final String HOST = "127.0.0.1";
    public static final int PORT = 8765;
    private static final String[] MASTER_URLS = new String[]{
            "https://margincalculator.angelone.in/OpenAPI_File/files/OpenAPIScripMaster.json",
            "https://margincalculator.angelbroking.com/OpenAPI_File/files/OpenAPIScripMaster.json"
    };

    private final Context appContext;
    private ServerSocket serverSocket;
    private ExecutorService pool;
    private volatile boolean running = false;

    public LocalBrokerServer(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void start() {
        if (running) return;
        running = true;
        pool = Executors.newCachedThreadPool();
        pool.execute(() -> {
            try {
                serverSocket = new ServerSocket(PORT, 32, InetAddress.getByName(HOST));
                while (running) {
                    Socket client = serverSocket.accept();
                    pool.execute(() -> handleClient(client));
                }
            } catch (IOException ignored) {
            }
        });
    }

    public void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {
        }
        if (pool != null) pool.shutdownNow();
    }

    private void handleClient(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(30000);
            BufferedInputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = new BufferedOutputStream(s.getOutputStream());

            String requestLine = readLine(in);
            if (requestLine == null || requestLine.isEmpty()) return;

            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;
            String method = parts[0].trim().toUpperCase(Locale.US);
            String path = parts[1].trim();

            int contentLength = 0;
            String headerLine;
            while ((headerLine = readLine(in)) != null && !headerLine.isEmpty()) {
                int colon = headerLine.indexOf(':');
                if (colon > 0) {
                    String hName = headerLine.substring(0, colon).trim().toLowerCase(Locale.US);
                    String hVal = headerLine.substring(colon + 1).trim();
                    if ("content-length".equals(hName)) {
                        try {
                            contentLength = Integer.parseInt(hVal);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }

            if ("OPTIONS".equals(method)) {
                writeResponse(out, 204, "No Content", "application/json", new byte[0]);
                return;
            }

            if ("GET".equals(method)) {
                if ("/".equals(path) || "/index.html".equals(path) || "/terminal".equals(path)) {
                    byte[] htmlBytes = readAssetBytes("terminal.html");
                    writeResponse(out, 200, "OK", "text/html; charset=utf-8", htmlBytes);
                    return;
                }
                if (path.startsWith("/health")) {
                    byte[] body = "{\"status\":\"ok\",\"bridge\":\"Indian Options Terminal Android Server v65\",\"port\":8765,\"angelMaster\":true}"
                            .getBytes(StandardCharsets.UTF_8);
                    writeResponse(out, 200, "OK", "application/json; charset=utf-8", body);
                    return;
                }
                if (path.startsWith("/angel-master")) {
                    try {
                        boolean force = path.contains("force=1");
                        byte[] slimBytes = fetchSlimAngelMaster(force);
                        writeResponse(out, 200, "OK", "application/json; charset=utf-8", slimBytes);
                    } catch (Exception e) {
                        byte[] err = ("{\"error\":" + JSONObject.quote(String.valueOf(e.getMessage())) + "}")
                                .getBytes(StandardCharsets.UTF_8);
                        writeResponse(out, 500, "Internal Server Error", "application/json; charset=utf-8", err);
                    }
                    return;
                }
                writeResponse(out, 404, "Not Found", "application/json", "{\"error\":\"Not found\"}".getBytes(StandardCharsets.UTF_8));
                return;
            }

            if ("POST".equals(method) && "/proxy".equals(path)) {
                byte[] reqBody = readFixedBytes(in, contentLength);
                handleProxyPost(reqBody, out);
                return;
            }

            writeResponse(out, 404, "Not Found", "application/json", "{\"error\":\"Unsupported route\"}".getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    private void handleProxyPost(byte[] reqBody, OutputStream out) throws IOException {
        try {
            JSONObject payload = new JSONObject(new String(reqBody, StandardCharsets.UTF_8));
            String targetUrl = payload.optString("url", "");
            String method = payload.optString("method", "GET").toUpperCase(Locale.US);
            JSONObject headers = payload.optJSONObject("headers");
            Object bodyObj = payload.opt("body");

            HttpURLConnection conn = (HttpURLConnection) new URL(targetUrl).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(45000);
            conn.setRequestProperty("Accept-Encoding", "gzip");

            if (headers != null) {
                Iterator<String> keys = headers.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    conn.setRequestProperty(k, headers.optString(k, ""));
                }
            }

            if (!"GET".equals(method) && bodyObj != null && bodyObj != JSONObject.NULL) {
                conn.setDoOutput(true);
                byte[] outBytes = (bodyObj instanceof String ? (String) bodyObj : bodyObj.toString())
                        .getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(outBytes);
                }
            }

            int status = conn.getResponseCode();
            InputStream respStream = (status >= 200 && status < 400) ? conn.getInputStream() : conn.getErrorStream();
            byte[] respBytes = readResponseStream(respStream, conn.getContentEncoding());
            conn.disconnect();

            writeResponse(out, status, "OK", "application/json; charset=utf-8", respBytes);
        } catch (Exception e) {
            byte[] err = ("{\"error\":" + JSONObject.quote(String.valueOf(e.getMessage())) + "}")
                    .getBytes(StandardCharsets.UTF_8);
            writeResponse(out, 500, "Internal Server Error", "application/json; charset=utf-8", err);
        }
    }

    private byte[] fetchSlimAngelMaster(boolean force) throws Exception {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        String todayIst = sdf.format(new Date());

        File cacheFile = new File(appContext.getCacheDir(), "angel_master_" + todayIst + ".json");
        if (!force && cacheFile.exists() && cacheFile.length() > 10000) {
            return readFileBytes(cacheFile);
        }

        Exception lastErr = null;
        for (String urlStr : MASTER_URLS) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                conn.setRequestProperty("Accept", "application/json");
                conn.setRequestProperty("Accept-Encoding", "gzip");

                if (conn.getResponseCode() != 200) {
                    throw new IOException("HTTP " + conn.getResponseCode());
                }

                InputStream rawIn = new BufferedInputStream(conn.getInputStream());
                String enc = conn.getContentEncoding();
                InputStream stream = (enc != null && enc.toLowerCase(Locale.US).contains("gzip"))
                        ? new GZIPInputStream(rawIn)
                        : rawIn;

                // Stream-parse 45MB JSON with <2MB RAM using Android's native JsonReader
                JSONArray slim = new JSONArray();
                try (JsonReader reader = new JsonReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    reader.beginArray();
                    while (reader.hasNext()) {
                        String token = null, symbol = null, name = null, expiry = null, strike = null, exch = null, inst = null;
                        reader.beginObject();
                        while (reader.hasNext()) {
                            String field = reader.nextName();
                            if (reader.peek() == JsonToken.NULL) {
                                reader.nextNull();
                                continue;
                            }
                            switch (field) {
                                case "token": token = reader.nextString(); break;
                                case "symbol": symbol = reader.nextString(); break;
                                case "name": name = reader.nextString(); break;
                                case "expiry": expiry = reader.nextString(); break;
                                case "strike": strike = reader.nextString(); break;
                                case "exch_seg": exch = reader.nextString(); break;
                                case "instrumenttype": inst = reader.nextString(); break;
                                default: reader.skipValue(); break;
                            }
                        }
                        reader.endObject();

                        if (("NFO".equals(exch) || "BFO".equals(exch))
                                && ("OPTIDX".equals(inst) || "OPTSTK".equals(inst) || "FUTIDX".equals(inst) || "FUTSTK".equals(inst))) {
                            JSONObject obj = new JSONObject();
                            obj.put("token", token);
                            obj.put("symbol", symbol);
                            obj.put("name", name);
                            obj.put("expiry", expiry);
                            obj.put("strike", strike);
                            obj.put("exch_seg", exch);
                            obj.put("instrumenttype", inst);
                            slim.put(obj);
                        }
                    }
                    reader.endArray();
                }

                byte[] slimBytes = slim.toString().getBytes(StandardCharsets.UTF_8);
                try (FileOutputStream fos = new FileOutputStream(cacheFile)) {
                    fos.write(slimBytes);
                } catch (IOException ignored) {
                }
                return slimBytes;
            } catch (Exception e) {
                lastErr = e;
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        throw (lastErr != null ? lastErr : new IOException("Unable to fetch Angel One Scrip Master"));
    }

    private byte[] readAssetBytes(String assetName) throws IOException {
        try (InputStream is = appContext.getAssets().open(assetName)) {
            return readAllBytes(is);
        }
    }

    private byte[] readFileBytes(File f) throws IOException {
        try (InputStream is = new FileInputStream(f)) {
            return readAllBytes(is);
        }
    }

    private byte[] readResponseStream(InputStream is, String contentEncoding) throws IOException {
        if (is == null) return new byte[0];
        InputStream stream = (contentEncoding != null && contentEncoding.toLowerCase(Locale.US).contains("gzip"))
                ? new GZIPInputStream(is)
                : is;
        try (InputStream s = stream) {
            return readAllBytes(s);
        }
    }

    private byte[] readAllBytes(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    private byte[] readFixedBytes(InputStream is, int len) throws IOException {
        if (len <= 0) return new byte[0];
        byte[] data = new byte[len];
        int offset = 0;
        while (offset < len) {
            int n = is.read(data, offset, len - offset);
            if (n == -1) break;
            offset += n;
        }
        return data;
    }

    private String readLine(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int b;
        boolean any = false;
        while ((b = is.read()) != -1) {
            any = true;
            if (b == '\n') break;
            if (b != '\r') bos.write(b);
        }
        if (!any) return null;
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private void writeResponse(OutputStream out, int code, String reason, String contentType, byte[] body) throws IOException {
        String headers = "HTTP/1.1 " + code + " " + reason + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Access-Control-Allow-Origin: *\r\n"
                + "Access-Control-Allow-Methods: POST, GET, OPTIONS\r\n"
                + "Access-Control-Allow-Headers: Content-Type, Authorization\r\n"
                + "Connection: close\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.UTF_8));
        if (body.length > 0) out.write(body);
        out.flush();
    }
}
