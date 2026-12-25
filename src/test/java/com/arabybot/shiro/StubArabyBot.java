package com.arabybot.shiro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Answers the way ArabyBot's API is documented to, so that no test sends a real message or needs a real key. */
final class StubArabyBot implements AutoCloseable {

    static final String PUBLIC_KEY = "ab_otp_test";
    static final String SECRET = "sk_otp_test";
    static final String RIGHT_CODE = "482913";

    private static final ObjectMapper JSON = new ObjectMapper();

    final List<String> sentTo = new CopyOnWriteArrayList<>();
    final List<String> languages = new CopyOnWriteArrayList<>();
    final List<String> refused = new CopyOnWriteArrayList<>();
    volatile String nextSendError;

    private final Map<String, Integer> tries = new ConcurrentHashMap<>();
    private final Map<String, String> phones = new ConcurrentHashMap<>();
    private final HttpServer server;

    StubArabyBot() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/wa_otp_api/send", exchange -> answer(exchange, true));
        server.createContext("/wa_otp_api/verify", exchange -> answer(exchange, false));
        server.start();
    }

    int port() {
        return server.getAddress().getPort();
    }

    private void answer(HttpExchange exchange, boolean send) throws IOException {
        byte[] body = exchange.getRequestBody().readAllBytes();
        String signature = "sha256=" + OtpClient.sign(body, SECRET);
        if (!PUBLIC_KEY.equals(exchange.getRequestHeaders().getFirst("X-Public-Key"))) {
            refuse(exchange, 401, "invalid_key");
        } else if (!signature.equals(exchange.getRequestHeaders().getFirst("X-Signature"))) {
            refuse(exchange, 401, "bad_signature");
        } else if (send) {
            send(exchange, JSON.readTree(body));
        } else {
            verify(exchange, JSON.readTree(body));
        }
    }

    private void send(HttpExchange exchange, JsonNode request) throws IOException {
        if (nextSendError != null) {
            String error = nextSendError;
            nextSendError = null;
            refuse(exchange, "cooldown".equals(error) ? 429 : 502, error);
            return;
        }
        String phone = request.path("phone").asText();
        String id = "request-" + (phones.size() + 1);
        phones.put(id, phone);
        sentTo.add(phone);
        languages.add(request.path("lang").asText());
        write(exchange, 200, "{\"success\":true,\"request_id\":\"" + id + "\",\"expires_in\":300}");
    }

    private void verify(HttpExchange exchange, JsonNode request) throws IOException {
        String id = request.path("request_id").asText();
        if (!phones.containsKey(id)) {
            refuse(exchange, 404, "not_found");
        } else if (tries.merge(id, 1, Integer::sum) > 3) {
            refuse(exchange, 429, "too_many_attempts");
        } else if (!RIGHT_CODE.equals(request.path("code").asText())) {
            refuse(exchange, 401, "invalid_code");
        } else {
            tries.put(id, 99);
            write(exchange, 200, "{\"success\":true,\"request_id\":\"" + id + "\",\"phone\":\"" + phones.get(id) + "\"}");
        }
    }

    private void refuse(HttpExchange exchange, int status, String error) throws IOException {
        refused.add(error);
        write(exchange, status, "{\"success\":false,\"error_code\":\"" + error + "\"" + (status == 429 ? ",\"retry_after\":42" : "") + ",\"message\":\"-\"}");
    }

    private static void write(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
