"use client";

import { useState } from "react";
import { Controller, useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ChevronLeft, ChevronRight, Loader2, Mail } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { EmptyState } from "@/components/feedback/empty-state";
import { ToneBadge } from "@/components/whatsapp/badges";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { ApiError } from "@/lib/api";
import { formatInstantDateTime, formatLocalDateTime } from "@/lib/format";
import {
  KIND_LABEL,
  type NotificationPreferences,
  notificationDetail,
  notificationLabel,
  useNotificationHistory,
  useNotificationPreferences,
  useUpdateNotificationPreferences,
} from "@/lib/notifications";

export default function NotificationsPage() {
  return (
    <div className="max-w-4xl space-y-6">
      <PageHeader title="Notificações"
        description="E-mails automáticos para os clientes: confirmação, remarcação, cancelamento e lembretes." />
      <p className="text-sm text-muted-foreground">
        Os e-mails vão para o endereço informado pelo cliente ao agendar pela página da barbearia ou, nos agendamentos
        feitos pela equipe, para o e-mail do cadastro do cliente. Clientes sem e-mail não recebem avisos.
      </p>
      <PreferencesSection />
      <HistorySection />
    </div>
  );
}

// ---------------------------------------------------------------- mensagens ativas

const hours = z.string().refine((v) => /^\d+$/.test(v) && +v >= 1 && +v <= 168, "Use de 1 a 168 horas.");
const prefsSchema = z.object({
  confirmation: z.boolean(),
  reschedule: z.boolean(),
  cancellation: z.boolean(),
  firstReminder: z.boolean(),
  firstReminderHours: hours,
  secondReminder: z.boolean(),
  secondReminderHours: hours,
}).refine((v) => !(v.firstReminder && v.secondReminder && v.firstReminderHours === v.secondReminderHours), {
  path: ["secondReminderHours"],
  message: "Use uma antecedência diferente do primeiro lembrete.",
});
type PrefsValues = z.infer<typeof prefsSchema>;

function toPrefsValues(p: NotificationPreferences): PrefsValues {
  return { ...p, firstReminderHours: String(p.firstReminderHours), secondReminderHours: String(p.secondReminderHours) };
}

function PreferencesSection() {
  const prefs = useNotificationPreferences();
  if (prefs.isError) return <Alert variant="destructive"><AlertDescription>Não foi possível carregar os e-mails automáticos.</AlertDescription></Alert>;
  if (prefs.isPending) return <Skeleton className="h-72 w-full" />;
  return <PreferencesForm key={prefs.dataUpdatedAt} prefs={prefs.data} />;
}

