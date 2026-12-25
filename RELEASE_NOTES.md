A second step after signing in with Apache Shiro: a one-time code on WhatsApp.

- One filter for `shiro.ini`, after `authc`. The code page is a page of your own.
- Works with Shiro 2.x (Jakarta EE) and Shiro 3.x, on Java 17 and newer.
- A code belongs to one account and one session; nobody is let in when a code cannot be sent.

Set-up guide: https://arabybot.com/integrations/shiro?lang=en
