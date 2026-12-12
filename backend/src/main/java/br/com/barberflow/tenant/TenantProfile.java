package br.com.barberflow.tenant;

/** Dados cadastrais editáveis da barbearia (já normalizados). */
public record TenantProfile(
        String tradeName,
        String legalName,
        String cnpj,
        String phone,
        String whatsapp,
        String email,
        String addressStreet,
        String addressNumber,
        String addressComplement,
        String addressDistrict,
        String city,
        String state,
        String postalCode,
        String description) {}
