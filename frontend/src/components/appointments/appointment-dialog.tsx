"use client";

import { useMemo, useState } from "react";
import { Loader2 } from "lucide-react";
import { toast } from "sonner";
import { CustomerPicker, type PickedCustomer } from "@/components/appointments/customer-picker";
import { TimeSlots } from "@/components/appointments/time-slots";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { ApiError } from "@/lib/api";
import {
  type Appointment,
  useChangeAppointment,
  useCreateAppointment,
  useStaffAvailability,
} from "@/lib/appointments";
import { useBarbers } from "@/lib/barbers";
import { datePart, formatDuration, formatMoney, timePart, todayIso } from "@/lib/format";
import { useServices } from "@/lib/services";

const ANY = "ANY";

export interface AppointmentDefaults {
  date?: string;
  barberId?: string;
  time?: string;
}

/** Novo agendamento ou remarcação (quando {@code appointment} é informado). */
export function AppointmentDialog({ open, onOpenChange, appointment, defaults }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  appointment?: Appointment;
  defaults?: AppointmentDefaults;
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[92dvh] overflow-y-auto sm:max-w-xl">
        <DialogHeader>
          <DialogTitle>{appointment ? "Remarcar agendamento" : "Novo agendamento"}</DialogTitle>
          <DialogDescription>
            {appointment
              ? `${appointment.customer.name} · o horário atual fica livre ao salvar.`
              : "Os horários mostrados já consideram jornada, intervalos, folgas e outros agendamentos."}
          </DialogDescription>
        </DialogHeader>
        {open && <AppointmentForm appointment={appointment} defaults={defaults} onDone={() => onOpenChange(false)} />}
      </DialogContent>
    </Dialog>
  );
}

