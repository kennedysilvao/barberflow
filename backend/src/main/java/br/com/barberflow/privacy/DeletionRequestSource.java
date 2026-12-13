package br.com.barberflow.privacy;

/** Quem pediu a exclusão: o cliente, pelo link do agendamento, ou a própria barbearia. */
public enum DeletionRequestSource {
    CUSTOMER_LINK, STAFF
}
