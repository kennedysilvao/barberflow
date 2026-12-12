"use client";

import { useState } from "react";
import { CalendarClock, Check, Globe, Loader2, Phone, Scissors, UserX, X } from "lucide-react";
import { toast } from "sonner";
import { StatusPill } from "@/components/appointments/status-pill";
import { BarberAvatar } from "@/components/barbers/barber-avatar";
import { Alert, AlertDescription } from "@/components/ui/alert";
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Skeleton } from "@/components/ui/skeleton";
import { Textarea } from "@/components/ui/textarea";
import { ApiError } from "@/lib/api";
import {
  type Appointment,
  type AppointmentStatus,
  type HistoryEntry,
  STATUS_LABEL,
  useAppointment,
  useAppointmentStatus,
} from "@/lib/appointments";
import { useNow } from "@/lib/use-now";
import { datePart, formatDayLong, formatDuration, formatLocalDateTime, formatMoney, formatPhone, timePart } from "@/lib/format";

/** Detalhes do agendamento com as ações permitidas para o status e o perfil. */
export function AppointmentSheet({ appointmentId, onOpenChange, canManage, onReschedule }: {
  appointmentId: string | null;
  onOpenChange: (open: boolean) => void;
  canManage: boolean;
  onReschedule: (appointment: Appointment) => void;
}) {
  const { data, isPending, isError } = useAppointment(appointmentId);
  const status = useAppointmentStatus();
  const [cancelling, setCancelling] = useState(false);
  const [reason, setReason] = useState("");

  const a = data?.appointment;
  const now = useNow();
  const started = !!a && now > 0 && new Date(a.startsAt).getTime() <= now;

  const changeStatus = async (target: AppointmentStatus, why?: string) => {
    if (!a) return;
    try {
      await status.mutateAsync({ id: a.id, status: target, reason: why ?? null });
      toast.success(`Agendamento: ${STATUS_LABEL[target].toLowerCase()}.`);
      setCancelling(false);
      setReason("");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível alterar o agendamento.");
    }
  };

  return (
    <Sheet open={!!appointmentId} onOpenChange={onOpenChange}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-md">
        <SheetHeader>
          <SheetTitle>{a ? a.customer.name : "Agendamento"}</SheetTitle>
          <SheetDescription>{a ? `${formatDayLong(datePart(a.startsAt))}, ${timePart(a.startsAt)}–${timePart(a.endsAt)}` : " "}</SheetDescription>
        </SheetHeader>

        <div className="space-y-5 px-4 pb-6">
          {isPending && <Skeleton className="h-64 w-full" />}
          {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar o agendamento.</AlertDescription></Alert>}
          {a && data && (
            <>
              <div className="flex flex-wrap items-center gap-2">
                <StatusPill status={a.status} />
                {a.source === "ONLINE" && (
                  <span className="inline-flex items-center gap-1 text-xs text-muted-foreground"><Globe className="size-3.5" aria-hidden /> Agendado online</span>
                )}
              </div>

              <dl className="space-y-3 text-sm">
                <Row icon={Scissors} label="Serviço">
                  {a.serviceName} · {formatDuration(a.durationMinutes)} · {formatMoney(a.priceCents)}
                </Row>
                <Row icon={Phone} label="Telefone">
                  <a href={`tel:+${a.customer.phone}`} className="underline-offset-4 hover:underline">{formatPhone(a.customer.phone)}</a>
                </Row>
                <div className="flex items-center gap-3">
                  <BarberAvatar name={a.barber.name} photoUrl={a.barber.photoUrl} className="size-8 text-xs" />
                  <div><dt className="sr-only">Profissional</dt><dd>{a.barber.name}</dd></div>
                </div>
              </dl>

              {(data.customerNotes || a.notes) && (
                <div className="space-y-2 rounded-lg bg-muted/60 p-3 text-sm">
                  {data.customerNotes && <p><span className="font-medium">Sobre o cliente: </span>{data.customerNotes}</p>}
                  {a.notes && <p><span className="font-medium">Neste agendamento: </span>{a.notes}</p>}
                </div>
              )}
              {a.status === "CANCELLED" && (
                <p className="text-sm text-muted-foreground">
                  Cancelado {a.cancelledBy === "CUSTOMER" ? "pelo cliente" : "pela barbearia"}
                  {a.cancellationReason ? `: ${a.cancellationReason}` : "."}
                </p>
              )}

              <Actions appointment={a} canManage={canManage} started={started} busy={status.isPending}
                onStatus={changeStatus} onCancel={() => setCancelling(true)} onReschedule={() => onReschedule(a)} />

              <Separator />
              <History entries={data.history} />
            </>
          )}
        </div>

        <AlertDialog open={cancelling} onOpenChange={setCancelling}>
          <AlertDialogContent>
            <AlertDialogHeader>
              <AlertDialogTitle>Cancelar agendamento?</AlertDialogTitle>
              <AlertDialogDescription>O horário fica livre para outros clientes.</AlertDialogDescription>
            </AlertDialogHeader>
            <Textarea aria-label="Motivo (opcional)" placeholder="Motivo (opcional)" maxLength={300} rows={2}
              value={reason} onChange={(e) => setReason(e.target.value)} />
            <AlertDialogFooter>
              <AlertDialogCancel>Voltar</AlertDialogCancel>
              <Button variant="destructive" disabled={status.isPending}
                onClick={() => changeStatus("CANCELLED", reason.trim() || undefined)}>
                {status.isPending && <Loader2 className="animate-spin" aria-hidden />} Cancelar agendamento
              </Button>
            </AlertDialogFooter>
          </AlertDialogContent>
        </AlertDialog>
      </SheetContent>
    </Sheet>
  );
}

