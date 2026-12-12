package br.com.barberflow.shared.validation;

import br.com.barberflow.shared.error.ApiException;
import java.util.Optional;

/**
 * Telefones brasileiros normalizados em E.164 sem o "+": 55 + DDD + número
 * (12 ou 13 dígitos). É o formato usado pela API do WhatsApp e a chave para
 * evitar cadastros duplicados.
 */
public final class Phones {

    private Phones() {}

    /** Telefone normalizado ou 422 {@code INVALID_PHONE}. */
    public static String requireBr(String raw) {
        return normalizeBr(raw).orElseThrow(() ->
                ApiException.unprocessable("INVALID_PHONE", "Telefone inválido. Informe DDD e número."));
    }

    /** @return o telefone normalizado, ou vazio se o valor não for um telefone brasileiro válido. */
    public static Optional<String> normalizeBr(String raw) {
        String digits = Normalize.digits(raw);
        if (digits == null) {
            return Optional.empty();
        }
        if (digits.startsWith("0")) {
            digits = digits.replaceFirst("^0+", "");
        }
        if (digits.length() == 10 || digits.length() == 11) {
            digits = "55" + digits;
        }
        if (!digits.matches("^55[1-9][0-9][0-9]{8,9}$")) {
            return Optional.empty();
        }
        // Celular (9 dígitos após o DDD) começa com 9.
        if (digits.length() == 13 && digits.charAt(4) != '9') {
            return Optional.empty();
        }
        return Optional.of(digits);
    }
}
