package com.arabybot.shiro;

import jakarta.servlet.SessionTrackingMode;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.SimplePrincipalCollection;
import org.apache.shiro.web.env.EnvironmentLoaderListener;
import org.apache.shiro.web.servlet.ShiroFilter;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;

/** A small application in a real Tomcat, protected by a shiro.ini the way the README shows it. */
final class Shop implements AutoCloseable {

    private static final String INI = """
            [main]
            phones = com.arabybot.shiro.Shop$Phones
            waCode = com.arabybot.shiro.WhatsAppCodeFilter
            waCode.baseUrl = http://localhost:%d
            waCode.publicKey = ab_otp_test
            waCode.secret = sk_otp_test
            waCode.phoneBook = $phones
            waCode.codeUrl = /code
            waCode.successUrl = /home
            waCode.loginUrl = /login
            waCode.defaultCountryCode = 20
            authc.loginUrl = /login
            authc.successUrl = /home

            [users]
            sara = pw
            omar = pw
            nobody = pw

            [urls]
            /login = authc
            /logout = logout
            /public = anon
            /switch = anon
            /step-into-omar = authc
            /strict = waCode
            /** = authc, waCode
            """;

    private final Tomcat tomcat = new Tomcat();
    private final int port;

    Shop(int apiPort) throws Exception {
        Path folder = Files.createTempDirectory("shop");
        Path ini = Files.writeString(folder.resolve("shiro.ini"), INI.formatted(apiPort));
        tomcat.setBaseDir(folder.toString());
        tomcat.setPort(0);
        Context app = tomcat.addContext("", folder.toString());
        app.addServletContainerInitializer(
                (classes, context) -> context.setSessionTrackingModes(Set.of(SessionTrackingMode.COOKIE)), null);
        app.addParameter("shiroConfigLocations", ini.toUri().toString());
        app.addApplicationListener(EnvironmentLoaderListener.class.getName());
        FilterDef filter = new FilterDef();
        filter.setFilterName("shiro");
        filter.setFilterClass(ShiroFilter.class.getName());
        app.addFilterDef(filter);
        FilterMap everything = new FilterMap();
        everything.setFilterName("shiro");
        everything.addURLPattern("/*");
        app.addFilterMap(everything);
        Tomcat.addServlet(app, "pages", new Pages());
        app.addServletMappingDecoded("/", "pages");
        tomcat.getConnector();
        tomcat.start();
        if (!app.getState().isAvailable()) {
            throw new IllegalStateException("The application did not start, see its output");
        }
        port = tomcat.getConnector().getLocalPort();
    }

    String url(String path) {
        return "http://localhost:" + port + path;
    }

    @Override
    public void close() throws Exception {
        tomcat.stop();
        tomcat.destroy();
    }

    /** The numbers of the shop's people, written the way people write them. */
    public static final class Phones implements PhoneBook {

        private static final Map<String, String> NUMBERS = Map.of("sara", "0100 123 4567", "omar", "+966 50 123 4567");

        @Override
        public String phoneOf(PrincipalCollection principals) {
            return NUMBERS.get(String.valueOf(principals.getPrimaryPrincipal()));
        }
    }

    private static final class Pages extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            if ("/switch".equals(request.getRequestURI())) {
                SecurityUtils.getSubject().login(new UsernamePasswordToken(request.getParameter("username"), "pw"));
                response.sendRedirect("/home");
                return;
            }
            if ("/step-into-omar".equals(request.getRequestURI())) {
                SecurityUtils.getSubject().runAs(new SimplePrincipalCollection("omar", "support"));
                response.sendRedirect("/home");
                return;
            }
            response.setContentType("text/plain;charset=UTF-8");
            StringBuilder page = new StringBuilder(request.getRequestURI())
                    .append(" for ").append(SecurityUtils.getSubject().getPrincipal());
            for (String name : new String[] {WhatsAppCodeFilter.PHONE_ATTRIBUTE, WhatsAppCodeFilter.FAILURE_ATTRIBUTE,
                    WhatsAppCodeFilter.RETRY_ATTRIBUTE}) {
                Object value = request.getAttribute(name);
                if (value != null) {
                    page.append(' ').append(name).append('=').append(value);
                }
            }
            response.getWriter().print(page);
        }
    }
}
