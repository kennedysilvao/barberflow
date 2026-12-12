"use client";

import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { CalendarOff, Loader2, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { ConfirmDialog } from "@/components/feedback/confirm-dialog";
import { FormField } from "@/components/form/form-field";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { ApiError } from "@/lib/api";
import { type TimeOff, useAddTimeOff, useRemoveTimeOff, useTimeOff } from "@/lib/barbers";
import { formatLocalDate, formatLocalDateTime } from "@/lib/format";
import { applyApiError } from "@/lib/form-errors";

const schema = z
  .object({
    allDay: z.boolean(),
    startDate: z.string().min(1, "Informe a data."),
    endDate: z.string(),
    startTime: z.string(),
    endTime: z.string(),
    reason: z.string().trim().max(120, "Use no máximo 120 caracteres."),
  })
  .superRefine((v, ctx) => {
    if (v.allDay) {
      if (!v.endDate) ctx.addIssue({ code: "custom", path: ["endDate"], message: "Informe a data final." });
      else if (v.endDate < v.startDate) ctx.addIssue({ code: "custom", path: ["endDate"], message: "A data final deve ser igual ou posterior à inicial." });
    } else {
      if (!v.startTime) ctx.addIssue({ code: "custom", path: ["startTime"], message: "Informe o início." });
      if (!v.endTime) ctx.addIssue({ code: "custom", path: ["endTime"], message: "Informe o término." });
      if (v.startTime && v.endTime && v.endTime <= v.startTime) {
        ctx.addIssue({ code: "custom", path: ["endTime"], message: "O término deve ser depois do início." });
      }
    }
  });
type Values = z.infer<typeof schema>;

/** Soma dias a uma data "AAAA-MM-DD" sem depender do fuso do navegador. */
function addDays(date: string, days: number): string {
  const [y, m, d] = date.split("-").map(Number);
  return new Date(Date.UTC(y!, m! - 1, d! + days)).toISOString().slice(0, 10);
}

/** Período legível: dias inteiros mostram só as datas. */
function describe(t: TimeOff): string {
  const wholeDays = t.startsAt.slice(11, 16) === "00:00" && t.endsAt.slice(11, 16) === "00:00";
  if (wholeDays) {
    const first = formatLocalDate(t.startsAt);
    const last = formatLocalDate(`${addDays(t.endsAt.slice(0, 10), -1)}T12:00:00`);
    return first === last ? `${first} (dia inteiro)` : `${first} a ${last}`;
  }
  return `${formatLocalDateTime(t.startsAt)} às ${t.endsAt.slice(11, 16)}`;
}

export function TimeOffTab({ barberId, canManage }: { barberId: string; canManage: boolean }) {
  const { data, isPending, isError } = useTimeOff(barberId);
  const remove = useRemoveTimeOff(barberId);

  const onRemove = async (id: string) => {
    try {
      await remove.mutateAsync(id);
      toast.success("Folga removida.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível remover a folga.");
    }
  };

  return (
    <div className="space-y-4">
      {canManage && <AddTimeOff barberId={barberId} />}
      <Card>
        <CardHeader>
          <CardTitle>Folgas programadas</CardTitle>
          <CardDescription>Períodos em andamento e futuros. Nesses horários o barbeiro não recebe agendamentos.</CardDescription>
        </CardHeader>
        <CardContent className="pt-2">
          {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar as folgas.</AlertDescription></Alert>}
          {isPending && <Skeleton className="h-24 w-full" />}
          {data && data.length === 0 && (
            <div className="flex flex-col items-center gap-2 py-6 text-center text-sm text-muted-foreground">
              <CalendarOff className="size-6" aria-hidden />
              Nenhuma folga programada.
            </div>
          )}
          {data && data.length > 0 && (
            <ul className="divide-y rounded-lg border">
              {data.map((t) => (
                <li key={t.id} className="flex items-center gap-3 px-4 py-3">
                  <div className="flex-1">
                    <p className="text-sm font-medium">{describe(t)}</p>
                    {t.reason && <p className="text-sm text-muted-foreground">{t.reason}</p>}
                  </div>
                  {canManage && (
                    <ConfirmDialog
                      trigger={<Button variant="ghost" size="icon" aria-label="Remover folga"><Trash2 aria-hidden /></Button>}
                      title="Remover folga?"
                      description="O período volta a ficar disponível para agendamentos."
                      confirmLabel="Remover"
                      destructive
                      onConfirm={() => onRemove(t.id)}
                    />
                  )}
                </li>
              ))}
            </ul>
          )}
        </CardContent>
      </Card>
    </div>
  );
}

function AddTimeOff({ barberId }: { barberId: string }) {
  const add = useAddTimeOff(barberId);
  const [formError, setFormError] = useState<string | null>(null);
  const today = new Date().toLocaleDateString("sv-SE");
  const { register, handleSubmit, setValue, setError, reset, control, formState } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: { allDay: true, startDate: today, endDate: today, startTime: "09:00", endTime: "12:00", reason: "" },
  });
  const allDay = useWatch({ control, name: "allDay" });

  const submit = handleSubmit(async (v) => {
    setFormError(null);
    const period = v.allDay
      ? { startsAt: `${v.startDate}T00:00`, endsAt: `${addDays(v.endDate, 1)}T00:00` }
      : { startsAt: `${v.startDate}T${v.startTime}`, endsAt: `${v.startDate}T${v.endTime}` };
    try {
      await add.mutateAsync({ ...period, reason: v.reason.trim() || null });
      toast.success("Folga cadastrada.");
      reset({ ...v, reason: "" });
    } catch (e) {
      setFormError(applyApiError(e, setError));
    }
  });

  return (
    <Card>
      <CardHeader>
        <CardTitle>Nova folga</CardTitle>
        <CardDescription>Férias, folga extra ou uma ausência de algumas horas.</CardDescription>
      </CardHeader>
      <CardContent className="pt-2">
        <form onSubmit={submit} noValidate className="space-y-4">
          {formError && <Alert variant="destructive"><AlertDescription>{formError}</AlertDescription></Alert>}
          <div className="flex items-center gap-3">
            <Switch id="allDay" checked={allDay} onCheckedChange={(c) => setValue("allDay", c)} />
            <Label htmlFor="allDay">Dia inteiro</Label>
          </div>
          {allDay ? (
            <div className="grid gap-4 sm:grid-cols-2">
              <FormField label="De" type="date" registration={register("startDate")} error={formState.errors.startDate} />
              <FormField label="Até (inclusive)" type="date" registration={register("endDate")} error={formState.errors.endDate} />
            </div>
          ) : (
            <div className="grid gap-4 sm:grid-cols-3">
              <FormField label="Data" type="date" registration={register("startDate")} error={formState.errors.startDate} />
              <FormField label="Das" type="time" step={300} registration={register("startTime")} error={formState.errors.startTime} />
              <FormField label="Até" type="time" step={300} registration={register("endTime")} error={formState.errors.endTime} />
            </div>
          )}
          <FormField label="Motivo (opcional)" placeholder="Ex.: férias, consulta médica"
            registration={register("reason")} error={formState.errors.reason} />
          <div className="flex justify-end">
            <Button type="submit" disabled={formState.isSubmitting}>
              {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
              Cadastrar folga
            </Button>
          </div>
        </form>
      </CardContent>
    </Card>
  );
}
