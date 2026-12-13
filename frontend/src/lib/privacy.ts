"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";

export type DeletionStatus = "PENDING" | "COMPLETED" | "REJECTED";

export interface DeletionRequest {
  id: string;
  customerId: string;
  customerName: string | null;
  customerAnonymized: boolean;
  source: "CUSTOMER_LINK" | "STAFF";
  status: DeletionStatus;
  requestedAt: string;
  resolvedAt: string | null;
  resolutionNote: string | null;
}

export const DELETION_STATUS_LABEL: Record<DeletionStatus, string> = {
  PENDING: "Aguardando resposta",
  COMPLETED: "Dados excluídos",
  REJECTED: "Recusada",
};

export const DELETION_SOURCE_LABEL: Record<DeletionRequest["source"], string> = {
  CUSTOMER_LINK: "Pelo link do agendamento",
  STAFF: "Pela barbearia",
};

const keys = { all: ["privacy"] as const, list: (status?: DeletionStatus) => ["privacy", status ?? "all"] as const };

export function useDeletionRequests(status?: DeletionStatus, enabled = true) {
  return useQuery({
    queryKey: keys.list(status),
    queryFn: () => api<DeletionRequest[]>(`/privacy/requests${status ? `?status=${status}` : ""}`),
    enabled,
  });
}

function useInvalidating<T>(fn: (input: T) => Promise<DeletionRequest>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: keys.all });
      qc.invalidateQueries({ queryKey: ["customers"] });
      qc.invalidateQueries({ queryKey: ["appointments"] });
    },
  });
}

/** Exclui os dados pessoais do cliente (irreversível). */
export function useAnonymizeCustomer() {
  return useInvalidating((customerId: string) =>
    api<DeletionRequest>(`/privacy/customers/${customerId}/anonymize`, { method: "POST" }));
}

export function useRejectDeletion() {
  return useInvalidating(({ id, reason }: { id: string; reason: string }) =>
    api<DeletionRequest>(`/privacy/requests/${id}/reject`, { method: "POST", body: { reason } }));
}
