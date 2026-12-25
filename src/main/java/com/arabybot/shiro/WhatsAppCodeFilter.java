package com.arabybot.shiro;

import com.arabybot.shiro.OtpClient.Answer;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import org.apache.shiro.session.Session;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.web.filter.AccessControlFilter;
import org.apache.shiro.web.util.WebUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A second step after signing in: a one-time code on WhatsApp.
 *
 * <p>Put it after {@code authc} in a chain. Somebody who has signed in is sent to {@link #setCodeUrl your code page},
 * gets a code on the number your {@link PhoneBook} gives, and reaches the rest of the application once the right code
 * comes back. Your page is an ordinary page of your application with a form that posts {@code code} to its own address;
 * this filter reads the form, so the page only has to draw it.
 *
 * <p>The page finds these request attributes: {@link #PHONE_ATTRIBUTE}, {@link #FAILURE_ATTRIBUTE} and
 * {@link #RETRY_ATTRIBUTE}.
 */
public class WhatsAppCodeFilter extends AccessControlFilter {

    /** The number the code went to, all but the last four digits hidden. Missing when no code is on its way. */
    public static final String PHONE_ATTRIBUTE = "whatsappCodePhone";

    /**
     * Why the last try did not work, missing when nothing went wrong: {@code invalid_code}, {@code expired},
     * {@code too_many_attempts}, {@code cooldown}, {@code too_many_sends}, {@code no_phone}, {@code unreachable}, or
     * another {@code error_code} of <a href="https://arabybot.com/openapi.json">ArabyBot's API</a>.
     */
    public static final String FAILURE_ATTRIBUTE = "whatsappCodeFailure";

    /** Seconds to wait before asking for another code, an Integer. Missing when there is nothing to wait for. */
    public static final String RETRY_ATTRIBUTE = "whatsappCodeRetryAfter";

    private static final Logger LOG = LoggerFactory.getLogger(WhatsAppCodeFilter.class);

    private static final String FLASH_FAILURE = "com.arabybot.shiro.failure";
    private static final String FLASH_RETRY = "com.arabybot.shiro.retry";

    /** What people cause themselves; anything else is worth a line in the log. */
    private static final Set<String> EVERYDAY = Set.of("invalid_code", "expired", "already_resolved", "not_found",
            "too_many_attempts", "cooldown", "rate_limit_phone", PendingCode.TOO_MANY_SENDS);

    private String baseUrl = OtpClient.DEFAULT_BASE_URL;
    private String publicKey = System.getenv("ARABYBOT_OTP_PUBLIC_KEY");
    private String secret = System.getenv("ARABYBOT_OTP_SECRET");
    private String codeUrl = "/whatsapp-code";
    private String successUrl = "/";
    private String codeParam = "code";
    private String resendParam = "resend";
    private String defaultCountryCode;
    private String language;
    private PhoneBook phoneBook;
    private volatile OtpClient client;

    @Override
    protected boolean isAccessAllowed(ServletRequest request, ServletResponse response, Object mappedValue) {
        Subject subject = getSubject(request, response);
        return isConfirmed(subject) && !isCodePage(request);
    }

    @Override
    protected boolean onAccessDenied(ServletRequest request, ServletResponse response) throws Exception {
        Subject subject = getSubject(request, response);
        String method = WebUtils.toHttp(request).getMethod();
        if (!subject.isAuthenticated()) {
            if ("GET".equals(method)) {
                saveRequest(request);
            }
            redirectToLogin(request, response);
            return false;
        }
        if (isConfirmed(subject)) {
            WebUtils.redirectToSavedRequest(request, response, successUrl);
            return false;
        }
        if (!isCodePage(request)) {
            if ("GET".equals(method)) {
                saveRequest(request);
            }
            WebUtils.issueRedirect(request, response, codeUrl);
            return false;
        }
        Session session = subject.getSession();
        PendingCode pending = new PendingCode(session, accountOf(principals(subject)));
        if ("POST".equals(method)) {
            readForm(request, response, subject, pending);
            return false;
        }
        if ("GET".equals(method)) {
            showPage(request, response, subject, pending);
        }
        return true;
    }

    /** Answers every form with a redirect, so that reloading the page neither sends nor checks anything again. */
    private void readForm(ServletRequest request, ServletResponse response, Subject subject, PendingCode pending)
            throws IOException {
        if (request.getCharacterEncoding() == null) {
            // Without a charset some servers read the form as Latin-1, and digits typed on an Arabic keyboard are lost.
            request.setCharacterEncoding("UTF-8");
        }
        Answer answer = request.getParameter(resendParam) != null
                ? send(request, subject, pending)
                : pending.verify(client(), request.getParameter(codeParam));
        if (isConfirmed(subject)) {
            WebUtils.redirectToSavedRequest(request, response, successUrl);
            return;
        }
        if (!answer.ok()) {
            report(answer);
            subject.getSession().setAttribute(FLASH_FAILURE, answer.error());
            subject.getSession().setAttribute(FLASH_RETRY, answer.retryAfter());
        }
        WebUtils.issueRedirect(request, response, codeUrl);
    }

    private void showPage(ServletRequest request, ServletResponse response, Subject subject, PendingCode pending) {
        String failure = (String) subject.getSession().removeAttribute(FLASH_FAILURE);
        Object retryAfter = subject.getSession().removeAttribute(FLASH_RETRY);
        if (failure == null && !pending.isWaiting()) {
            Answer answer = send(request, subject, pending);
            if (!answer.ok()) {
                report(answer);
                failure = answer.error();
                retryAfter = answer.retryAfter();
            }
        }
        if (failure != null) {
            request.setAttribute(FAILURE_ATTRIBUTE, failure);
        }
        if (retryAfter instanceof Integer && (Integer) retryAfter > 0) {
            request.setAttribute(RETRY_ATTRIBUTE, retryAfter);
        }
        if (pending.isWaiting()) {
            request.setAttribute(PHONE_ATTRIBUTE, PhoneNumber.masked(pending.phone()));
        }
        WebUtils.toHttp(response).setHeader("Cache-Control", "no-store");
    }

    private Answer send(ServletRequest request, Subject subject, PendingCode pending) {
        if (phoneBook == null) {
            throw new IllegalStateException("Set phoneBook on WhatsAppCodeFilter: it has no way to know a number");
        }
        Optional<String> phone = PhoneNumber.read(phoneBook.phoneOf(principals(subject)), defaultCountryCode);
        return phone.isEmpty()
                ? Answer.failed(PendingCode.NO_PHONE)
                : pending.send(client(), phone.get(), languageOf(WebUtils.toHttp(request)));
    }

    private void report(Answer answer) {
        if (!EVERYDAY.contains(answer.error())) {
            LOG.warn("ArabyBot did not send or check a WhatsApp code: {}", answer.error());
        }
    }

    private boolean isCodePage(ServletRequest request) {
        return pathsMatch(codeUrl, request);
    }

    private boolean isConfirmed(Subject subject) {
        return subject.isAuthenticated()
                && PendingCode.isConfirmed(subject.getSession(false), accountOf(principals(subject)));
    }

    /** Somebody who has stepped into another account with {@code runAs} confirms their own number, not the other's. */
    private static PrincipalCollection principals(Subject subject) {
        return subject.isRunAs() ? subject.getPreviousPrincipals() : subject.getPrincipals();
    }

    /**
     * Names the account a code belongs to. It has to stay the same for the whole session: override it when your primary
     * principal is an object without a {@code toString} of its own.
     */
    protected String accountOf(PrincipalCollection principals) {
        return String.valueOf(principals.getPrimaryPrincipal());
    }

    /** The language of the WhatsApp message: the one you set, or the first one the browser asks for. */
    protected String languageOf(HttpServletRequest request) {
        return language != null ? language : request.getLocale().getLanguage();
    }

    private OtpClient client() {
        OtpClient ready = client;
        if (ready == null) {
            if (publicKey == null || publicKey.isBlank()) {
                throw new IllegalStateException("Set publicKey on WhatsAppCodeFilter, or ARABYBOT_OTP_PUBLIC_KEY");
            }
            ready = new OtpClient(baseUrl, publicKey, secret);
            client = ready;
        }
        return ready;
    }

    /** The public key of your OTP app, {@code ab_otp_…}. Read from ARABYBOT_OTP_PUBLIC_KEY when not set. */
    public void setPublicKey(String publicKey) {
        this.publicKey = publicKey;
        this.client = null;
    }

    /** The secret of your OTP app, which signs every request. Read from ARABYBOT_OTP_SECRET when not set. */
    public void setSecret(String secret) {
        this.secret = secret;
        this.client = null;
    }

    /** Where the API answers. Only tests need another address. */
    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
        this.client = null;
    }

    /** Who has which number. Required. */
    public void setPhoneBook(PhoneBook phoneBook) {
        this.phoneBook = phoneBook;
    }

    /** The address of your code page inside the application, {@code /whatsapp-code} unless you set another. */
    public void setCodeUrl(String codeUrl) {
        this.codeUrl = codeUrl;
    }

    /** Where to go after the right code when the person was not on the way to a page. */
    public void setSuccessUrl(String successUrl) {
        this.successUrl = successUrl;
    }

    /** The name of the form field that holds the code. */
    public void setCodeParam(String codeParam) {
        this.codeParam = codeParam;
    }

    /** The name of the button that asks for another code. */
    public void setResendParam(String resendParam) {
        this.resendParam = resendParam;
    }

    /** Digits put in front of a number that starts with a single 0, for example 20 for Egypt. */
    public void setDefaultCountryCode(String defaultCountryCode) {
        this.defaultCountryCode = defaultCountryCode;
    }

    /** A fixed language for the WhatsApp message, for example {@code ar}. */
    public void setLanguage(String language) {
        this.language = language;
    }
}