function Row({ icon: Icon, label, children }: { icon: typeof Phone; label: string; children: React.ReactNode }) {
  return (
    <div className="flex items-start gap-3">
      <Icon className="mt-0.5 size-4 shrink-0 text-muted-foreground" aria-hidden />
      <div><dt className="sr-only">{label}</dt><dd>{children}</dd></div>
    </div>
  );
}

function Actions({ appointment: a, canManage, started, busy, onStatus, onCancel, onReschedule }: {
  appointment: Appointment;
  canManage: boolean;
  started: boolean;
  busy: boolean;
  onStatus: (s: AppointmentStatus) => void;
  onCancel: () => void;
  onReschedule: () => void;
}) {
  const open = a.status === "PENDING" || a.status === "CONFIRMED";
  if (!open) return null;
  return (
    <div className="flex flex-wrap gap-2">
      {a.status === "PENDING" && canManage && (
        <Button size="sm" disabled={busy} onClick={() => onStatus("CONFIRMED")}><Check aria-hidden /> Confirmar</Button>
      )}
      {a.status === "CONFIRMED" && started && (
        <>
          <Button size="sm" disabled={busy} onClick={() => onStatus("COMPLETED")}><Check aria-hidden /> Concluir</Button>
          <Button size="sm" variant="outline" disabled={busy} onClick={() => onStatus("NO_SHOW")}><UserX aria-hidden /> Não compareceu</Button>
        </>
      )}
      {canManage && (
        <>
          <Button size="sm" variant="outline" disabled={busy} onClick={onReschedule}><CalendarClock aria-hidden /> Remarcar</Button>
          <Button size="sm" variant="ghost" className="text-destructive" disabled={busy} onClick={onCancel}><X aria-hidden /> Cancelar</Button>
        </>
      )}
      {a.status === "CONFIRMED" && !started && !canManage && (
        <p className="text-sm text-muted-foreground">Você poderá concluir o atendimento a partir do horário marcado.</p>
      )}
    </div>
  );
}

function describe(h: HistoryEntry): string {
  const who = h.actor === "CUSTOMER" ? "pelo cliente" : "pela equipe";
  switch (h.event) {
    case "CREATED":
      return `Agendado ${h.actor === "CUSTOMER" ? "online pelo cliente" : "pela equipe"}`;
    case "RESCHEDULED":
      return h.previousStartsAt ? `Remarcado (era ${formatLocalDateTime(h.previousStartsAt)})` : "Remarcado";
    case "UPDATED":
      return "Dados atualizados";
    default:
      return `${STATUS_LABEL[h.toStatus]} ${who}${h.reason ? `: ${h.reason}` : ""}`;
  }
}

function History({ entries }: { entries: HistoryEntry[] }) {
  return (
    <section aria-labelledby="history-title" className="space-y-2">
      <h3 id="history-title" className="text-sm font-medium">Histórico</h3>
      <ol className="space-y-2 text-sm">
        {entries.map((h, i) => (
          <li key={i} className="flex justify-between gap-3">
            <span>{describe(h)}</span>
            <time className="shrink-0 text-muted-foreground tabular-nums">{formatLocalDateTime(h.at)}</time>
          </li>
        ))}
      </ol>
    </section>
  );
}
