package br.com.barberflow.shared;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.shared.validation.Phones;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PhonesTest {

    @ParameterizedTest
    @CsvSource({
            "(11) 98888-7777, 5511988887777",
            "11988887777, 5511988887777",
            "+55 11 98888-7777, 5511988887777",
            "011 98888-7777, 5511988887777",
            "(21) 3333-4444, 552133334444",
            "5521333344445, ''"
    })
    void normalizesBrazilianNumbers(String raw, String expected) {
        assertThat(Phones.normalizeBr(raw).orElse("")).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "123", "98888-7777", "(00) 98888-7777", "+1 415 555 0100", "abc"})
    void rejectsInvalidNumbers(String raw) {
        assertThat(Phones.normalizeBr(raw)).isEmpty();
    }
}
