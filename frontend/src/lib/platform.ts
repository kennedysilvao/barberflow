"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import type { Tenant, TenantProfileInput } from "@/lib/tenant";
import type { IntegrationStatus } from "@/lib/whatsapp";

// ---------------------------------------------------------------- tipos

export type TenantStatus = "ACTIVE" | "BLOCKED" | "CANCELLED";
export type SubscriptionStatus = "TRIAL" | "ACTIVE" | "PAST_DUE" | "SUSPENDED" | "CANCELLED";

export const SUBSCRIPTION_LABEL: Record<SubscriptionStatus, string> = {
  TRIAL: "Em teste",
  ACTIVE: "Em dia",
  PAST_DUE: "Pagamento atrasado",
  SUSPENDED: "Suspensa",
  CANCELLED: "Cancelada",
};

export const TENANT_STATUS_LABEL: Record<TenantStatus, string> = {
  ACTIVE: "Ativa",
  BLOCKED: "Bloqueada",
  CANCELLED: "Encerrada",
};

export interface PlanSummary {
  id: string;
  code: string;
  name: string;
  maxBarbers: number | null;
  maxStaffUsers: number | null;
  whatsappEnabled: boolean;
}

export interface Subscription {
  plan: PlanSummary | null;
  status: SubscriptionStatus;
  startedAt: string;
  trialEndsAt: string | null;
  currentPeriodEnd: string | null;
  notes: string | null;
}

export interface TenantRow {
  id: string;
  tradeName: string;
  slug: string;
  email: string | null;
  status: TenantStatus;
  createdAt: string;
  subscription: Subscription | null;
  usage: { activeUsers: number; activeBarbers: number; appointments: number; appointmentsLast30Days: number };
  whatsapp: { status: IntegrationStatus | null; displayPhoneNumber: string | null; failuresLast7Days: number };
}

export interface Limits {
  maxBarbers: number | null;
  activeBarbers: number;
  maxStaffUsers: number | null;
  staffUsers: number;
  whatsappEnabled: boolean;
}

export interface TenantDetail {
  summary: TenantRow;
  profile: Tenant;
  statusReason: string | null;
  statusChangedAt: string | null;
  owners: { userId: string; fullName: string; email: string; lastLoginAt: string | null }[];
  limits: Limits;
}

export interface TenantMember {
  membershipId: string;
  fullName: string;
  email: string;
  role: "OWNER" | "MANAGER" | "BARBER";
  status: "ACTIVE" | "INACTIVE";
  lastLoginAt: string | null;
  createdAt: string;
}

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

export interface Overview {
  tenantsByStatus: Partial<Record<TenantStatus, number>>;
  tenantsLast30Days: number;
  subscriptionsByStatus: Partial<Record<SubscriptionStatus, number>>;
  plans: { planId: string; name: string; tenants: number }[];
  activeUsers: number;
  activeBarbers: number;
  appointmentsLast30Days: number;
  whatsappByStatus: Partial<Record<IntegrationStatus, number>>;
  whatsappFailuresLast7Days: number;
  latestTenants: TenantRow[];
}

export interface Plan {
  id: string;
  code: string;
  name: string;
  description: string | null;
  priceCents: number | null;
  maxBarbers: number | null;
  maxStaffUsers: number | null;
  whatsappEnabled: boolean;
  defaultPlan: boolean;
  active: boolean;
  tenants: number;
}

export interface PlanTerms {
  name: string;
  description: string | null;
  priceCents: number | null;
  maxBarbers: number | null;
  maxStaffUsers: number | null;
  whatsappEnabled: boolean;
}

export interface CurrentPlan {
  plan: PlanSummary | null;
  status: SubscriptionStatus | null;
  trialEndsAt: string | null;
  currentPeriodEnd: string | null;
  limits: Limits;
}

export interface CreateTenantInput {
  barbershopName: string;
  slug: string;
  phone: string;
  ownerName: string;
  email: string;
  planId: string | null;
  subscriptionStatus: SubscriptionStatus;
}

export interface SubscriptionInput {
  planId: string;
  status: SubscriptionStatus;
  trialEndsAt: string | null;
  currentPeriodEnd: string | null;
  notes: string | null;
}

// ---------------------------------------------------------------- consultas

