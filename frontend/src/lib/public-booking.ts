"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import type { AppointmentStatus } from "@/lib/appointments";

export interface PublicService {
  id: string;
  name: string;
  description: string | null;
  priceCents: number;
  durationMinutes: number;
  barberIds: string[];
}

export interface PublicBarber {
  id: string;
  name: string;
  bio: string | null;
  photoUrl: string | null;
}

export interface PublicBarbershop {
  slug: string;
  name: string;
  description: string | null;
  logoUrl: string | null;
  phone: string | null;
  whatsapp: string | null;
  address: {
    street: string | null;
    number: string | null;
    complement: string | null;
    district: string | null;
    city: string | null;
    state: string | null;
  };
  timezone: string;
  /** Hoje no fuso da barbearia. */
  today: string;
  policy: {
    minAdvanceMinutes: number;
    maxDaysAhead: number;
    cancellationMinHours: number;
    autoConfirm: boolean;
    slotIntervalMinutes: number;
  };
  businessHours: { weekday: number; start: string; end: string }[];
  services: PublicService[];
  barbers: PublicBarber[];
}

export interface BookingInput {
  serviceId: string;
  barberId: string | null;
  date: string;
  time: string;
  name: string;
  phone: string;
  /** Para onde vão a confirmação, os lembretes e os demais avisos deste agendamento. */
  email: string;
  notes: string | null;
  requestId: string;
}

export interface CustomerBooking {
  barbershopName: string;
  barbershopSlug: string;
  serviceName: string;
  barberName: string;
  startsAt: string;
  endsAt: string;
  priceCents: number;
  status: AppointmentStatus;
  cancellationDeadline: string;
  canCancel: boolean;
  customerName: string;
}

export interface Confirmation {
  booking: CustomerBooking;
  manageToken: string;
}

export function usePublicBarbershop(slug: string) {
  return useQuery({
    queryKey: ["public", slug],
    queryFn: () => api<PublicBarbershop>(`/public/barbershops/${encodeURIComponent(slug)}`),
    retry: false,
    staleTime: 60_000,
  });
}

export function usePublicAvailability(slug: string, serviceId: string | null, barberId: string | null, date: string | null) {
  const params = new URLSearchParams();
  if (serviceId) params.set("serviceId", serviceId);
  if (barberId) params.set("barberId", barberId);
  if (date) params.set("date", date);
  return useQuery({
    queryKey: ["public", slug, "availability", serviceId, barberId, date],
    queryFn: () => api<{ date: string; times: string[] }>(
      `/public/barbershops/${encodeURIComponent(slug)}/availability?${params}`),
    enabled: !!serviceId && !!date,
    refetchInterval: 60_000,
  });
}

export function useBookOnline(slug: string) {
  return useMutation({
    mutationFn: (input: BookingInput) => api<Confirmation>(
      `/public/barbershops/${encodeURIComponent(slug)}/appointments`, { method: "POST", body: input }),
  });
}

/** O token vai no corpo (POST), nunca na URL da API. */
export function useManageLookup(token: string | null) {
  return useQuery({
    queryKey: ["public", "manage", token],
    queryFn: () => api<CustomerBooking>("/public/appointments/lookup", { method: "POST", body: { token } }),
    enabled: !!token,
    retry: false,
  });
}

export function useCancelBooking() {
  return useMutation({
    mutationFn: ({ token, reason }: { token: string; reason: string | null }) =>
      api<CustomerBooking>("/public/appointments/cancel", { method: "POST", body: { token, reason } }),
  });
}

/** Pedido de exclusão dos dados pessoais à barbearia (LGPD). */
export function useRequestDataDeletion() {
  return useMutation({
    mutationFn: (token: string) =>
      api<void>("/public/appointments/data-deletion", { method: "POST", body: { token } }),
  });
}

/** Link de gestão do cliente: o token fica no fragmento (#), que o navegador não envia ao servidor. */
export function manageLink(token: string): string {
  return `${window.location.origin}/agendamento#${token}`;
}
