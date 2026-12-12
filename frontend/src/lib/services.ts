"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";

export type ServiceStatus = "ACTIVE" | "INACTIVE";

export interface Service {
  id: string;
  name: string;
  description: string | null;
  priceCents: number;
  durationMinutes: number;
  status: ServiceStatus;
  barberIds: string[];
  createdAt: string;
}

export interface ServiceInput {
  name: string;
  description: string | null;
  priceCents: number;
  durationMinutes: number;
  barberIds: string[];
}

export function useServices() {
  return useQuery({ queryKey: ["services"], queryFn: () => api<Service[]>("/services") });
}

function useServiceMutation<TInput>(fn: (input: TInput) => Promise<Service>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["services"] });
      // A lista de serviços de cada barbeiro também muda.
      qc.invalidateQueries({ queryKey: ["barbers"] });
    },
  });
}

export function useCreateService() {
  return useServiceMutation((input: ServiceInput) => api<Service>("/services", { method: "POST", body: input }));
}

export function useUpdateService() {
  return useServiceMutation(({ id, ...input }: ServiceInput & { id: string }) =>
    api<Service>(`/services/${id}`, { method: "PUT", body: input }),
  );
}

export function useServiceStatus() {
  return useServiceMutation(({ id, status }: { id: string; status: ServiceStatus }) =>
    api<Service>(`/services/${id}/status`, { method: "PUT", body: { status } }),
  );
}
