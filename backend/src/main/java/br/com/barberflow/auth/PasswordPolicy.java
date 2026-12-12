package br.com.barberflow.auth;

import br.com.barberflow.shared.error.ApiException;

/** Requisitos mínimos de senha. Mantido simples e alinhado às recomendações do NIST (tamanho > complexidade). */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 128;

    private PasswordPolicy() {}

    public static void validate(String password, String email) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw weak("A senha deve ter pelo menos " + MIN_LENGTH + " caracteres.");
        }
        if (password.length() > MAX_LENGTH) {
            throw weak("A senha deve ter no máximo " + MAX_LENGTH + " caracteres.");
        }
        if (password.chars().noneMatch(Character::isLetter) || password.chars().noneMatch(Character::isDigit)) {
            throw weak("A senha deve conter letras e números.");
        }
        if (email != null && password.equalsIgnoreCase(email)) {
            throw weak("A senha não pode ser igual ao e-mail.");
        }
    }

    private static ApiException weak(String message) {
        return ApiException.unprocessable("WEAK_PASSWORD", message);
    }
}
