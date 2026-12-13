"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";

export type AppointmentStatus = "PENDING" | "CONFIRMED" | "COMPLETED" | "CANCELLED" | "NO_SHOW";
export type AppointmentSource = "STAFF" | "ONLINE";

export interface Appointment {
  id: string;
  status: AppointmentStatus;
  source: AppointmentSource;
  /** Hora local da barbearia, sem fuso: "2027-01-10T09:00:00". */
  startsAt: string;
  endsAt: string;
  serviceId: string;
  serviceName: string;
  priceCents: number;
  durationMinutes: number;
  notes: string | null;
  customer: { id: string; name: string; phone: string | null };
  barber: { id: string; name: string; photoUrl: string | null };
  cancellationReason: string | null;
  cancelledBy: "STAFF" | "CUSTOMER" | null;
  createdAt: string;
}

export interface HistoryEntry {
  event: "CREATED" | "STATUS_CHANGED" | "RESCHEDULED" | "UPDATED";
  fromStatus: AppointmentStatus | null;
  toStatus: AppointmentStatus;
  previousStartsAt: string | null;
  previousBarberId: string | null;
  actor: "STAFF" | "CUSTOMER";
  reason: string | null;
  at: string;
}

export interface AppointmentDetail {
  appointment: Appointment;
  customerNotes: string | null;
  history: HistoryEntry[];
}

export interface Slot {
  time: string;
  barberIds: string[];
}

export interface CreateAppointmentInput {
  customerId: string;
  serviceId: string;
  barberId: string | null;
  date: string;
  time: string;
  notes: string | null;
  idempotencyKey: string;
}

export interface ChangeAppointmentInput {
  id: string;
  serviceId: string;
  barberId: string;
  date: string;
  time: string;
  notes: string | null;
}

export const STATUS_LABEL: Record<AppointmentStatus, string> = {
  PENDING: "Pendente",
  CONFIRMED: "Confirmado",
  COMPLETED: "Concluído",
  CANCELLED: "Cancelado",
  NO_SHOW: "Não compareceu",
};

/** Status que ocupam a agenda (mesma regra do backend). */
export const OCCUPYING: AppointmentStatus[] = ["PENDING", "CONFIRMED", "COMPLETED"];

const keys = {
  all: ["appointments"] as const,
  range: (from: string, to: string, barberId: string | null) => ["appointments", "range", from, to, barberId] as const,
  one: (id: string) => ["appointments", "detail", id] as const,
  availability: (serviceId: string, barberId: string | null, date: string, ignore: string | null) =>
    ["appointments", "availability", serviceId, barberId, date, ignore] as const,
  customer: (id: string) => ["appointments", "customer", id] as const,
};

export function useAppointments(from: string, to: string, barberId: string | null) {
  const params = new URLSearchParams({ from, to });
  if (barberId) params.set("barberId", barberId);
  return useQuery({
    queryKey: keys.range(from, to, barberId),
    queryFn: () => api<Appointment[]>(`/appointments?${params}`),
    refetchInterval: 60_000,
  });
}

export function useAppointment(id: string | null) {
  return useQuery({
    queryKey: keys.one(id ?? ""),
    queryFn: () => api<AppointmentDetail>(`/appointments/${id}`),
    enabled: !!id,
  });
}

export function useStaffAvailability(serviceId: string | null, barberId: string | null, date: string | null,
                                     ignoreAppointmentId: string | null = null) {
  const params = new URLSearchParams();
  if (serviceId) params.set("serviceId", serviceId);
  if (barberId) params.set("barberId", barberId);
  if (date) params.set("date", date);
  if (ignoreAppointmentId) params.set("ignoreAppointmentId", ignoreAppointmentId);
  return useQuery({
    queryKey: keys.availability(serviceId ?? "", barberId, date ?? "", ignoreAppointmentId),
    queryFn: () => api<Slot[]>(`/appointments/availability?${params}`),
    enabled: !!serviceId && !!date,
  });
}

export function useCustomerHistory(customerId: string) {
  return useQuery({
    queryKey: keys.customer(customerId),
    queryFn: () => api<Appointment[]>(`/customers/${customerId}/appointments`),
  });
}

function useAppointmentMutation<TInput>(fn: (input: TInput) => Promise<Appointment>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSettled: () => qc.invalidateQueries({ queryKey: keys.all }),
  });
}

export function useCreateAppointment() {
  return useAppointmentMutation((input: CreateAppointmentInput) =>
    api<Appointment>("/appointments", { method: "POST", body: input }));
}

export function useChangeAppointment() {
  return useAppointmentMutation(({ id, ...input }: ChangeAppointmentInput) =>
    api<Appointment>(`/appointments/${id}`, { method: "PUT", body: input }));
}

export function useAppointmentStatus() {
  return useAppointmentMutation(({ id, status, reason }: { id: string; status: AppointmentStatus; reason?: string | null }) =>
    api<Appointment>(`/appointments/${id}/status`, { method: "POST", body: { status, reason: reason ?? null } }));
}
