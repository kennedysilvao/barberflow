"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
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

export interface TeamMember {
  id: string;
  userId: string;
  fullName: string;
  email: string;
  role: "OWNER" | "MANAGER" | "BARBER";
  status: "ACTIVE" | "DISABLED";
  createdAt: string;
}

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

export function useTeam() {
  return useQuery({ queryKey: ["team"], queryFn: () => api<TeamMember[]>("/team") });
}
