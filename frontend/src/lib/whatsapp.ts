"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";

// ---------------------------------------------------------------- tipos

export type IntegrationStatus = "NOT_CONFIGURED" | "PENDING" | "CONNECTED" | "ERROR" | "DISCONNECTED";
export type TemplatePurpose = "CONFIRMATION" | "REMINDER" | "CANCELLATION" | "RESCHEDULE";
export type OutboxStatus = "PENDING" | "PROCESSING" | "SENT" | "FAILED" | "SKIPPED";
export type DeliveryStatus = "ERROR" | "ACCEPTED" | "SENT" | "DELIVERED" | "READ" | "FAILED";

export interface WhatsAppStatus {
  status: IntegrationStatus;
  displayPhoneNumber: string | null;
  verifiedName: string | null;
  connectedAt: string | null;
  lastValidatedAt: string | null;
  lastError: string | null;
  webhookConfigured: boolean;
}

export interface WhatsAppTemplate {
  purpose: TemplatePurpose;
  name: string;
  language: string;
  metaStatus: string | null;
  checkedAt: string | null;
}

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
  kind: TemplatePurpose;
  status: OutboxStatus;
  attempts: number;
  detail: string | null;
  createdAt: string;
  processedAt: string | null;
  nextAttemptAt: string | null;
  appointmentId: string;
  appointmentStartsAt: string | null;
  customerName: string | null;
  deliveryStatus: DeliveryStatus | null;
  deliveryUpdatedAt: string | null;
}

export interface NotificationPage {
  items: NotificationItem[];
  page: number;
  size: number;
  total: number;
}

// ---------------------------------------------------------------- rótulos

export const INTEGRATION_LABEL: Record<IntegrationStatus, string> = {
  NOT_CONFIGURED: "Não configurado",
  PENDING: "Aguardando validação",
  CONNECTED: "Conectado",
  ERROR: "Com problema",
  DISCONNECTED: "Desconectado",
};

export const PURPOSE_LABEL: Record<TemplatePurpose, string> = {
  CONFIRMATION: "Confirmação",
  REMINDER: "Lembrete",
  CANCELLATION: "Cancelamento",
  RESCHEDULE: "Remarcação",
};

export const PURPOSE_HINT: Record<TemplatePurpose, string> = {
  CONFIRMATION: "Enviada quando o agendamento é confirmado.",
  REMINDER: "Enviada antes do horário, conforme os lembretes ativos.",
  CANCELLATION: "Enviada quando o agendamento é cancelado.",
  RESCHEDULE: "Enviada quando a data, o horário ou o profissional mudam.",
};

const TEMPLATE_STATUS_LABEL: Record<string, string> = {
  APPROVED: "Aprovado",
  PENDING: "Em análise",
  REJECTED: "Rejeitado",
  PAUSED: "Pausado",
  DISABLED: "Desativado",
  NOT_FOUND: "Não encontrado na Meta",
};

export function templateStatusLabel(status: string | null): string {
  if (!status) return "Não verificado";
  return TEMPLATE_STATUS_LABEL[status] ?? status;
}

const SKIP_LABEL: Record<string, string> = {
  STALE: "O agendamento mudou antes do envio",
  EXPIRED: "O horário já tinha passado",
  DISABLED: "Mensagem desativada",
  NO_CONSENT: "Cliente sem autorização para WhatsApp",
  NOT_FOUND: "Agendamento não encontrado",
  ACCOUNT_BLOCKED: "Barbearia bloqueada na plataforma",
  PLAN_RESTRICTED: "O plano não inclui WhatsApp",
};

/** Situação de uma notificação em linguagem simples. */
export function notificationLabel(item: NotificationItem): { label: string; tone: "ok" | "wait" | "bad" | "muted" } {
  if (item.status === "SKIPPED") return { label: "Não enviada", tone: "muted" };
  if (item.status === "FAILED") return { label: "Falhou", tone: "bad" };
  if (item.status === "PENDING" || item.status === "PROCESSING") {
    return { label: item.attempts > 0 || item.detail ? "Aguardando nova tentativa" : "Na fila", tone: "wait" };
  }
  switch (item.deliveryStatus) {
    case "READ": return { label: "Lida", tone: "ok" };
    case "DELIVERED": return { label: "Entregue", tone: "ok" };
    case "FAILED": return { label: "Não entregue", tone: "bad" };
    default: return { label: "Enviada", tone: "ok" };
  }
}

