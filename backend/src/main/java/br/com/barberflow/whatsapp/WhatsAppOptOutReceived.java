package br.com.barberflow.whatsapp;

/**
 * O cliente respondeu com uma palavra de descadastro (ex.: "SAIR"). Publicado no
 * contexto da barbearia dona do número, dentro da transação do webhook. O texto da
 * mensagem não é guardado; só o número de quem pediu segue no evento.
 */
public record WhatsAppOptOutReceived(String phone) {}
