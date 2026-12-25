package com.arabybot.shiro;

import org.apache.shiro.subject.PrincipalCollection;

/**
 * Tells the filter which WhatsApp number belongs to the person who has just signed in.
 * Your application implements it, usually with one query on its table of users.
 */
@FunctionalInterface
public interface PhoneBook {

    /**
     * @param principals the person, as your realm described them
     * @return the number with its country code, for example {@code +966501234567}, or null when none is on file.
     *         Without a number nobody gets past the filter.
     */
    String phoneOf(PrincipalCollection principals);
}
