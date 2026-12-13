package br.com.barberflow.whatsapp;

/**
 * Como a integração foi criada. No MVP, somente {@code MANUAL} (configuração
 * assistida pelo SUPER_ADMIN). {@code EMBEDDED_SIGNUP} fica reservado para o
 * cadastro autônomo pelo fluxo oficial da Meta.
 */
public enum OnboardingMethod {
    MANUAL, EMBEDDED_SIGNUP
}
