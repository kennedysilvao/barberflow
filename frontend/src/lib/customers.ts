"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";

export interface Customer {
  id: string;
  name: string;
  /** Nulo depois da exclusão dos dados (LGPD). */
  phone: string | null;
  email: string | null;
  birthDate: string | null;
  notes: string | null;
  whatsappOptIn: boolean;
  whatsappOptInAt: string | null;
  whatsappOptInSource: "ONLINE_BOOKING" | "STAFF" | null;
  createdAt: string;
  anonymizedAt: string | null;
}

export interface CustomerInput {
  name: string;
  phone: string;
  email: string | null;
  birthDate: string | null;
  notes: string | null;
  whatsappOptIn: boolean;
}

export interface CustomerPage {
  items: Customer[];
  page: number;
  size: number;
  total: number;
}

const keys = {
  all: ["customers"] as const,
  search: (q: string, page: number, size: number) => ["customers", "search", q, page, size] as const,
  one: (id: string) => ["customers", id] as const,
};

export function useCustomers(q: string, page = 0, size = 20) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (q.trim()) params.set("q", q.trim());
  return useQuery({
    queryKey: keys.search(q.trim(), page, size),
    queryFn: () => api<CustomerPage>(`/customers?${params}`),
    placeholderData: keepPreviousData,
  });
}

export function useCustomer(id: string) {
  return useQuery({ queryKey: keys.one(id), queryFn: () => api<Customer>(`/customers/${id}`) });
}

function useCustomerMutation<TInput>(fn: (input: TInput) => Promise<Customer>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: (customer) => {
      qc.invalidateQueries({ queryKey: keys.all });
      qc.setQueryData(keys.one(customer.id), customer);
      // Nome/telefone aparecem nos agendamentos.
      qc.invalidateQueries({ queryKey: ["appointments"] });
    },
  });
}

export function useCreateCustomer() {
  return useCustomerMutation((input: CustomerInput) => api<Customer>("/customers", { method: "POST", body: input }));
}

export function useUpdateCustomer() {
  return useCustomerMutation(({ id, ...input }: CustomerInput & { id: string }) =>
    api<Customer>(`/customers/${id}`, { method: "PUT", body: input }));
}
