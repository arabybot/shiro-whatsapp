package com.arabybot.shiro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.arabybot.shiro.OtpClient.Answer;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OtpClientTest {

    @Test
    void readsASentCode() {
        Answer answer = OtpClient.read("{\"success\":true,\"request_id\":\"r-1\",\"expires_in\":120}");
        assertTrue(answer.ok());
        assertEquals("r-1", answer.requestId());
        assertEquals(120, answer.expiresIn());
    }

    @Test
    void readsARefusal() {
        Answer answer = OtpClient.read("{\"success\":false,\"error_code\":\"cooldown\",\"retry_after\":42}");
        assertFalse(answer.ok());
        assertEquals("cooldown", answer.error());
        assertEquals(42, answer.retryAfter());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<html>502</html>", "[]", "null", "{}"})
    void treatsAnythingElseAsNoAnswer(String body) {
        assertEquals(OtpClient.UNREACHABLE, OtpClient.read(body).error());
    }

    /** The known answer from RFC 4231, test case 2. */
    @Test
    void signsLikeTheStandardSays() {
        assertEquals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
                OtpClient.sign("what do ya want for nothing?".getBytes(StandardCharsets.UTF_8), "Jefe"));
    }
}
