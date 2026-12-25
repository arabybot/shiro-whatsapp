package com.arabybot.shiro;

import com.arabybot.shiro.OtpClient.Answer;
import org.apache.shiro.session.Session;

/**
 * The code that is on its way to somebody who is signing in. It lives in the session on the server: the browser is
 * never told the request id. It belongs to one account, so a code sent to one person can never let in another who signs
 * in through the same session.
 *
 * <p>Everything is kept as text and numbers, so that any store of sessions can hold it.
 */
final class PendingCode {

    /** Codes one session may ask for. ArabyBot has its own limits per number and per app on top. */
    static final int MAX_SENDS = 5;

    static final String TOO_MANY_SENDS = "too_many_sends";
    static final String NO_PHONE = "no_phone";

    private static final String PREFIX = "com.arabybot.shiro.";
    private static final String ACCOUNT = PREFIX + "account";
    private static final String REQUEST = PREFIX + "request";
    private static final String PHONE = PREFIX + "phone";
    private static final String UNTIL = PREFIX + "until";
    private static final String SENDS = PREFIX + "sends";
    private static final String CONFIRMED = PREFIX + "confirmed";

    private final Session session;
    private final String account;

    PendingCode(Session session, String account) {
        this.session = session;
        this.account = account;
        if (!account.equals(session.getAttribute(ACCOUNT))) {
            forget();
            session.removeAttribute(CONFIRMED);
            session.setAttribute(ACCOUNT, account);
        }
    }

    /** Asks without opening a session or changing one. */
    static boolean isConfirmed(Session session, String account) {
        return session != null
                && account.equals(session.getAttribute(ACCOUNT))
                && Boolean.TRUE.equals(session.getAttribute(CONFIRMED));
    }

    String phone() {
        return (String) session.getAttribute(PHONE);
    }

    boolean isWaiting() {
        Object until = session.getAttribute(UNTIL);
        return session.getAttribute(REQUEST) != null && until instanceof Long
                && System.currentTimeMillis() < (Long) until;
    }

    Answer send(OtpClient client, String phone, String language) {
        Object before = session.getAttribute(SENDS);
        int sends = before instanceof Integer ? (Integer) before : 0;
        if (sends >= MAX_SENDS) {
            return Answer.failed(TOO_MANY_SENDS);
        }
        Answer answer = client.send(phone, language);
        if (answer.ok()) {
            session.setAttribute(SENDS, sends + 1);
            session.setAttribute(REQUEST, answer.requestId());
            session.setAttribute(PHONE, phone);
            session.setAttribute(UNTIL, System.currentTimeMillis() + answer.expiresIn() * 1000L);
        }
        return answer;
    }

    Answer verify(OtpClient client, String typed) {
        String request = (String) session.getAttribute(REQUEST);
        if (request == null) {
            return Answer.failed("expired");
        }
        String code = PhoneNumber.digits(typed);
        if (!code.matches("[0-9]{4,8}")) {
            return Answer.failed("invalid_code");
        }
        Answer answer = client.verify(request, code);
        if (answer.ok()) {
            boolean sameNumber = PhoneNumber.digits(answer.phone()).equals(phone());
            forget();
            if (!sameNumber) {
                return Answer.failed("expired");
            }
            session.removeAttribute(SENDS);
            session.setAttribute(CONFIRMED, Boolean.TRUE);
            return answer;
        }
        switch (answer.error()) {
            case "too_many_attempts", "expired", "already_resolved", "not_found" -> forget();
            default -> { }
        }
        return answer;
    }

    /** Drops the code but keeps the count of codes sent. */
    private void forget() {
        session.removeAttribute(REQUEST);
        session.removeAttribute(PHONE);
        session.removeAttribute(UNTIL);
    }
}
