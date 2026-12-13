"use client";

import { useState } from "react";
import { Controller, useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ChevronLeft, ChevronRight, Loader2, MessageCircle, RefreshCw } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { EmptyState } from "@/components/feedback/empty-state";
import { IntegrationBadge, TemplateStatusBadge, ToneBadge } from "@/components/whatsapp/badges";
import { TemplateVariablesHelp } from "@/components/whatsapp/template-variables";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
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
  type NotificationPreferences,
  notificationDetail,
  notificationLabel,
  PURPOSE_HINT,
  PURPOSE_LABEL,
  type TemplatePurpose,
  useCheckTemplates,
  useNotificationHistory,
  useNotificationPreferences,
  useUpdateNotificationPreferences,
  useUpdateTemplates,
  useWhatsAppStatus,
  useWhatsAppTemplates,
  type WhatsAppStatus,
  type WhatsAppTemplate,
} from "@/lib/whatsapp";

export default function WhatsAppPage() {
  const status = useWhatsAppStatus();
  return (
    <div className="max-w-4xl space-y-6">
      <PageHeader title="WhatsApp" description="Mensagens automáticas para os clientes pela API oficial do WhatsApp (Meta)." />
      {status.isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar a situação do WhatsApp.</AlertDescription></Alert>}
      {status.isPending ? <Skeleton className="h-40 w-full" /> : status.data && <ConnectionCard status={status.data} />}
      <PreferencesSection />
      <TemplatesSection connected={status.data?.status === "CONNECTED"} />
      <HistorySection />
    </div>
  );
}

// ---------------------------------------------------------------- conexão

function ConnectionCard({ status }: { status: WhatsAppStatus }) {
  const configured = status.status !== "NOT_CONFIGURED";
  return (
    <Card>
      <CardHeader className="flex flex-row items-start justify-between gap-4">
        <div className="space-y-1.5">
          <CardTitle>Conexão</CardTitle>
          <CardDescription>
            {configured
              ? "Número da barbearia usado para enviar as mensagens."
              : "A conexão com o WhatsApp Business é feita pela equipe do BarberFlow, com você, de forma assistida."}
          </CardDescription>
        </div>
        <IntegrationBadge status={status.status} />
      </CardHeader>
      <CardContent className="space-y-4 pt-2">
        {configured && (
          <dl className="grid gap-4 text-sm sm:grid-cols-3">
            <div>
              <dt className="text-muted-foreground">Número</dt>
              <dd className="font-medium tabular-nums">{status.displayPhoneNumber ?? "—"}</dd>
            </div>
            <div>
              <dt className="text-muted-foreground">Nome verificado</dt>
              <dd className="font-medium">{status.verifiedName ?? "—"}</dd>
            </div>
            <div>
              <dt className="text-muted-foreground">Conectado desde</dt>
              <dd className="font-medium">{status.connectedAt ? formatInstantDateTime(status.connectedAt) : "—"}</dd>
            </div>
          </dl>
        )}
        {status.status === "ERROR" && (
          <Alert variant="destructive">
            <AlertTitle>As mensagens estão em espera</AlertTitle>
            <AlertDescription>
              {status.lastError ?? "A Meta recusou a conexão."} Nenhuma mensagem se perde: elas são enviadas quando a
              conexão voltar, se ainda fizerem sentido. Fale com o suporte do BarberFlow.
            </AlertDescription>
          </Alert>
        )}
        {!configured && (
          <p className="text-sm text-muted-foreground">
            Você vai precisar de uma conta do WhatsApp Business Platform (Meta) e de um número exclusivo para a barbearia.
            Enquanto o WhatsApp não estiver conectado, nenhuma mensagem é enviada.
          </p>
        )}
        <p className="text-sm text-muted-foreground">
          Mensagens só são enviadas para clientes que autorizaram receber avisos pelo WhatsApp.
        </p>
      </CardContent>
    </Card>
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
  if (prefs.isError) return <Alert variant="destructive"><AlertDescription>Não foi possível carregar as mensagens automáticas.</AlertDescription></Alert>;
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
      toast.success("Mensagens automáticas salvas.");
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
          <CardTitle>Mensagens automáticas</CardTitle>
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
            Salvar mensagens
          </Button>
        </CardFooter>
      </Card>
    </form>
  );
}

// ---------------------------------------------------------------- modelos