function AppointmentForm({ appointment, defaults, onDone }: {
  appointment?: Appointment;
  defaults?: AppointmentDefaults;
  onDone: () => void;
}) {
  const { data: services } = useServices();
  const { data: barbers } = useBarbers();
  const create = useCreateAppointment();
  const change = useChangeAppointment();
  const [idempotencyKey] = useState(() => crypto.randomUUID());

  const activeServices = useMemo(
    () => (services ?? []).filter((s) => s.status === "ACTIVE" || s.id === appointment?.serviceId),
    [services, appointment],
  );
  const [customer, setCustomer] = useState<PickedCustomer | null>(appointment?.customer ?? null);
  const [serviceId, setServiceId] = useState<string | null>(appointment?.serviceId ?? null);
  const [barberId, setBarberId] = useState<string>(appointment?.barber.id ?? defaults?.barberId ?? ANY);
  const [date, setDate] = useState(appointment ? datePart(appointment.startsAt) : defaults?.date ?? todayIso());
  const [time, setTime] = useState<string | null>(appointment ? timePart(appointment.startsAt) : defaults?.time ?? null);
  const [manualTime, setManualTime] = useState(false);
  const [notes, setNotes] = useState(appointment?.notes ?? "");
  const [error, setError] = useState<string | null>(null);

  const effectiveServiceId = serviceId ?? activeServices[0]?.id ?? null;
  const service = activeServices.find((s) => s.id === effectiveServiceId);
  const eligibleBarbers = (barbers ?? []).filter((b) =>
    (b.status === "ACTIVE" && service?.barberIds.includes(b.id)) || b.id === appointment?.barber.id);
  const queryBarber = barberId === ANY ? null : barberId;
  const availability = useStaffAvailability(effectiveServiceId, queryBarber, date, appointment?.id ?? null);
  const times = (availability.data ?? []).map((s) => s.time);

  const pickBarberFor = (t: string) => {
    if (barberId !== ANY) return barberId;
    return availability.data?.find((s) => s.time.startsWith(t))?.barberIds[0] ?? null;
  };

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (!customer) return setError("Escolha o cliente.");
    if (!effectiveServiceId) return setError("Escolha o serviço.");
    if (!time || !/^\d{2}:\d{2}$/.test(time)) return setError("Escolha o horário.");
    try {
      if (appointment) {
        const target = pickBarberFor(time) ?? appointment.barber.id;
        await change.mutateAsync({ id: appointment.id, serviceId: effectiveServiceId, barberId: target, date, time,
          notes: notes.trim() || null });
        toast.success("Agendamento atualizado.");
      } else {
        await create.mutateAsync({ customerId: customer.id, serviceId: effectiveServiceId,
          barberId: barberId === ANY ? null : barberId, date, time, notes: notes.trim() || null, idempotencyKey });
        toast.success("Agendamento criado.");
      }
      onDone();
    } catch (err) {
      if (err instanceof ApiError && err.code === "SLOT_UNAVAILABLE") {
        setTime(null);
        availability.refetch();
      }
      setError(err instanceof ApiError ? err.message : "Não foi possível salvar o agendamento.");
    }
  };

  const busy = create.isPending || change.isPending;

  return (
    <form onSubmit={submit} noValidate className="space-y-5">
      {error && <Alert variant="destructive"><AlertDescription>{error}</AlertDescription></Alert>}

      {!appointment && (
        <div className="grid gap-1.5">
          <Label>Cliente</Label>
          <CustomerPicker value={customer} onChange={setCustomer} />
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="grid gap-1.5">
          <Label htmlFor="appt-service">Serviço</Label>
          <Select value={effectiveServiceId ?? ""} onValueChange={(v) => { setServiceId(v); setTime(null); }}>
            <SelectTrigger id="appt-service" className="h-10 w-full"><SelectValue placeholder="Escolha" /></SelectTrigger>
            <SelectContent>
              {activeServices.map((s) => (
                <SelectItem key={s.id} value={s.id}>
                  {s.name} · {formatDuration(s.durationMinutes)} · {formatMoney(s.priceCents)}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="grid gap-1.5">
          <Label htmlFor="appt-barber">Profissional</Label>
          <Select value={barberId} onValueChange={(v) => { setBarberId(v); setTime(null); }}>
            <SelectTrigger id="appt-barber" className="h-10 w-full"><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem value={ANY}>Qualquer profissional disponível</SelectItem>
              {eligibleBarbers.map((b) => <SelectItem key={b.id} value={b.id}>{b.name}</SelectItem>)}
            </SelectContent>
          </Select>
        </div>
      </div>

      <div className="grid gap-1.5 sm:w-56">
        <Label htmlFor="appt-date">Data</Label>
        <Input id="appt-date" type="date" className="h-10" value={date} min={todayIso()}
          onChange={(e) => { if (e.target.value) { setDate(e.target.value); setTime(null); } }} />
      </div>

      <div className="space-y-2">
        <div className="flex items-center justify-between">
          <Label>Horário</Label>
          <Button type="button" variant="link" size="sm" className="h-auto p-0"
            onClick={() => { setManualTime((m) => !m); setTime(null); }}>
            {manualTime ? "Ver horários livres" : "Informar outro horário"}
          </Button>
        </div>
        {manualTime ? (
          <div className="grid gap-1.5 sm:w-40">
            <Input type="time" step={300} className="h-10" aria-label="Horário" value={time ?? ""}
              onChange={(e) => setTime(e.target.value || null)} />
            <p className="text-xs text-muted-foreground">Múltiplos de 5 min. O sistema confere a disponibilidade.</p>
          </div>
        ) : availability.isPending && effectiveServiceId ? (
          <p className="flex items-center gap-2 text-sm text-muted-foreground"><Loader2 className="size-4 animate-spin" aria-hidden /> Buscando horários…</p>
        ) : times.length === 0 ? (
          <p className="rounded-lg border border-dashed p-4 text-center text-sm text-muted-foreground">
            Nenhum horário livre nesta data. Escolha outro dia ou profissional.
          </p>
        ) : (
          <TimeSlots times={times} value={time} onChange={setTime} />
        )}
      </div>

      <div className="grid gap-1.5">
        <Label htmlFor="appt-notes">Observações (opcional)</Label>
        <Textarea id="appt-notes" rows={2} maxLength={1000} value={notes} onChange={(e) => setNotes(e.target.value)} />
      </div>

      <DialogFooter>
        <Button type="submit" disabled={busy}>
          {busy && <Loader2 className="animate-spin" aria-hidden />}
          {appointment ? "Salvar remarcação" : "Agendar"}
        </Button>
      </DialogFooter>
    </form>
  );
}
