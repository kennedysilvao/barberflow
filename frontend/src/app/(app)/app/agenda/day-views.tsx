"use client";

import { Globe } from "lucide-react";
import { STATUS_STYLE, StatusPill } from "@/components/appointments/status-pill";
import { BarberAvatar } from "@/components/barbers/barber-avatar";
import { Card } from "@/components/ui/card";
import type { Appointment } from "@/lib/appointments";
import type { Barber } from "@/lib/barbers";
import { formatMoney, timePart, toMinutes } from "@/lib/format";
import type { DayDto } from "@/lib/schedule";
import { cn } from "@/lib/utils";

const HOUR_HEIGHT = 64; // px por hora
const SNAP = 15; // minutos ao clicar num espaço vazio

/** Grade do dia: uma coluna por profissional, blocos posicionados pelo horário. */
export function DayGrid({ appointments, barbers, openHours, onSelect, onEmptyClick }: {
  appointments: Appointment[];
  barbers: Barber[];
  openHours: DayDto | null;
  onSelect: (id: string) => void;
  onEmptyClick: (barberId: string, time: string) => void;
}) {
  const visible = appointments.filter((a) => a.status !== "CANCELLED");
  const starts = [...visible.map((a) => toMinutes(timePart(a.startsAt))), openHours ? toMinutes(openHours.start) : 8 * 60];
  const ends = [...visible.map((a) => toMinutes(timePart(a.endsAt)) || 24 * 60), openHours ? toMinutes(openHours.end) : 20 * 60];
  const firstHour = Math.floor(Math.min(...starts) / 60);
  const lastHour = Math.min(24, Math.ceil(Math.max(...ends) / 60));
  const hours = Array.from({ length: lastHour - firstHour }, (_, i) => firstHour + i);
  const height = hours.length * HOUR_HEIGHT;
  const top = (minutes: number) => ((minutes - firstHour * 60) / 60) * HOUR_HEIGHT;

  const handleEmptyClick = (barberId: string, e: React.MouseEvent<HTMLDivElement>) => {
    const y = e.clientY - e.currentTarget.getBoundingClientRect().top;
    const minutes = firstHour * 60 + Math.floor(((y / HOUR_HEIGHT) * 60) / SNAP) * SNAP;
    const time = `${String(Math.floor(minutes / 60)).padStart(2, "0")}:${String(minutes % 60).padStart(2, "0")}`;
    onEmptyClick(barberId, time);
  };

  return (
    <Card className="overflow-x-auto py-0">
      <div className="min-w-fit">
        <div className="sticky top-0 z-10 flex border-b bg-card">
          <div className="w-14 shrink-0" />
          {barbers.map((b) => (
            <div key={b.id} className="flex min-w-44 flex-1 items-center gap-2 border-l px-3 py-2">
              <BarberAvatar name={b.name} photoUrl={b.photoUrl} className="size-7 text-xs" />
              <span className="truncate text-sm font-medium">{b.name}</span>
            </div>
          ))}
        </div>
        <div className="flex">
          <div className="relative w-14 shrink-0" style={{ height }}>
            {hours.map((h) => (
              <span key={h} className="absolute right-2 -translate-y-1/2 text-xs text-muted-foreground tabular-nums"
                style={{ top: top(h * 60) }}>
                {h > firstHour ? `${String(h).padStart(2, "0")}:00` : ""}
              </span>
            ))}
          </div>
          {barbers.map((b) => (
            <div key={b.id} className="relative min-w-44 flex-1 border-l" style={{ height }}>
              {openHours && (
                <div aria-hidden className="absolute inset-x-0 bg-muted/40"
                  style={{ top: 0, height: Math.max(0, top(toMinutes(openHours.start))) }} />
              )}
              {openHours && (
                <div aria-hidden className="absolute inset-x-0 bottom-0 bg-muted/40"
                  style={{ top: top(toMinutes(openHours.end)) }} />
              )}
              {hours.map((h) => (
                <div key={h} aria-hidden className="absolute inset-x-0 border-t border-dashed" style={{ top: top(h * 60) }} />
              ))}
              {/* Espaço vazio clicável para marcar nesse horário (atalho do mouse; o botão "Novo agendamento" é o caminho acessível). */}
              <div aria-hidden className="absolute inset-0 cursor-copy" onClick={(e) => handleEmptyClick(b.id, e)} />
              {visible.filter((a) => a.barber.id === b.id).map((a) => {
                const start = toMinutes(timePart(a.startsAt));
                const end = toMinutes(timePart(a.endsAt)) || 24 * 60;
                return (
                  <button key={a.id} type="button" onClick={() => onSelect(a.id)}
                    className={cn("absolute inset-x-1 overflow-hidden rounded-md border px-2 py-1 text-left text-xs shadow-xs focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none",
                      STATUS_STYLE[a.status])}
                    style={{ top: top(start) + 1, height: Math.max(22, top(end) - top(start) - 2) }}>
                    <span className="flex items-center gap-1 font-medium">
                      <span className="tabular-nums">{timePart(a.startsAt)}</span>
                      <span className="truncate">{a.customer.name}</span>
                      {a.source === "ONLINE" && <Globe className="ml-auto size-3 shrink-0" aria-label="Agendado online" />}
                    </span>
                    <span className="block truncate opacity-80">{a.serviceName}</span>
                  </button>
                );
              })}
            </div>
          ))}
        </div>
      </div>
    </Card>
  );
}

/** Lista do dia (celular e perfil barbeiro). */
export function DayList({ appointments, onSelect }: { appointments: Appointment[]; onSelect: (id: string) => void }) {
  if (appointments.length === 0) {
    return <p className="rounded-lg border border-dashed p-8 text-center text-sm text-muted-foreground">Nenhum agendamento neste dia.</p>;
  }
  return (
    <ul className="space-y-2">
      {appointments.map((a) => (
        <li key={a.id}>
          <button type="button" onClick={() => onSelect(a.id)}
            className={cn("flex w-full items-center gap-3 rounded-lg border bg-card p-3 text-left hover:bg-muted/50 focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none",
              a.status === "CANCELLED" && "opacity-60")}>
            <div className="w-14 shrink-0 text-center tabular-nums">
              <p className="font-semibold">{timePart(a.startsAt)}</p>
              <p className="text-xs text-muted-foreground">{timePart(a.endsAt)}</p>
            </div>
            <div className="min-w-0 flex-1">
              <p className={cn("truncate font-medium", a.status === "CANCELLED" && "line-through")}>{a.customer.name}</p>
              <p className="truncate text-sm text-muted-foreground">{a.serviceName} · {a.barber.name} · {formatMoney(a.priceCents)}</p>
            </div>
            <StatusPill status={a.status} className="shrink-0" />
          </button>
        </li>
      ))}
    </ul>
  );
}
