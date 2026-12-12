"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, apiUpload } from "@/lib/api";
import type { Week } from "@/lib/schedule";

export type BarberStatus = "ACTIVE" | "INACTIVE";

export interface Barber {
  id: string;
  name: string;
  phone: string;
  email: string | null;
  bio: string | null;
  photoUrl: string | null;
  status: BarberStatus;
  member: { id: string; fullName: string; email: string } | null;
  createdAt: string;
}

export interface BarberInput {
  name: string;
  phone: string;
  email: string | null;
  bio: string | null;
  memberId: string | null;
}

export interface TimeOff {
  id: string;
  startsAt: string;
  endsAt: string;
  reason: string | null;
}

export interface TimeOffInput {
  startsAt: string;
  endsAt: string;
  reason: string | null;
}

const keys = {
  all: ["barbers"] as const,
  one: (id: string) => ["barbers", id] as const,
  schedule: (id: string) => ["barbers", id, "schedule"] as const,
  timeOff: (id: string) => ["barbers", id, "time-off"] as const,
  services: (id: string) => ["barbers", id, "services"] as const,
};

export function useBarbers() {
  return useQuery({ queryKey: keys.all, queryFn: () => api<Barber[]>("/barbers") });
}

export function useBarber(id: string) {
  return useQuery({ queryKey: keys.one(id), queryFn: () => api<Barber>(`/barbers/${id}`) });
}

function useBarberMutation<TInput>(fn: (input: TInput) => Promise<Barber>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: (barber) => {
      qc.setQueryData(keys.one(barber.id), barber);
      qc.invalidateQueries({ queryKey: keys.all, exact: true });
    },
  });
}

export function useCreateBarber() {
  return useBarberMutation((input: BarberInput) => api<Barber>("/barbers", { method: "POST", body: input }));
}

export function useUpdateBarber(id: string) {
  return useBarberMutation((input: BarberInput) => api<Barber>(`/barbers/${id}`, { method: "PUT", body: input }));
}

export function useBarberStatus(id: string) {
  return useBarberMutation((status: BarberStatus) =>
    api<Barber>(`/barbers/${id}/status`, { method: "PUT", body: { status } }),
  );
}

export function useBarberPhoto(id: string) {
  return {
    upload: useBarberMutation((file: File) => apiUpload<Barber>(`/barbers/${id}/photo`, file)),
    remove: useBarberMutation(() => api<Barber>(`/barbers/${id}/photo`, { method: "DELETE" })),
  };
}

export function useBarberSchedule(id: string) {
  return useQuery({ queryKey: keys.schedule(id), queryFn: () => api<Week>(`/barbers/${id}/schedule`) });
}

export function useSaveBarberSchedule(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (week: Week) => api<Week>(`/barbers/${id}/schedule`, { method: "PUT", body: week }),
    onSuccess: (week) => qc.setQueryData(keys.schedule(id), week),
  });
}

export function useTimeOff(id: string) {
  return useQuery({ queryKey: keys.timeOff(id), queryFn: () => api<TimeOff[]>(`/barbers/${id}/time-off`) });
}

export function useAddTimeOff(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: TimeOffInput) => api<TimeOff>(`/barbers/${id}/time-off`, { method: "POST", body: input }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.timeOff(id) }),
  });
}

export function useRemoveTimeOff(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (timeOffId: string) => api(`/barbers/${id}/time-off/${timeOffId}`, { method: "DELETE" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.timeOff(id) }),
  });
}

export function useBarberServices(id: string) {
  return useQuery({
    queryKey: keys.services(id),
    queryFn: () => api<{ serviceIds: string[] }>(`/barbers/${id}/services`),
  });
}

export function useSaveBarberServices(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (serviceIds: string[]) =>
      api<{ serviceIds: string[] }>(`/barbers/${id}/services`, { method: "PUT", body: { serviceIds } }),
    onSuccess: (data) => {
      qc.setQueryData(keys.services(id), data);
      qc.invalidateQueries({ queryKey: ["services"] });
    },
  });
}
