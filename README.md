# WhatsApp codes for Apache Shiro

[![Test](https://github.com/arabybot/shiro-whatsapp/actions/workflows/test.yml/badge.svg)](https://github.com/arabybot/shiro-whatsapp/actions/workflows/test.yml)
[![License: Apache 2.0](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)

A second step after signing in with [Apache Shiro](https://shiro.apache.org): the person gets a one-time code on WhatsApp, and your pages stay closed until the right code comes back. It is one servlet filter that you put after `authc` in `shiro.ini`.

The codes are made, sent and checked by [ArabyBot](https://arabybot.com) over the official WhatsApp Business API, from your own number or from ArabyBot's shared sender. [The integration's page](https://arabybot.com/integrations/shiro?lang=en) walks through the set-up in English, Arabic and French.

## What you need

- Shiro 2.x with Jakarta EE (the `jakarta` classifier) or Shiro 3.x, and Java 17 or newer. Every change is tested by signing in through Shiro 2.2.1 and 3.0.2 inside Tomcat, on Java 17, 21 and 25.
- An ArabyBot account whose plan includes WhatsApp OTP, and an OTP app in it. The app gives you a public key (`ab_otp_…`) and a secret (`sk_otp_…`). A code costs Meta's authentication rate for the user's country when it goes out from your own number, or a flat price from your wallet on the shared one.

## Install

Through [JitPack](https://jitpack.io/#arabybot/shiro-whatsapp):

```xml
<repositories>
  <repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
  </repository>
</repositories>

<dependency>
  <groupId>com.github.arabybot</groupId>
  <artifactId>shiro-whatsapp</artifactId>
  <version>v1.0.0</version>
</dependency>
```

Or take the jar from [the latest release](https://github.com/arabybot/shiro-whatsapp/releases/latest). It needs `jackson-databind`, which most Java web applications have already.

## Set it up

**1. Say who has which number.** Shiro knows the account and your application knows the phone, so write this one class:

```java
public class Phones implements PhoneBook {
    @Override
    public String phoneOf(PrincipalCollection principals) {
        return users.findPhone((String) principals.getPrimaryPrincipal());   // "+966501234567", or null
    }
}
```

**2. Add the filter to `shiro.ini`.**

```ini
[main]
phones = com.example.Phones
waCode = com.arabybot.shiro.WhatsAppCodeFilter
waCode.phoneBook = $phones
waCode.codeUrl = /code
waCode.loginUrl = /login
authc.loginUrl = /login

[urls]
/login = authc
/logout = logout
/** = authc, waCode
```

Put the keys in the environment variables `ARABYBOT_OTP_PUBLIC_KEY` and `ARABYBOT_OTP_SECRET`, or set `waCode.publicKey` and `waCode.secret`.

**3. Draw the code page** at the address you gave in `codeUrl`. It is a page of your own, with your look and your language. The filter reads the form, so the page only shows it:

```jsp
<form method="post">
  <p>We sent a code to ${whatsappCodePhone} on WhatsApp.</p>
  <c:if test="${whatsappCodeFailure == 'invalid_code'}"><p role="alert">That code is not right.</p></c:if>
  <input name="code" inputmode="numeric" autocomplete="one-time-code" autofocus>
  <button>Continue</button>
  <button name="resend" value="1" formnovalidate>Send another code</button>
</form>
```

| Request attribute | What it holds |
|---|---|
| `whatsappCodePhone` | The number with all but the last four digits hidden, `•••• 4567`. Missing when no code is on its way. |
| `whatsappCodeFailure` | Why the last try did not work: `invalid_code`, `expired`, `too_many_attempts`, `cooldown`, `too_many_sends`, `no_phone`, `unreachable`, or another [reason from the API](https://arabybot.com/openapi.json). |
| `whatsappCodeRetryAfter` | Seconds to wait before asking for another code. |

If your forms carry a CSRF token, keep it in this one too.

## All the settings

| Setting | Default | |
|---|---|---|
| `phoneBook` | | Your class. Required. |
| `publicKey`, `secret` | the two environment variables | From the OTP app in ArabyBot. |
| `codeUrl` | `/whatsapp-code` | The code page. |
| `successUrl` | `/` | Where to go when the person was not on the way to a page. |
| `loginUrl` | `/login.jsp` | Shiro's own setting: where people go who have not signed in. |
| `codeParam`, `resendParam` | `code`, `resend` | Names in your form. |
| `defaultCountryCode` | | Put in front of a number that starts with a single 0, for example `20`. |
| `language` | the browser's first language | Language of the WhatsApp message. |

## What happens to a code

- Your application never sees the right code. It gets a request id from ArabyBot, keeps it in the session on the server, and sends what the person typed to be checked.
- A code belongs to one account. If somebody else signs in through the same session, the old code and the old confirmation are dropped, so nobody can use a code of their own to open another person's account.
- "Remember me" is not enough: somebody who is only remembered signs in again first.
- Reloading the page sends nothing. ArabyBot closes a code after three wrong tries (you can change that in the app), and one session can ask for five codes at most.
- When a code cannot be sent, or no number is on file, nobody is let in. The reason is written to the log without the number.
- An administrator who steps into another account with `runAs` confirms their own number, not the other person's.
- Requests are signed with your secret (HMAC-SHA256).

If your primary principal is an object without a `toString` of its own, override `accountOf` in a subclass and return something that names the account, such as its id.

## Build it yourself

```sh
mvn package
mvn -Dshiro3 -Dmaven.main.skip=true surefire:test
```

The first line builds the jar against Shiro 2 and tests it there, the second tests the same classes inside Shiro 3. A stand-in answers for ArabyBot, so the tests send nothing and need no key.

## Licence

Apache License 2.0. Apache Shiro is a trademark of the Apache Software Foundation, and WhatsApp of Meta. This library is made by ArabyBot and not by either of them.

Questions: support@arabybot.com
