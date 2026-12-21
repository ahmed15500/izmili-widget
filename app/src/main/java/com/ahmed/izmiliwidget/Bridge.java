package com.ahmed.izmiliwidget;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ChatGPT bridge. ChatGPT creates/edits widget SPECS only; the app engine
 * validates, renders and updates. Two transports:
 *  1) Local HTTP receiver on the phone (same Wi-Fi / adb forward), token auth.
 *  2) Hub polling: app pulls queued specs from the Cloudflare hub (hub/worker.js)
 *     that ChatGPT talks to via MCP. Specs only — never personal/ERP data.
 * Destructive actions are rejected: no delete endpoint, buttons are approved-only.
 */
public final class Bridge {
    private Bridge() {}
    public static final int PORT = 8765;
    private static ServerSocket server;
    private static Thread thread;

    public static synchronized boolean startLocal(Context ctx) {
        if (server != null && !server.isClosed()) return true;
        try {
            server = new ServerSocket(PORT);
            thread = new Thread(() -> {
                while (server != null && !server.isClosed()) {
                    try (Socket s = server.accept()) { handle(ctx, s); }
                    catch (Exception ignored) {}
                }
            }, "bridge-local");
            thread.setDaemon(true);
            thread.start();
            return true;
        } catch (Exception e) { return false; }
    }
    public static synchronized void stopLocal() {
        try { if (server != null) server.close(); } catch (Exception ignored) {}
        server = null;
    }
    public static boolean localRunning() { return server != null && !server.isClosed(); }

    private static void handle(Context ctx, Socket s) throws Exception {
        BufferedReader r = new BufferedReader(
                new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        String line = r.readLine();
        if (line == null) return;
        String[] parts = line.split(" ");
        String method = parts[0], path = parts.length > 1 ? parts[1] : "/";
        int len = 0; String auth = "";
        String h;
        while ((h = r.readLine()) != null && !h.isEmpty()) {
            String low = h.toLowerCase();
            if (low.startsWith("content-length:")) len = Integer.parseInt(h.substring(15).trim());
            if (low.startsWith("authorization:")) auth = h.substring(14).trim();
        }
        char[] buf = new char[Math.max(0, len)];
        int read = 0;
        while (read < len) { int n = r.read(buf, read, len - read); if (n < 0) break; read += n; }
        String body = new String(buf, 0, read);

        int code = 200; String out;
        if (!auth.equals("Bearer " + Store.bridgeToken(ctx))) {
            code = 401; out = "{\"ok\":false,\"error\":\"bad token\"}";
        } else if ("POST".equals(method) && path.startsWith("/widget")) {
            try {
                Spec spec = Spec.parse(body);
                if (spec.sourceLabel.isEmpty()) spec.sourceLabel = "من شات";
                Store.upsert(ctx, spec);
                WidgetProvider.refreshAll(ctx);
                out = "{\"ok\":true,\"id\":" + Json.write(spec.id)
                        + ",\"title\":" + Json.write(spec.title) + "}";
            } catch (Exception e) {
                code = 400;
                out = "{\"ok\":false,\"error\":" + Json.write(String.valueOf(e.getMessage())) + "}";
            }
        } else if ("GET".equals(method) && path.startsWith("/widgets")) {
            List<Object> titles = new ArrayList<>();
            for (Spec sp : Store.all(ctx)) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", sp.id); m.put("title", sp.title); m.put("template", sp.template);
                titles.add(m);
            }
            out = "{\"ok\":true,\"widgets\":" + Json.write(titles) + "}";
        } else {
            code = 404; out = "{\"ok\":false,\"error\":\"not found\"}";
        }
        byte[] bytes = out.getBytes(StandardCharsets.UTF_8);
        OutputStream os = s.getOutputStream();
        os.write(("HTTP/1.1 " + code + " OK\r\nContent-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + bytes.length + "\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        os.write(bytes); os.flush();
    }

    /** Pull queued specs from the hub (if configured). Returns count applied. */
    public static int pollHub(Context ctx) {
        String hub = Store.hubUrl(ctx);
        if (hub.isEmpty()) return 0;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(
                    hub.replaceAll("/+$", "") + "/api/queue").openConnection();
            c.setConnectTimeout(10000); c.setReadTimeout(10000);
            c.setRequestProperty("Authorization", "Bearer " + Store.bridgeToken(ctx));
            if (c.getResponseCode() != 200) return 0;
            StringBuilder b = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line; while ((line = r.readLine()) != null) b.append(line);
            }
            int applied = 0;
            for (Object o : Json.arr(Json.obj(Json.parse(b.toString())).get("specs"))) {
                try {
                    Spec spec = Spec.fromMap(Json.obj(o));
                    if (spec.sourceLabel.isEmpty()) spec.sourceLabel = "من شات";
                    Store.upsert(ctx, spec);
                    Store.setLastReceived(ctx, spec.title);
                    applied++;
                } catch (Exception ignored) {} // invalid spec from hub: skip, never crash
            }
            if (applied > 0) WidgetProvider.refreshAll(ctx);
            return applied;
        } catch (Exception e) { return 0; }
    }

    /**
     * Wizard test: 200 = linked (secret matches), 401 = hub reachable but
     * secret not set/replaced yet, -1 = hub unreachable.
     * Note: a 200 also drains the queue, applying any waiting specs.
     */
    public static int testHub(Context ctx) {
        String hub = Store.hubUrl(ctx);
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(
                    hub.replaceAll("/+$", "") + "/api/queue").openConnection();
            c.setConnectTimeout(10000); c.setReadTimeout(10000);
            c.setRequestProperty("Authorization", "Bearer " + Store.bridgeToken(ctx));
            int code = c.getResponseCode();
            if (code == 200) {
                // apply anything queued so the test never eats a widget
                StringBuilder b = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(
                        c.getInputStream(), StandardCharsets.UTF_8))) {
                    String line; while ((line = r.readLine()) != null) b.append(line);
                }
                for (Object o : Json.arr(Json.obj(Json.parse(b.toString())).get("specs"))) {
                    try {
                        Spec spec = Spec.fromMap(Json.obj(o));
                        if (spec.sourceLabel.isEmpty()) spec.sourceLabel = "من شات";
                        Store.upsert(ctx, spec);
                        Store.setLastReceived(ctx, spec.title);
                    } catch (Exception ignored) {}
                }
                WidgetProvider.refreshAll(ctx);
            }
            c.disconnect();
            return code;
        } catch (Exception e) { return -1; }
    }
}
