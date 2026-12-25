package com.arabybot.shiro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Signs in to a real application on a real server. Only ArabyBot is a stand-in, so nothing is sent. */
class WhatsAppCodeFilterTest {

    private static final String CODE_PAGE = "/code for sara whatsappCodePhone=•••• 4567";

    private StubArabyBot api;
    private Shop shop;
    private Browser browser;

    @BeforeEach
    void open() throws Exception {
        api = new StubArabyBot();
        shop = new Shop(api.port());
        browser = new Browser(shop);
    }

    @AfterEach
    void close() throws Exception {
        shop.close();
        api.close();
    }

    @Test
    void bringsThePersonBackToThePageTheyWanted() throws Exception {
        assertEquals("/login for null", browser.open("/orders"));
        assertEquals(CODE_PAGE, browser.signIn("sara"));
        assertEquals(List.of("201001234567"), api.sentTo);
        assertEquals(List.of("ar"), api.languages);
        assertEquals("/orders for sara", browser.press("/code", "code", StubArabyBot.RIGHT_CODE));
        assertEquals("/invoices for sara", browser.open("/invoices"));
        assertEquals("/home for sara", browser.open("/code"));
        assertEquals(1, api.sentTo.size());
    }

    @Test
    void keepsEveryPageClosedUntilTheCodeIsRight() throws Exception {
        browser.signIn("sara");
        assertEquals(CODE_PAGE, browser.open("/orders"));
        assertEquals(CODE_PAGE + " whatsappCodeFailure=invalid_code", browser.press("/code", "code", "000000"));
        assertEquals(CODE_PAGE, browser.press("/orders", "code", StubArabyBot.RIGHT_CODE));
        assertEquals(CODE_PAGE, browser.open("/strict"));
        assertEquals("/public for sara", browser.open("/public"));
        assertEquals(1, api.sentTo.size());
    }

    @Test
    void readsACodeTypedWithArabicDigits() throws Exception {
        browser.signIn("sara");
        assertEquals("/home for sara", browser.press("/code", "code", " ٤٨٢ ٩١٣ "));
    }

    @Test
    void sendsNothingAgainWhenThePageIsReloaded() throws Exception {
        browser.signIn("sara");
        browser.open("/code");
        browser.open("/code");
        assertEquals(1, api.sentTo.size());
    }

    @Test
    void closesTheCodeAfterThreeWrongTriesAndSendsAnotherWhenAsked() throws Exception {
        browser.signIn("sara");
        for (int i = 0; i < 3; i++) {
            browser.press("/code", "code", "000000");
        }
        assertEquals("/code for sara whatsappCodeFailure=too_many_attempts whatsappCodeRetryAfter=42",
                browser.press("/code", "code", StubArabyBot.RIGHT_CODE));
        assertEquals(1, api.sentTo.size());
        assertEquals(CODE_PAGE, browser.press("/code", "resend", "1"));
        assertEquals(2, api.sentTo.size());
        assertEquals("/home for sara", browser.press("/code", "code", StubArabyBot.RIGHT_CODE));
    }

    /** Somebody with an account of their own and a stolen password must not use their own code for the other account. */
    @Test
    void neverLetsACodeOfOneAccountOpenAnother() throws Exception {
        browser.signIn("omar");
        api.nextSendError = "wa_send_failed";
        assertEquals("/code for sara whatsappCodeFailure=wa_send_failed", browser.switchTo("sara"));
        assertEquals("/code for sara whatsappCodeFailure=expired",
                browser.press("/code", "code", StubArabyBot.RIGHT_CODE));
        assertEquals(CODE_PAGE, browser.open("/orders"));
        assertEquals(List.of("966501234567", "201001234567"), api.sentTo);
    }

    @Test
    void asksAgainWhenAConfirmedSessionChangesHands() throws Exception {
        browser.signIn("omar");
        browser.press("/code", "code", StubArabyBot.RIGHT_CODE);
        assertEquals("/orders for omar", browser.open("/orders"));
        assertEquals(CODE_PAGE, browser.switchTo("sara"));
        assertEquals(CODE_PAGE, browser.open("/orders"));
        assertEquals("/code for omar whatsappCodePhone=•••• 4567", browser.switchTo("omar"));
    }

    @Test
    void asksAgainAfterSigningOut() throws Exception {
        browser.signIn("sara");
        browser.press("/code", "code", StubArabyBot.RIGHT_CODE);
        browser.open("/logout");
        assertEquals("/login for null", browser.open("/orders"));
        assertEquals(CODE_PAGE, browser.signIn("sara"));
        assertEquals(2, api.sentTo.size());
    }

    @Test
    void sendsPeopleWhoHaveNotSignedInToTheLoginPage() throws Exception {
        assertEquals("/login for null", browser.open("/strict"));
        assertEquals("/login for null", browser.press("/code", "resend", "1"));
        assertTrue(api.sentTo.isEmpty());
    }

    @Test
    void sendsSomebodyWhoIsOnlyRememberedToTheLoginPage() throws Exception {
        browser.press("/login", "username", "sara", "password", "pw", "rememberMe", "true");
        browser.press("/code", "code", StubArabyBot.RIGHT_CODE);
        browser.restart();
        assertEquals("/public for sara", browser.open("/public"));
        assertEquals("/login for sara", browser.open("/strict"));
        assertEquals(1, api.sentTo.size());
    }

    @Test
    void asksAnAdministratorForTheirOwnCodeNotTheOtherPersons() throws Exception {
        browser.signIn("sara");
        assertEquals("/code for omar whatsappCodePhone=•••• 4567", browser.open("/step-into-omar"));
        assertEquals(List.of("201001234567"), api.sentTo);
        assertEquals("/home for omar", browser.press("/code", "code", StubArabyBot.RIGHT_CODE));
        assertEquals("/orders for omar", browser.open("/orders"));
        assertEquals(1, api.sentTo.size());
    }

    @Test
    void letsNobodyInWithoutANumber() throws Exception {
        assertEquals("/code for nobody whatsappCodeFailure=no_phone", browser.signIn("nobody"));
        assertEquals("/code for nobody whatsappCodeFailure=no_phone", browser.open("/orders"));
        assertTrue(api.sentTo.isEmpty());
    }

    @Test
    void letsNobodyInWhenArabyBotDoesNotAnswer() throws Exception {
        api.close();
        assertEquals("/code for sara whatsappCodeFailure=unreachable", browser.signIn("sara"));
        assertEquals("/code for sara whatsappCodeFailure=unreachable", browser.open("/orders"));
    }

    @Test
    void stopsAfterFiveCodesInOneSession() throws Exception {
        browser.signIn("sara");
        for (int i = 0; i < 4; i++) {
            assertEquals(CODE_PAGE, browser.press("/code", "resend", "1"));
        }
        assertEquals(CODE_PAGE + " whatsappCodeFailure=too_many_sends", browser.press("/code", "resend", "1"));
        assertEquals(5, api.sentTo.size());
        assertEquals("/home for sara", browser.press("/code", "code", StubArabyBot.RIGHT_CODE));
    }
}
