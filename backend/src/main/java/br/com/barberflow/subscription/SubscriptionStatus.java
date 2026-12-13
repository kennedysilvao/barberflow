package br.com.barberflow.subscription;

/**
 * Situação comercial da assinatura, mantida manualmente pela plataforma (sem gateway).
 * É informativa: quem bloqueia o acesso é a situação da barbearia ({@code TenantStatus}).
 */
public enum SubscriptionStatus {
    TRIAL, ACTIVE, PAST_DUE, SUSPENDED, CANCELLED
}
