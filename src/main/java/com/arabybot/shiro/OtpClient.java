package com.arabybot.shiro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * ArabyBot's one-time-code API: send a code, check a code.
 * The code is made, sent and compared there; this side never sees the right one.
 */
final class OtpClient {

    static final String DEFAULT_BASE_URL = "https://app.arabybot.com";

    /** No answer, or an answer that is not the API's. */
    static final String UNREACHABLE = "unreachable";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final String baseUrl;
    private final String publicKey;
    private final String secret;

    OtpClient(String baseUrl, String publicKey, String secret) {
        this.baseUrl = baseUrl;
        this.publicKey = publicKey;
        this.secret = secret;
    }

    Answer send(String phone, String language) {
        ObjectNode fields = JSON.createObjectNode().put("phone", phone);
        if (language != null && !language.isBlank()) {
            fields.put("lang", language);
        }
        return call("/wa_otp_api/send", fields);
    }

    Answer verify(String requestId, String code) {
        return call("/wa_otp_api/verify", JSON.createObjectNode().put("request_id", requestId).put("code", code));
    }

    private Answer call(String path, ObjectNode fields) {
        try {
            byte[] body = JSON.writeValueAsBytes(fields);
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(Duration.ofSeconds(20))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "arabybot-shiro/1.0.0")
                    .header("X-Public-Key", publicKey)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body));
            if (secret != null && !secret.isBlank()) {
                request.header("X-Signature", "sha256=" + sign(body, secret));
            }
            return read(http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).body());
        } catch (IOException e) {
            return Answer.failed(UNREACHABLE);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Answer.failed(UNREACHABLE);
        }
    }

    static Answer read(String body) {
        JsonNode json;
        try {
            json = JSON.readTree(body);
        } catch (IOException e) {
            return Answer.failed(UNREACHABLE);
        }
        if (json == null || !json.isObject()) {
            return Answer.failed(UNREACHABLE);
        }
        boolean ok = json.path("success").asBoolean(false);
        return new Answer(ok,
                ok ? "" : json.path("error_code").asText(UNREACHABLE),
                json.path("request_id").asText(""),
                json.path("phone").asText(""),
                json.path("expires_in").asInt(300),
                json.path("retry_after").asInt(0));
    }

    static String sign(byte[] body, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is missing from this Java", e);
        }
    }

    /** @param error the API's error_code, empty when the call worked */
    record Answer(boolean ok, String error, String requestId, String phone, int expiresIn, int retryAfter) {

        static Answer failed(String error) {
            return new Answer(false, error, "", "", 0, 0);
        }
    }
}
