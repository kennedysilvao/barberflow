"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";

// ---------------------------------------------------------------- tipos

export type IntegrationStatus = "NOT_CONFIGURED" | "PENDING" | "CONNECTED" | "ERROR" | "DISCONNECTED";
export type TemplatePurpose = "CONFIRMATION" | "REMINDER" | "CANCELLATION" | "RESCHEDULE";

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

// ---------------------------------------------------------------- proprietário

const keys = {
  status: ["whatsapp", "status"] as const,
  templates: ["whatsapp", "templates"] as const,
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
