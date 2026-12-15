"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";

export type Permission =
  | "TENANT_SETTINGS_MANAGE"
  | "TEAM_VIEW"
  | "TEAM_MANAGE"
  | "BARBERS_MANAGE"
  | "SERVICES_MANAGE"
  | "APPOINTMENTS_MANAGE"
  | "APPOINTMENTS_OWN"
  | "CUSTOMERS_MANAGE"
  | "DASHBOARD_VIEW"
  | "REVENUE_VIEW"
  | "WHATSAPP_MANAGE"
  | "NOTIFICATIONS_MANAGE"
  | "CUSTOMER_DATA_ERASE";

export type TenantRole = "OWNER" | "MANAGER" | "BARBER";

export interface Me {
  user: { id: string; fullName: string; email: string };
  superAdmin: boolean;
  tenant: { id: string; slug: string; tradeName: string; role: TenantRole } | null;
  permissions: Permission[];
}

export const ROLE_LABEL: Record<TenantRole, string> = {
  OWNER: "Proprietário",
  MANAGER: "Gerente",
  BARBER: "Barbeiro",
};

export const ME_QUERY_KEY = ["me"] as const;

/** Usuário autenticado. Retorna null quando não há sessão (401). */
export function useMe() {
  return useQuery({
    queryKey: ME_QUERY_KEY,
    queryFn: async () => {
      try {
        return await api<Me>("/me");
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) return null;
        throw e;
      }
    },
    staleTime: 60_000,
    retry: false,
  });
}

export function can(me: Me | null | undefined, permission: Permission): boolean {
  return !!me?.permissions.includes(permission);
}

export interface LoginInput {
  email: string;
  password: string;
}

export interface RegisterInput {
  barbershopName: string;
  slug: string;
  phone?: string;
  ownerName: string;
  email: string;
  password: string;
  acceptTerms: boolean;
}

export function useLogin() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: LoginInput) => api<Me>("/auth/login", { method: "POST", body: input }),
    onSuccess: (me) => qc.setQueryData(ME_QUERY_KEY, me),
  });
}

export function useRegister() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: RegisterInput) => api<Me>("/auth/register", { method: "POST", body: input }),
    onSuccess: (me) => qc.setQueryData(ME_QUERY_KEY, me),
  });
}

export function useLogout() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => api("/auth/logout", { method: "POST" }),
    onSettled: () => {
      qc.setQueryData(ME_QUERY_KEY, null);
      qc.clear();
    },
  });
}
