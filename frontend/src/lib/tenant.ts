"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, apiUpload } from "@/lib/api";
import { ME_QUERY_KEY } from "@/lib/auth";

export interface Tenant {
  id: string;
  slug: string;
  tradeName: string;
  legalName: string | null;
  cnpj: string | null;
  phone: string | null;
  whatsapp: string | null;
  email: string | null;
  addressStreet: string | null;
  addressNumber: string | null;
  addressComplement: string | null;
  addressDistrict: string | null;
  city: string | null;
  state: string | null;
  postalCode: string | null;
  logoUrl: string | null;
  description: string | null;
  timezone: string;
  status: "ACTIVE" | "BLOCKED" | "CANCELLED";
  createdAt: string;
}

export type TenantProfileInput = Omit<Tenant, "id" | "slug" | "logoUrl" | "timezone" | "status" | "createdAt">;

export function useTenant() {
  return useQuery({ queryKey: ["tenant"], queryFn: () => api<Tenant>("/tenant") });
}

export function useUpdateTenant() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: TenantProfileInput) => api<Tenant>("/tenant", { method: "PUT", body: input }),
    onSuccess: (tenant) => {
      qc.setQueryData(["tenant"], tenant);
      qc.invalidateQueries({ queryKey: ME_QUERY_KEY });
    },
  });
}

export interface TenantSettings {
  autoConfirmAppointments: boolean;
  minAdvanceMinutes: number;
  maxDaysAhead: number;
  cancellationMinHours: number;
  slotIntervalMinutes: number;
  managerCanManageBarbers: boolean;
  managerCanViewRevenue: boolean;
  timezone: string;
  availableTimezones: string[];
}

export type TenantSettingsInput = Omit<TenantSettings, "availableTimezones">;

export function useTenantSettings() {
  return useQuery({ queryKey: ["tenant", "settings"], queryFn: () => api<TenantSettings>("/tenant/settings") });
}

export function useUpdateTenantSettings() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: TenantSettingsInput) => api<TenantSettings>("/tenant/settings", { method: "PUT", body: input }),
    onSuccess: (settings) => {
      qc.setQueryData(["tenant", "settings"], settings);
      qc.invalidateQueries({ queryKey: ["tenant"], exact: true });
      // A permissão do gerente sobre barbeiros depende desta configuração.
      qc.invalidateQueries({ queryKey: ME_QUERY_KEY });
    },
  });
}

export function useTenantLogo() {
  const qc = useQueryClient();
  const onSuccess = (tenant: Tenant) => qc.setQueryData(["tenant"], tenant);
  return {
    upload: useMutation({ mutationFn: (file: File) => apiUpload<Tenant>("/tenant/logo", file), onSuccess }),
    remove: useMutation({ mutationFn: () => api<Tenant>("/tenant/logo", { method: "DELETE" }), onSuccess }),
  };
}