export function notificationDetail(item: NotificationItem): string | null {
  if (!item.detail) return null;
  return SKIP_LABEL[item.detail] ?? item.detail;
}

// ---------------------------------------------------------------- proprietário

const keys = {
  status: ["whatsapp", "status"] as const,
  templates: ["whatsapp", "templates"] as const,
  preferences: ["notifications", "preferences"] as const,
  history: (page: number, status: string) => ["notifications", "history", page, status] as const,
  admin: ["admin", "whatsapp"] as const,
  adminList: (q: string) => ["admin", "whatsapp", "list", q] as const,
  adminOne: (id: string) => ["admin", "whatsapp", id] as const,
};

export function useWhatsAppStatus() {
  return useQuery({ queryKey: keys.status, queryFn: () => api<WhatsAppStatus>("/whatsapp") });
}

export function useWhatsAppTemplates() {
  return useQuery({ queryKey: keys.templates, queryFn: () => api<WhatsAppTemplate[]>("/whatsapp/templates") });
}

export function useUpdateTemplates() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (templates: Pick<WhatsAppTemplate, "purpose" | "name" | "language">[]) =>
      api<WhatsAppTemplate[]>("/whatsapp/templates", { method: "PUT", body: { templates } }),
    onSuccess: (data) => qc.setQueryData(keys.templates, data),
  });
}

export function useCheckTemplates() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => api<WhatsAppTemplate[]>("/whatsapp/templates/check", { method: "POST" }),
    onSuccess: (data) => qc.setQueryData(keys.templates, data),
  });
}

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

// ---------------------------------------------------------------- plataforma (SUPER_ADMIN)

export interface AdminTenantRow {
  id: string;
  tradeName: string;
  slug: string;
  active: boolean;
  whatsappStatus: IntegrationStatus;
  displayPhoneNumber: string | null;
  recentFailures: number;
}

export interface AdminIntegration {
  status: IntegrationStatus;
  phoneNumberId: string | null;
  businessAccountId: string | null;
  tokenConfigured: boolean;
  tokenUpdatedAt: string | null;
  displayPhoneNumber: string | null;
  verifiedName: string | null;
  connectedAt: string | null;
  lastValidatedAt: string | null;
  lastError: string | null;
  onboardingMethod: string | null;
}

export interface AdminFailure {
  id: string;
  purpose: TemplatePurpose;
  templateName: string;
  status: string;
  errorCode: number | null;
  errorTitle: string | null;
  attempts: number;
  createdAt: string;
}

export interface AdminWhatsAppDetail {
  tenant: { id: string; tradeName: string; slug: string; active: boolean };
  integration: AdminIntegration;
  templates: WhatsAppTemplate[];
  failures: AdminFailure[];
  webhookConfigured: boolean;
}

export interface ConfigureInput {
  phoneNumberId: string;
  businessAccountId: string;
  /** Vazio mantém o token atual. Nunca é devolvido pela API. */
  accessToken?: string;
}

export function useAdminWhatsAppList(q: string) {
  const params = new URLSearchParams();
  if (q.trim()) params.set("q", q.trim());
  return useQuery({
    queryKey: keys.adminList(q.trim()),
    queryFn: () => api<AdminTenantRow[]>(`/admin/whatsapp?${params}`),
    placeholderData: keepPreviousData,
  });
}

export function useAdminWhatsApp(tenantId: string) {
  return useQuery({ queryKey: keys.adminOne(tenantId), queryFn: () => api<AdminWhatsAppDetail>(`/admin/whatsapp/${tenantId}`) });
}

function useAdminMutation<T>(tenantId: string, fn: (input: T) => Promise<AdminWhatsAppDetail>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: (data) => {
      qc.setQueryData(keys.adminOne(tenantId), data);
      qc.invalidateQueries({ queryKey: keys.admin });
    },
  });
}

export function useConfigureWhatsApp(tenantId: string) {
  return useAdminMutation(tenantId, (input: ConfigureInput) =>
    api<AdminWhatsAppDetail>(`/admin/whatsapp/${tenantId}`, { method: "PUT", body: input }));
}

export function useValidateWhatsApp(tenantId: string) {
  return useAdminMutation(tenantId, () =>
    api<AdminWhatsAppDetail>(`/admin/whatsapp/${tenantId}/validate`, { method: "POST" }));
}

export function useDisconnectWhatsApp(tenantId: string) {
  return useAdminMutation(tenantId, () =>
    api<AdminWhatsAppDetail>(`/admin/whatsapp/${tenantId}`, { method: "DELETE" }));
}
