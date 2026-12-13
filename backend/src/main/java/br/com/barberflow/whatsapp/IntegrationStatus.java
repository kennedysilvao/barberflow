package br.com.barberflow.whatsapp;

/**
 * Estado da integração de uma barbearia.
 * <ul>
 *   <li>{@code PENDING}: credenciais gravadas, ainda não validadas na Meta.</li>
 *   <li>{@code CONNECTED}: validada; mensagens são enviadas.</li>
 *   <li>{@code ERROR}: falha de validação ou token recusado pela Meta; envios ficam em espera.</li>
 *   <li>{@code DISCONNECTED}: credenciais apagadas.</li>
 * </ul>
 */
public enum IntegrationStatus {
    PENDING, CONNECTED, ERROR, DISCONNECTED
}
