package br.com.barberflow.subscription;

/** Dados editáveis de um plano (já validados). */
public record PlanTerms(String name, String description, Integer priceCents, Integer maxBarbers,
                        Integer maxStaffUsers, boolean whatsappEnabled) {}
