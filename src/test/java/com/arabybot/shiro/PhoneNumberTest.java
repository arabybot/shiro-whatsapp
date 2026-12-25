package com.arabybot.shiro;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PhoneNumberTest {

    @ParameterizedTest
    @CsvSource({
        "+20 100 123 4567, 201001234567",
        "0020-100-123-4567, 201001234567",
        "(966) 50 123 4567, 966501234567",
        "01001234567, 201001234567",
        "٠١٠٠١٢٣٤٥٦٧, 201001234567",
        "+٩٦٦٥٠١٢٣٤٥٦٧, 966501234567",
        "۰۱۰۰۱۲۳۴۵۶۷, 201001234567",
    })
    void readsTheWaysPeopleWriteNumbers(String typed, String expected) {
        assertEquals(Optional.of(expected), PhoneNumber.read(typed, "20"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "abc", "12345", "+0100 123 4567", "+20 100 123 4567 890 123"})
    void refusesWhatIsNotANumber(String typed) {
        assertEquals(Optional.empty(), PhoneNumber.read(typed, "20"));
    }

    @Test
    void asksForTheCountryWhenItCannotKnowIt() {
        assertEquals(Optional.empty(), PhoneNumber.read("01001234567", null));
        assertEquals(Optional.empty(), PhoneNumber.read("01001234567", ""));
        assertEquals(Optional.empty(), PhoneNumber.read(null, "20"));
    }

    @Test
    void showsOnlyTheEnd() {
        assertEquals("•••• 4567", PhoneNumber.masked("201001234567"));
    }
}
