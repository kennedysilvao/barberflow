package br.com.barberflow.tenant;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Regras do endereço público da barbearia ({@code /b/<slug>}).
 * Deve ser mantida em sincronia com a CHECK constraint {@code tenants_slug_format_ck}.
 */
public final class SlugPolicy {

    private static final Pattern FORMAT = Pattern.compile("^[a-z0-9]([a-z0-9-]{1,48}[a-z0-9])$");

    /** Palavras que conflitam com rotas do sistema ou podem confundir clientes. */
    private static final Set<String> RESERVED = Set.of(
            "admin", "api", "app", "b", "barberflow", "cadastro", "conta", "login", "logout",
            "suporte", "support", "www", "static", "assets", "help", "ajuda", "status",
            "recuperar-senha", "redefinir-senha", "termos", "privacidade");

    private SlugPolicy() {}

    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String noAccents = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return noAccents.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "")
                .replaceAll("-{2,}", "-");
    }

    public static boolean isValid(String slug) {
        return slug != null && FORMAT.matcher(slug).matches() && !RESERVED.contains(slug);
    }
}
