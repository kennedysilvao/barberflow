"use client";

import { useMemo, useState } from "react";
import { CalendarDays, ChevronLeft, ChevronRight, LayoutGrid, List, Plus } from "lucide-react";
import { PageHeader } from "@/components/app-shell/page-header";
import { AppointmentDialog, type AppointmentDefaults } from "@/components/appointments/appointment-dialog";
import { AppointmentSheet } from "@/components/appointments/appointment-sheet";
import { EmptyState } from "@/components/feedback/empty-state";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { type Appointment, useAppointments } from "@/lib/appointments";
import { can, useMe } from "@/lib/auth";
import { useBarbers } from "@/lib/barbers";
import { addDaysIso, formatDayLong, isoWeekday, todayIso, WEEKDAYS } from "@/lib/format";
import { useBusinessHours } from "@/lib/schedule";
import { DayGrid, DayList } from "./day-views";

const ALL = "ALL";

export default function AgendaPage() {
  const { data: me } = useMe();
  const canManage = can(me, "APPOINTMENTS_MANAGE");
  const [date, setDate] = useState(todayIso);
  const [barberFilter, setBarberFilter] = useState(ALL);
  const [view, setView] = useState<"grid" | "list">("grid");
  const [selected, setSelected] = useState<string | null>(null);
  const [creating, setCreating] = useState<AppointmentDefaults | null>(null);
  const [rescheduling, setRescheduling] = useState<Appointment | null>(null);

  const { data: appointments, isPending, isError } = useAppointments(date, date, barberFilter === ALL ? null : barberFilter);
  const { data: barbers } = useBarbers();
  const { data: hours } = useBusinessHours();

  const weekday = WEEKDAYS[isoWeekday(date) - 1]!.key;
  const openHours = hours?.days.find((d) => d.weekday === weekday) ?? null;

  /** Colunas da grade: barbeiros ativos (ou o filtrado) e quem tiver agendamento no dia. */
  const columns = useMemo(() => {
    const withAppointments = new Set((appointments ?? []).map((a) => a.barber.id));
    return (barbers ?? []).filter((b) =>
      (barberFilter === ALL || b.id === barberFilter) && (b.status === "ACTIVE" || withAppointments.has(b.id)));
  }, [barbers, appointments, barberFilter]);

  const counts = useMemo(() => {
    const list = appointments ?? [];
    return {
      total: list.filter((a) => a.status !== "CANCELLED").length,
      pending: list.filter((a) => a.status === "PENDING").length,
    };
  }, [appointments]);

  const isToday = date === todayIso();
  const newButton = canManage && (
    <Button onClick={() => setCreating({ date })}><Plus aria-hidden /> Novo agendamento</Button>
  );

  return (
    <div className="max-w-7xl">
      <PageHeader title="Agenda" description={canManage ? "Agendamentos de todos os profissionais." : "Seus atendimentos."}
        actions={newButton} />

      <div className="mb-4 flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
        <div className="flex flex-wrap items-center gap-2">
          <Button variant="outline" size="icon" aria-label="Dia anterior" onClick={() => setDate((d) => addDaysIso(d, -1))}>
            <ChevronLeft aria-hidden />
          </Button>
          <Button variant="outline" onClick={() => setDate(todayIso())} disabled={isToday}>Hoje</Button>
          <Button variant="outline" size="icon" aria-label="Próximo dia" onClick={() => setDate((d) => addDaysIso(d, 1))}>
            <ChevronRight aria-hidden />
          </Button>
          <Input type="date" value={date} onChange={(e) => e.target.value && setDate(e.target.value)}
            aria-label="Escolher data" className="h-9 w-40" />
          <h2 className="ml-1 text-base font-medium first-letter:uppercase" aria-live="polite">{formatDayLong(date)}</h2>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {canManage && (
            <Select value={barberFilter} onValueChange={setBarberFilter}>
              <SelectTrigger className="h-9 w-48" aria-label="Filtrar por profissional"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value={ALL}>Todos os profissionais</SelectItem>
                {(barbers ?? []).map((b) => <SelectItem key={b.id} value={b.id}>{b.name}</SelectItem>)}
              </SelectContent>
            </Select>
          )}
          {canManage && (
            <div className="hidden rounded-md border p-0.5 md:flex" role="group" aria-label="Visualização">
              <Button size="sm" variant={view === "grid" ? "secondary" : "ghost"} aria-pressed={view === "grid"}
                onClick={() => setView("grid")}><LayoutGrid aria-hidden /> Grade</Button>
              <Button size="sm" variant={view === "list" ? "secondary" : "ghost"} aria-pressed={view === "list"}
                onClick={() => setView("list")}><List aria-hidden /> Lista</Button>
            </div>
          )}
        </div>
      </div>

      {appointments && (
        <p className="mb-3 text-sm text-muted-foreground">
          {counts.total === 0 ? "Nenhum agendamento" : `${counts.total} agendamento${counts.total > 1 ? "s" : ""}`}
          {counts.pending > 0 && <span className="font-medium text-amber-700 dark:text-amber-300"> · {counts.pending} aguardando confirmação</span>}
          {!openHours && " · barbearia fechada neste dia"}
        </p>
      )}

      {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar a agenda.</AlertDescription></Alert>}
      {isPending && <Skeleton className="h-96 w-full" />}

      {appointments && (
        canManage && view === "grid" ? (
          <>
            <div className="hidden md:block">
              {columns.length === 0 ? (
                <EmptyState icon={CalendarDays} title="Nenhum profissional ativo"
                  description="Cadastre barbeiros e defina a jornada para começar a agendar." />
              ) : (
                <DayGrid appointments={appointments} barbers={columns} openHours={openHours}
                  onSelect={setSelected}
                  onEmptyClick={(barberId, time) => setCreating({ date, barberId, time })} />
              )}
            </div>
            <div className="md:hidden"><DayList appointments={appointments} onSelect={setSelected} /></div>
          </>
        ) : (
          <DayList appointments={appointments} onSelect={setSelected} />
        )
      )}

      <AppointmentSheet appointmentId={selected} onOpenChange={(o) => !o && setSelected(null)} canManage={canManage}
        onReschedule={(a) => { setSelected(null); setRescheduling(a); }} />
      <AppointmentDialog open={!!creating} onOpenChange={(o) => !o && setCreating(null)} defaults={creating ?? undefined} />
      <AppointmentDialog open={!!rescheduling} onOpenChange={(o) => !o && setRescheduling(null)}
        appointment={rescheduling ?? undefined} />
    </div>
  );
}
