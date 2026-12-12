package br.com.barberflow.tenant;

import java.util.List;

/** Fusos horários aceitos para a barbearia (os fusos oficiais do Brasil). */
public final class TimeZones {

    public static final String DEFAULT = "America/Sao_Paulo";

    public static final List<String> BRAZIL = List.of(
            "America/Sao_Paulo", "America/Bahia", "America/Fortaleza", "America/Recife", "America/Maceio",
            "America/Belem", "America/Araguaina", "America/Santarem", "America/Manaus", "America/Cuiaba",
            "America/Campo_Grande", "America/Porto_Velho", "America/Boa_Vista", "America/Rio_Branco",
            "America/Eirunepe", "America/Noronha");

    private TimeZones() {}

    public static boolean isSupported(String zone) {
        return zone != null && BRAZIL.contains(zone);
    }
}