function PreferencesForm({ prefs }: { prefs: NotificationPreferences }) {
  const update = useUpdateNotificationPreferences();
  const { register, control, handleSubmit, reset, formState } = useForm<PrefsValues>({
    resolver: zodResolver(prefsSchema),
    defaultValues: toPrefsValues(prefs),
  });
  const [firstOn, secondOn] = useWatch({ control, name: ["firstReminder", "secondReminder"] });
  const submit = handleSubmit(async (v) => {
    try {
      const saved = await update.mutateAsync({
        ...v,
        firstReminderHours: Number(v.firstReminderHours),
        secondReminderHours: Number(v.secondReminderHours),
      });
      reset(toPrefsValues(saved));
      toast.success("E-mails automáticos salvos.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível salvar.");
    }
  });

  const toggle = (name: "confirmation" | "reschedule" | "cancellation", label: string, hint: string) => (
    <div className="flex items-start justify-between gap-4 rounded-lg border p-4">
      <div className="space-y-1">
        <Label htmlFor={name}>{label}</Label>
        <p className="text-sm text-muted-foreground">{hint}</p>
      </div>
      <Controller control={control} name={name} render={({ field }) => (
        <Switch id={name} checked={field.value} onCheckedChange={field.onChange} />
      )} />
    </div>
  );

  const reminder = (which: "first" | "second", label: string) => {
    const enabled = `${which}Reminder` as const;
    const hoursField = `${which}ReminderHours` as const;
    const error = formState.errors[hoursField];
    return (
      <div className="flex flex-wrap items-start justify-between gap-4 rounded-lg border p-4">
        <div className="space-y-2">
          <Label htmlFor={enabled}>{label}</Label>
          <div className="flex items-center gap-2 text-sm">
            <Input id={`${hoursField}-input`} type="number" inputMode="numeric" min={1} max={168} className="h-9 w-20"
              aria-label={`${label}: horas de antecedência`} aria-invalid={!!error} disabled={!(which === "first" ? firstOn : secondOn)}
              {...register(hoursField)} />
            <span className="text-muted-foreground">horas antes do horário</span>
          </div>
          {error && <p role="alert" className="text-sm text-destructive">{error.message}</p>}
        </div>
        <Controller control={control} name={enabled} render={({ field }) => (
          <Switch id={enabled} checked={field.value} onCheckedChange={field.onChange} />
        )} />
      </div>
    );
  };

  return (
    <form onSubmit={submit} noValidate>
      <Card>
        <CardHeader>
          <CardTitle>E-mails automáticos</CardTitle>
          <CardDescription>Escolha o que enviar. Lembretes só vão para agendamentos confirmados.</CardDescription>
        </CardHeader>
        <CardContent className="grid gap-3 pt-2">
          {toggle("confirmation", "Confirmação", "Quando o agendamento é confirmado (na hora ou após sua aprovação).")}
          {toggle("reschedule", "Remarcação", "Quando a data, o horário ou o profissional mudam.")}
          {toggle("cancellation", "Cancelamento", "Quando o agendamento é cancelado pela barbearia ou pelo cliente.")}
          {reminder("first", "Primeiro lembrete")}
          {reminder("second", "Segundo lembrete")}
        </CardContent>
        <CardFooter className="justify-end pt-4">
          <Button type="submit" disabled={!formState.isDirty || formState.isSubmitting}>
            {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
            Salvar
          </Button>
        </CardFooter>
      </Card>
    </form>
  );
}

// ---------------------------------------------------------------- histórico

function HistorySection() {
  const [page, setPage] = useState(0);
  const [filter, setFilter] = useState<"all" | "problems" | "queued">("all");
  const { data, isPending, isError, isPlaceholderData } = useNotificationHistory(page, filter);
  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;

  return (
    <section aria-labelledby="history-title" className="space-y-3">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h2 id="history-title" className="text-lg font-semibold">Histórico de envios</h2>
          <p className="text-sm text-muted-foreground">Atualizado automaticamente. Falhas temporárias são tentadas de novo.</p>
        </div>
        <Select value={filter} onValueChange={(v) => { setFilter(v as typeof filter); setPage(0); }}>
          <SelectTrigger className="h-9 w-48" aria-label="Filtrar envios"><SelectValue /></SelectTrigger>
          <SelectContent>
            <SelectItem value="all">Todos</SelectItem>
            <SelectItem value="queued">Na fila</SelectItem>
            <SelectItem value="problems">Falhas e não enviadas</SelectItem>
          </SelectContent>
        </Select>
      </div>

      {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar o histórico.</AlertDescription></Alert>}
      {isPending && <Skeleton className="h-48 w-full" />}
      {data && data.total === 0 && (
        <EmptyState icon={Mail} title="Nenhum e-mail ainda"
          description={filter === "all"
            ? "Os envios aparecem aqui assim que houver agendamentos de clientes com e-mail."
            : "Nada por aqui com este filtro."} />
      )}
      {data && data.total > 0 && (
        <Card className={`overflow-hidden py-0 ${isPlaceholderData ? "opacity-70" : ""}`}>
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="border-b bg-muted/50 text-left text-muted-foreground">
                <tr>
                  <th scope="col" className="px-4 py-3 font-medium">Mensagem</th>
                  <th scope="col" className="px-4 py-3 font-medium">Cliente</th>
                  <th scope="col" className="hidden px-4 py-3 font-medium md:table-cell">Agendamento</th>
                  <th scope="col" className="px-4 py-3 font-medium">Situação</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((item) => {
                  const { label, tone } = notificationLabel(item);
                  const detail = notificationDetail(item);
                  return (
                    <tr key={item.id} className="border-b align-top last:border-0">
                      <td className="px-4 py-3">
                        <p className="font-medium">{KIND_LABEL[item.kind]}</p>
                        <p className="text-xs text-muted-foreground">{formatInstantDateTime(item.createdAt)}</p>
                      </td>
                      <td className="px-4 py-3">{item.customerName ?? "—"}</td>
                      <td className="hidden px-4 py-3 tabular-nums md:table-cell">
                        {item.appointmentStartsAt ? formatLocalDateTime(item.appointmentStartsAt) : "—"}
                      </td>
                      <td className="px-4 py-3">
                        <ToneBadge tone={tone}>{label}</ToneBadge>
                        {detail && <p className="mt-1 max-w-xs text-xs text-muted-foreground">{detail}</p>}
                        {item.nextAttemptAt && item.attempts > 0 && (
                          <p className="mt-1 text-xs text-muted-foreground">Próxima tentativa: {formatInstantDateTime(item.nextAttemptAt)}</p>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </Card>
      )}
      {data && pages > 1 && (
        <nav className="flex items-center justify-end gap-2 text-sm" aria-label="Paginação do histórico">
          <span className="text-muted-foreground">Página {page + 1} de {pages}</span>
          <Button variant="outline" size="icon" aria-label="Página anterior" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
            <ChevronLeft aria-hidden />
          </Button>
          <Button variant="outline" size="icon" aria-label="Próxima página" disabled={page + 1 >= pages} onClick={() => setPage((p) => p + 1)}>
            <ChevronRight aria-hidden />
          </Button>
        </nav>
      )}
    </section>
  );
}
