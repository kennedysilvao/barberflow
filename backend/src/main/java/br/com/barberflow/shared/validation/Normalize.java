package br.com.barberflow.shared.validation;

import java.util.Locale;

/** Normalização de entradas de texto: trim, vazio vira nulo, e-mail em minúsculas. */
public final class Normalize {

    private Normalize() {}

    public static String text(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String email(String value) {
        String t = text(value);
        return t == null ? null : t.toLowerCase(Locale.ROOT);
    }

    public static String upper(String value) {
        String t = text(value);
        return t == null ? null : t.toUpperCase(Locale.ROOT);
    }

    public static String digits(String value) {
        String t = text(value);
        if (t == null) {
            return null;
        }
        String digits = t.replaceAll("\\D", "");
        return digits.isEmpty() ? null : digits;
    }
}
