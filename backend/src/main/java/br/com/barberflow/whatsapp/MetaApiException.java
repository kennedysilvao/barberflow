package br.com.barberflow.whatsapp;

import java.util.Set;

/**
 * Falha em uma chamada à Graph API. Guarda apenas o necessário para classificar
 * e registrar o erro; nunca o token ou o corpo da requisição.
 */
public class MetaApiException extends RuntimeException {

    /** Como reagir à falha. */
    public enum Kind {
        /** Token inválido, expirado ou sem permissão: a integração precisa de atenção. */
        AUTH,
        /** Limite de envio da Meta: tentar de novo mais tarde. */
        RATE_LIMIT,
        /** Indisponibilidade temporária ou falha de rede: tentar de novo. */
        TEMPORARY,
        /** Erro do pedido (modelo inexistente, parâmetro inválido, número inválido...): não repetir. */
        PERMANENT
    }

    // Códigos documentados pela Meta (Graph API e Cloud API).
    private static final Set<Integer> AUTH_CODES = Set.of(0, 190, 10, 3);
    private static final Set<Integer> RATE_LIMIT_CODES = Set.of(4, 80007, 130429, 131048, 131056);
    private static final Set<Integer> TEMPORARY_CODES = Set.of(1, 2, 131000, 131016);

    private final int httpStatus;
    private final Integer code;
    private final String title;
    private final Kind kind;

    public MetaApiException(int httpStatus, Integer code, String title) {
        super("Meta API " + httpStatus + (code == null ? "" : " código " + code));
        this.httpStatus = httpStatus;
        this.code = code;
        this.title = title;
        this.kind = classify(httpStatus, code);
    }

    /** Falha de rede/tempo esgotado (sem resposta da Meta). */
    public static MetaApiException network(String detail) {
        return new MetaApiException(0, null, detail);
    }

    static Kind classify(int httpStatus, Integer code) {
        if (httpStatus == 0) {
            return Kind.TEMPORARY;
        }
        if (code != null) {
            if (AUTH_CODES.contains(code) || (code >= 200 && code <= 299)) {
                return Kind.AUTH;
            }
            if (RATE_LIMIT_CODES.contains(code)) {
                return Kind.RATE_LIMIT;
            }
            if (TEMPORARY_CODES.contains(code)) {
                return Kind.TEMPORARY;
            }
        }
        if (httpStatus == 401) {
            return Kind.AUTH;
        }
        if (httpStatus == 429) {
            return Kind.RATE_LIMIT;
        }
        if (httpStatus >= 500) {
            return Kind.TEMPORARY;
        }
        return Kind.PERMANENT;
    }

    public int httpStatus() { return httpStatus; }
    public Integer code() { return code; }
    public String title() { return title; }
    public Kind kind() { return kind; }
}
