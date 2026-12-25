package com.arabybot.shiro;

import java.util.Optional;

/** Reads the number a person typed and gives it back the way WhatsApp wants it: country code first, digits only. */
final class PhoneNumber {

    private PhoneNumber() {
    }

    /**
     * @param typed what the person wrote; spaces, dashes and Arabic digits are fine
     * @param defaultCountryCode digits put in front of a number that starts with a single 0, or null
     */
    static Optional<String> read(String typed, String defaultCountryCode) {
        if (typed == null) {
            return Optional.empty();
        }
        String text = typed.strip();
        boolean international = text.startsWith("+");
        String digits = digits(text);
        if (digits.startsWith("00")) {
            digits = digits.substring(2);
        } else if (!international && digits.startsWith("0")) {
            String country = digits(defaultCountryCode);
            if (country.isEmpty()) {
                return Optional.empty();
            }
            digits = country + digits.substring(1);
        }
        return digits.matches("[1-9][0-9]{7,14}") ? Optional.of(digits) : Optional.empty();
    }

    /** Keeps the digits of any script and writes them as 0 to 9. */
    static String digits(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(text.length());
        text.codePoints()
                .filter(Character::isDigit)
                .map(Character::getNumericValue)
                .forEach(out::append);
        return out.toString();
    }

    /** What the page may show: the last four digits. */
    static String masked(String phone) {
        return "•••• " + phone.substring(Math.max(0, phone.length() - 4));
    }
}