const templateSchema = z.object({
  templates: z.array(z.object({
    purpose: z.enum(["CONFIRMATION", "REMINDER", "CANCELLATION", "RESCHEDULE"]),
    name: z.string().trim().regex(/^[a-z0-9_]{1,512}$/, "Use letras minúsculas, números e _ (como na Meta)."),
    language: z.string().trim().regex(/^[a-z]{2,3}(_[A-Z]{2})?$/, "Idioma inválido (ex.: pt_BR)."),
  })),
});
type TemplateValues = z.infer<typeof templateSchema>;

function TemplatesSection({ connected }: { connected: boolean }) {
  const templates = useWhatsAppTemplates();
  if (templates.isError) return <Alert variant="destructive"><AlertDescription>Não foi possível carregar os modelos.</AlertDescription></Alert>;
  if (templates.isPending) return <Skeleton className="h-80 w-full" />;
  return <TemplatesForm key={templates.dataUpdatedAt} templates={templates.data} connected={connected} />;
}

function TemplatesForm({ templates, connected }: { templates: WhatsAppTemplate[]; connected: boolean }) {
  const update = useUpdateTemplates();
  const check = useCheckTemplates();
  const byPurpose = Object.fromEntries(templates.map((t) => [t.purpose, t])) as Record<TemplatePurpose, WhatsAppTemplate>;
  const { register, handleSubmit, reset, formState } = useForm<TemplateValues>({
    resolver: zodResolver(templateSchema),
    defaultValues: { templates: templates.map(({ purpose, name, language }) => ({ purpose, name, language })) },
  });
  const submit = handleSubmit(async (v) => {
    try {
      const saved = await update.mutateAsync(v.templates);
      reset({ templates: saved.map(({ purpose, name, language }) => ({ purpose, name, language })) });
      toast.success("Modelos salvos.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível salvar os modelos.");
    }
  });
  const verify = async () => {
    try {
      await check.mutateAsync();
      toast.success("Status dos modelos atualizado.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível consultar a Meta.");
    }
  };

  return (
    <form onSubmit={submit} noValidate>
      <Card>
        <CardHeader>
          <CardTitle>Modelos de mensagem</CardTitle>
          <CardDescription>
            O WhatsApp só permite iniciar conversas com modelos aprovados pela Meta. Informe o nome e o idioma
            exatamente como cadastrados no WhatsApp Manager.
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-4 pt-2">
          {templates.map((t, i) => {
            const errors = formState.errors.templates?.[i];
            return (
              <div key={t.purpose} className="grid gap-3 rounded-lg border p-4 sm:grid-cols-[1fr_8rem_auto] sm:items-start">
                <div className="grid gap-1.5">
                  <Label htmlFor={`tpl-${t.purpose}`}>{PURPOSE_LABEL[t.purpose]}</Label>
                  <Input id={`tpl-${t.purpose}`} className="h-10 font-mono text-sm" aria-invalid={!!errors?.name}
                    autoComplete="off" spellCheck={false} {...register(`templates.${i}.name`)} />
                  {errors?.name
                    ? <p role="alert" className="text-sm text-destructive">{errors.name.message}</p>
                    : <p className="text-sm text-muted-foreground">{PURPOSE_HINT[t.purpose]}</p>}
                </div>
                <div className="grid gap-1.5">
                  <Label htmlFor={`lang-${t.purpose}`}>Idioma</Label>
                  <Input id={`lang-${t.purpose}`} className="h-10 font-mono text-sm" aria-invalid={!!errors?.language}
                    autoComplete="off" spellCheck={false} {...register(`templates.${i}.language`)} />
                  {errors?.language && <p role="alert" className="text-sm text-destructive">{errors.language.message}</p>}
                </div>
                <div className="grid gap-1.5 sm:pt-7">
                  <TemplateStatusBadge status={byPurpose[t.purpose]?.metaStatus ?? null} />
                </div>
              </div>
            );
          })}
          <TemplateVariablesHelp />
        </CardContent>
        <CardFooter className="flex-wrap justify-end gap-2 pt-4">
          {connected && (
            <Button type="button" variant="outline" onClick={verify} disabled={check.isPending || formState.isDirty}
              title={formState.isDirty ? "Salve antes de verificar" : undefined}>
              {check.isPending ? <Loader2 className="animate-spin" aria-hidden /> : <RefreshCw aria-hidden />}
              Verificar na Meta
            </Button>
          )}
          <Button type="submit" disabled={!formState.isDirty || formState.isSubmitting}>
            {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
            Salvar modelos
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
        <EmptyState icon={MessageCircle} title="Nenhuma mensagem ainda"
          description={filter === "all"
            ? "As mensagens aparecem aqui assim que o WhatsApp estiver conectado e houver agendamentos de clientes que autorizaram."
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
                        <p className="font-medium">{PURPOSE_LABEL[item.kind]}</p>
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