const keys = {
  all: ["platform"] as const,
  overview: ["platform", "overview"] as const,
  tenants: (q: string, status: string, page: number) => ["platform", "tenants", q, status, page] as const,
  tenant: (id: string) => ["platform", "tenant", id] as const,
  users: (id: string) => ["platform", "tenant", id, "users"] as const,
  plans: ["platform", "plans"] as const,
};

export function useOverview() {
  return useQuery({ queryKey: keys.overview, queryFn: () => api<Overview>("/admin/overview") });
}

export function useTenants(q: string, status: TenantStatus | "ALL", page: number) {
  const params = new URLSearchParams({ page: String(page), size: "20" });
  if (q) params.set("q", q);
  if (status !== "ALL") params.set("status", status);
  return useQuery({
    queryKey: keys.tenants(q, status, page),
    queryFn: () => api<Page<TenantRow>>(`/admin/tenants?${params}`),
    placeholderData: keepPreviousData,
  });
}

export function useTenantDetail(id: string) {
  return useQuery({ queryKey: keys.tenant(id), queryFn: () => api<TenantDetail>(`/admin/tenants/${id}`) });
}

export function useTenantMembers(id: string) {
  return useQuery({ queryKey: keys.users(id), queryFn: () => api<TenantMember[]>(`/admin/tenants/${id}/users`) });
}

export function usePlans(enabled = true) {
  return useQuery({ queryKey: keys.plans, queryFn: () => api<Plan[]>("/admin/plans"), enabled });
}

export function useCurrentPlan(enabled = true) {
  return useQuery({ queryKey: ["plan"], queryFn: () => api<CurrentPlan>("/plan"), enabled });
}

// ---------------------------------------------------------------- ações

/** Ação sobre uma barbearia: atualiza o detalhe no cache e invalida listas e indicadores. */
function useTenantMutation<V>(id: string, fn: (v: V) => Promise<TenantDetail>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: (detail) => {
      qc.setQueryData(keys.tenant(id), detail);
      qc.invalidateQueries({ queryKey: ["platform", "tenants"] });
      qc.invalidateQueries({ queryKey: keys.overview });
      qc.invalidateQueries({ queryKey: keys.plans });
    },
  });
}

export function useCreateTenant() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: CreateTenantInput) => api<TenantDetail>("/admin/tenants", { method: "POST", body: input }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.all }),
  });
}

export function useUpdateTenantProfile(id: string) {
  return useTenantMutation(id, (profile: TenantProfileInput) =>
    api<TenantDetail>(`/admin/tenants/${id}`, { method: "PUT", body: profile }));
}

export function useBlockTenant(id: string) {
  return useTenantMutation(id, (reason: string) =>
    api<TenantDetail>(`/admin/tenants/${id}/block`, { method: "POST", body: { reason } }));
}

export function useActivateTenant(id: string) {
  return useTenantMutation(id, () => api<TenantDetail>(`/admin/tenants/${id}/activate`, { method: "POST", body: {} }));
}

export function useChangeSubscription(id: string) {
  return useTenantMutation(id, (input: SubscriptionInput) =>
    api<TenantDetail>(`/admin/tenants/${id}/subscription`, { method: "PUT", body: input }));
}

export function useSendOwnerAccess(id: string) {
  return useMutation({ mutationFn: () => api(`/admin/tenants/${id}/owner-access`, { method: "POST", body: {} }) });
}

export function useSavePlan() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: { id?: string; code?: string; terms: PlanTerms; active?: boolean }) =>
      input.id
        ? api<Plan>(`/admin/plans/${input.id}`, { method: "PUT", body: { terms: input.terms, active: input.active ?? true } })
        : api<Plan>("/admin/plans", { method: "POST", body: { code: input.code, terms: input.terms } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.all }),
  });
}

export function useMakeDefaultPlan() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<Plan>(`/admin/plans/${id}/default`, { method: "POST", body: {} }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.plans }),
  });
}

/** "2 de 5" ou "2 (sem limite)". */
export function usageText(used: number, max: number | null): string {
  return max == null ? `${used} (sem limite)` : `${used} de ${max}`;
}

export function limitText(max: number | null): string {
  return max == null ? "Sem limite" : String(max);
}
