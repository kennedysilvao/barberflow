"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";

// ---------------------------------------------------------------- tipos

export type NotificationKind = "CONFIRMATION" | "REMINDER" | "CANCELLATION" | "RESCHEDULE";
export type OutboxStatus = "PENDING" | "PROCESSING" | "SENT" | "FAILED" | "SKIPPED";

export interface NotificationPreferences {
  confirmation: boolean;
  reschedule: boolean;
  cancellation: boolean;
  firstReminder: boolean;
  firstReminderHours: number;
  secondReminder: boolean;
  secondReminderHours: number;
}

export interface NotificationItem {
  id: string;
  kind: NotificationKind;
  status: OutboxStatus;
  attempts: number;
  detail: string | null;
  createdAt: string;
  processedAt: string | null;
  nextAttemptAt: string | null;
  appointmentId: string;
  appointmentStartsAt: string | null;
  customerName: string | null;
}

export interface NotificationPage {
  items: NotificationItem[];
  page: number;
  size: number;
  total: number;
}

// ---------------------------------------------------------------- rótulos

export const KIND_LABEL: Record<NotificationKind, string> = {
  CONFIRMATION: "Confirmação",
  REMINDER: "Lembrete",
  CANCELLATION: "Cancelamento",
  RESCHEDULE: "Remarcação",
};

const SKIP_LABEL: Record<string, string> = {
  STALE: "O agendamento mudou antes do envio",
  EXPIRED: "O horário já tinha passado",
  DISABLED: "Mensagem desativada",
  NO_EMAIL: "Cliente sem e-mail cadastrado",
  NOT_FOUND: "Agendamento não encontrado",
  ACCOUNT_BLOCKED: "Barbearia bloqueada na plataforma",
};

/** Situação de uma notificação em linguagem simples. */
export function notificationLabel(item: NotificationItem): { label: string; tone: "ok" | "wait" | "bad" | "muted" } {
  if (item.status === "SKIPPED") return { label: "Não enviada", tone: "muted" };
  if (item.status === "FAILED") return { label: "Falhou", tone: "bad" };
  if (item.status === "PENDING" || item.status === "PROCESSING") {
    return { label: item.attempts > 0 || item.detail ? "Aguardando nova tentativa" : "Na fila", tone: "wait" };
  }
  return { label: "Enviada", tone: "ok" };
}

export function notificationDetail(item: NotificationItem): string | null {
  if (!item.detail) return null;
  return SKIP_LABEL[item.detail] ?? item.detail;
}

// ---------------------------------------------------------------- consultas

const keys = {
  preferences: ["notifications", "preferences"] as const,
  history: (page: number, status: string) => ["notifications", "history", page, status] as const,
};

export function useNotificationPreferences() {
  return useQuery({ queryKey: keys.preferences, queryFn: () => api<NotificationPreferences>("/notifications/preferences") });
}

export function useUpdateNotificationPreferences() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: NotificationPreferences) =>
      api<NotificationPreferences>("/notifications/preferences", { method: "PUT", body: input }),
    onSuccess: (data) => qc.setQueryData(keys.preferences, data),
  });
}

/** Histórico de envios. `filter` "problems" mostra falhas e descartes. */
export function useNotificationHistory(page: number, filter: "all" | "problems" | "queued") {
  const params = new URLSearchParams({ page: String(page), size: "20" });
  if (filter === "problems") ["FAILED", "SKIPPED"].forEach((s) => params.append("status", s));
  if (filter === "queued") ["PENDING", "PROCESSING"].forEach((s) => params.append("status", s));
  return useQuery({
    queryKey: keys.history(page, filter),
    queryFn: () => api<NotificationPage>(`/notifications?${params}`),
    placeholderData: keepPreviousData,
    refetchInterval: 30_000,
  });
}
