package com.edu.silva.users.infra.validation;

import com.edu.silva.users.infra.exceptions.CustomExceptions;

public final class CpfValidator {

    public static final String INVALID_CPF_MESSAGE = "CPF inválido: informe 11 dígitos válidos";

    private CpfValidator() {
    }

    public static String normalize(String cpf) {
        if (cpf == null) {
            return "";
        }
        return cpf.replaceAll("\\D", "");
    }

    public static boolean isValid(String cpf) {
        String digits = normalize(cpf);
        if (digits.length() != 11) {
            return false;
        }
        if (digits.chars().distinct().count() == 1) {
            return false;
        }
        return checkDigit(digits, 9) && checkDigit(digits, 10);
    }

    public static String normalizeAndValidate(String cpf) {
        String digits = normalize(cpf);
        if (!isValid(digits)) {
            throw new CustomExceptions.BadRequestException(INVALID_CPF_MESSAGE);
        }
        return digits;
    }

    private static boolean checkDigit(String digits, int position) {
        int sum = 0;
        for (int i = 0; i < position; i++) {
            sum += (digits.charAt(i) - '0') * ((position + 1) - i);
        }
        int remainder = sum % 11;
        int expected = remainder < 2 ? 0 : 11 - remainder;
        return expected == (digits.charAt(position) - '0');
    }
}
