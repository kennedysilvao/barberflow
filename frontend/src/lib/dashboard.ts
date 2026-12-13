"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";

export interface Snapshot {
  today: string;
  todayCount: number;
  weekStart: string;
  weekEnd: string;
  weekCount: number;
  upcomingCount: number;
}

/** Valores em centavos ficam `null` para quem não pode ver o faturamento. */
export interface Totals {
  total: number;
  pending: number;
  confirmed: number;
  completed: number;
  cancelled: number;
  cancelledByCustomer: number;
  cancelledByStaff: number;
  noShow: number;
  online: number;
  staff: number;
  revenueCents: number | null;
  averageTicketCents: number | null;
}

export interface DayPoint {
  date: string;
  total: number;
  completed: number;
  cancelled: number;
  revenueCents: number | null;
}

export interface ServiceRow {
  serviceId: string;
  name: string;
  booked: number;
  completed: number;
  revenueCents: number | null;
}

export interface BarberRow {
  barberId: string;
  name: string;
  active: boolean;
  booked: number;
  completed: number;
  cancelled: number;
  noShow: number;
  revenueCents: number | null;
}

export interface Dashboard {
  from: string;
  to: string;
  timezone: string;
  revenueVisible: boolean;
  snapshot: Snapshot;
  totals: Totals;
  daily: DayPoint[];
  services: ServiceRow[];
  barbers: BarberRow[];
}

export type ReportType = "APPOINTMENTS" | "BARBERS" | "SERVICES";

export const REPORTS: { type: ReportType; label: string; description: string }[] = [
  { type: "APPOINTMENTS", label: "Agendamentos", description: "Um agendamento por linha: data, cliente, barbeiro, serviço e status." },
  { type: "BARBERS", label: "Barbeiros", description: "Totais por barbeiro no período." },
  { type: "SERVICES", label: "Serviços", description: "Totais por serviço no período." },
];

export function useDashboard(from: string, to: string, enabled = true) {
  return useQuery({
    queryKey: ["dashboard", from, to],
    queryFn: () => api<Dashboard>(`/dashboard?from=${from}&to=${to}`),
    enabled: enabled && !!from && !!to,
    placeholderData: keepPreviousData,
  });
}

/** Baixa o relatório CSV (a sessão vai no cookie; erros viram ApiError). */
export async function downloadReport(type: ReportType, from: string, to: string): Promise<void> {
  const res = await fetch(`/api/dashboard/report?type=${type}&from=${from}&to=${to}`, {
    credentials: "same-origin",
    cache: "no-store",
  });
  if (!res.ok) {
    let body: { code?: string; detail?: string } | null = null;
    try {
      body = await res.json();
    } catch {
      // sem corpo
    }
    throw new ApiError(res.status, body?.code ?? `HTTP_${res.status}`, body?.detail ?? "Não foi possível gerar o relatório.");
  }
  const blob = await res.blob();
  const disposition = res.headers.get("content-disposition") ?? "";
  const filename = /filename="?([^";]+)"?/.exec(disposition)?.[1] ?? `relatorio-${from}-a-${to}.csv`;
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

// ---------------------------------------------------------------- períodos

export type PeriodPreset = "today" | "week" | "month" | "lastMonth" | "last30" | "custom";

export const PRESETS: { key: PeriodPreset; label: string }[] = [
  { key: "today", label: "Hoje" },
  { key: "week", label: "Esta semana" },
  { key: "month", label: "Este mês" },
  { key: "lastMonth", label: "Mês passado" },
  { key: "last30", label: "Últimos 30 dias" },
  { key: "custom", label: "Personalizado" },
];

/** Data local "yyyy-MM-dd". */
export function isoDate(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${y}-${m}-${day}`;
}

export function parseIsoDate(value: string): Date {
  const [y, m, d] = value.split("-").map(Number);
  return new Date(y, m - 1, d);
}

/** Intervalo do preset a partir de "hoje" (data da barbearia, vinda da API). */
export function presetRange(preset: Exclude<PeriodPreset, "custom">, today: string): { from: string; to: string } {
  const t = parseIsoDate(today);
  switch (preset) {
    case "today":
      return { from: today, to: today };
    case "week": {
      const monday = new Date(t);
      monday.setDate(t.getDate() - ((t.getDay() + 6) % 7));
      const sunday = new Date(monday);
      sunday.setDate(monday.getDate() + 6);
      return { from: isoDate(monday), to: isoDate(sunday) };
    }
    case "month":
      return { from: isoDate(new Date(t.getFullYear(), t.getMonth(), 1)), to: isoDate(new Date(t.getFullYear(), t.getMonth() + 1, 0)) };
    case "lastMonth":
      return { from: isoDate(new Date(t.getFullYear(), t.getMonth() - 1, 1)), to: isoDate(new Date(t.getFullYear(), t.getMonth(), 0)) };
    case "last30": {
      const start = new Date(t);
      start.setDate(t.getDate() - 29);
      return { from: isoDate(start), to: today };
    }
  }
}

const shortDate = new Intl.DateTimeFormat("pt-BR", { day: "2-digit", month: "2-digit" });
const longDate = new Intl.DateTimeFormat("pt-BR", { weekday: "short", day: "2-digit", month: "2-digit", year: "numeric" });

export function formatShortDate(value: string): string {
  return shortDate.format(parseIsoDate(value));
}

export function formatLongDate(value: string): string {
  return longDate.format(parseIsoDate(value));
}

export function percent(part: number, total: number): string {
  if (total === 0) return "—";
  return `${Math.round((part / total) * 100)}%`;
}
