package com.edu.silva.users.unit.validation;

import com.edu.silva.users.infra.exceptions.CustomExceptions;
import com.edu.silva.users.infra.validation.CpfValidator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CpfValidatorTest {

    @Test
    void shouldNormalizeKeepingOnlyDigits() {
        assertThat(CpfValidator.normalize("529.982.247-25")).isEqualTo("52998224725");
        assertThat(CpfValidator.normalize(" 529 982 247 25 ")).isEqualTo("52998224725");
        assertThat(CpfValidator.normalize(null)).isEmpty();
    }

    @Test
    void shouldAcceptValidCpfFormattedOrUnformatted() {
        assertThat(CpfValidator.isValid("52998224725")).isTrue();
        assertThat(CpfValidator.isValid("529.982.247-25")).isTrue();
        assertThat(CpfValidator.isValid("12345678909")).isTrue();
    }

    @Test
    void shouldRejectCpfWithInvalidCheckDigits() {
        assertThat(CpfValidator.isValid("52998224726")).isFalse();
        assertThat(CpfValidator.isValid("52998224715")).isFalse();
        assertThat(CpfValidator.isValid("12345678900")).isFalse();
    }

    @Test
    void shouldRejectCpfWithRepeatedDigits() {
        assertThat(CpfValidator.isValid("11111111111")).isFalse();
        assertThat(CpfValidator.isValid("000.000.000-00")).isFalse();
        assertThat(CpfValidator.isValid("99999999999")).isFalse();
    }

    @Test
    void shouldRejectCpfWithWrongLength() {
        assertThat(CpfValidator.isValid("5299822472")).isFalse();
        assertThat(CpfValidator.isValid("529982247250")).isFalse();
        assertThat(CpfValidator.isValid("")).isFalse();
        assertThat(CpfValidator.isValid(null)).isFalse();
        assertThat(CpfValidator.isValid("abc")).isFalse();
    }

    @Test
    void shouldReturnNormalizedDigitsWhenValid() {
        assertThat(CpfValidator.normalizeAndValidate("529.982.247-25")).isEqualTo("52998224725");
    }

    @Test
    void shouldThrowBadRequestWhenInvalid() {
        assertThatThrownBy(() -> CpfValidator.normalizeAndValidate("111.111.111-11"))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessage(CpfValidator.INVALID_CPF_MESSAGE);
    }
}
