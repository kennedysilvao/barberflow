"use client";

import { useState } from "react";
import { type Control, Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Loader2 } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { FormField } from "@/components/form/form-field";
import { WeekEditor } from "@/components/schedule/week-editor";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { ApiError } from "@/lib/api";
import { can, useMe } from "@/lib/auth";
import { applyApiError } from "@/lib/form-errors";
import { useBusinessHours, useSaveBusinessHours } from "@/lib/schedule";
import { type TenantSettings, useTenantSettings, useUpdateTenantSettings } from "@/lib/tenant";

const ADVANCE_OPTIONS = [
  { value: 0, label: "Sem antecedência mínima" },
  { value: 15, label: "15 minutos" },
  { value: 30, label: "30 minutos" },
  { value: 60, label: "1 hora" },
  { value: 120, label: "2 horas" },
  { value: 240, label: "4 horas" },
  { value: 720, label: "12 horas" },
  { value: 1440, label: "1 dia" },
  { value: 2880, label: "2 dias" },
];
const SLOT_OPTIONS = [5, 10, 15, 20, 30, 60];

const TIMEZONE_LABELS: Record<string, string> = {
  "America/Sao_Paulo": "Brasília (SP, RJ, MG, Sul, GO, DF...)",
  "America/Bahia": "Bahia",
  "America/Fortaleza": "Fortaleza (CE, MA, PI, RN, PB)",
  "America/Recife": "Recife (PE)",
  "America/Maceio": "Maceió (AL, SE)",
  "America/Belem": "Belém (PA leste, AP)",
  "America/Araguaina": "Araguaína (TO)",
  "America/Santarem": "Santarém (PA oeste)",
  "America/Manaus": "Manaus (AM)",
  "America/Cuiaba": "Cuiabá (MT)",
  "America/Campo_Grande": "Campo Grande (MS)",
  "America/Porto_Velho": "Porto Velho (RO)",
  "America/Boa_Vista": "Boa Vista (RR)",
  "America/Rio_Branco": "Rio Branco (AC)",
  "America/Eirunepe": "Eirunepé (AM oeste)",
  "America/Noronha": "Fernando de Noronha",
};

const schema = z.object({
  autoConfirmAppointments: z.boolean(),
  minAdvanceMinutes: z.string(),
  maxDaysAhead: z.string().refine((v) => /^\d+$/.test(v) && +v >= 1 && +v <= 365, "Use de 1 a 365 dias."),
  cancellationMinHours: z.string().refine((v) => /^\d+$/.test(v) && +v >= 0 && +v <= 168, "Use de 0 a 168 horas."),
  slotIntervalMinutes: z.string(),
  managerCanManageBarbers: z.boolean(),
  managerCanViewRevenue: z.boolean(),
  timezone: z.string(),
});
type Values = z.infer<typeof schema>;

function toValues(s: TenantSettings): Values {
  return {
    autoConfirmAppointments: s.autoConfirmAppointments,
    minAdvanceMinutes: String(s.minAdvanceMinutes),
    maxDaysAhead: String(s.maxDaysAhead),
    cancellationMinHours: String(s.cancellationMinHours),
    slotIntervalMinutes: String(s.slotIntervalMinutes),
    managerCanManageBarbers: s.managerCanManageBarbers,
    managerCanViewRevenue: s.managerCanViewRevenue,
    timezone: s.timezone,
  };
}

export default function SettingsPage() {
  const { data: me } = useMe();
  const canEdit = can(me, "TENANT_SETTINGS_MANAGE");
  const hours = useBusinessHours();
  const saveHours = useSaveBusinessHours();
  const settings = useTenantSettings();

  return (
    <div className="max-w-4xl space-y-6">
      <PageHeader title="Configurações" description="Horário de funcionamento e regras para os agendamentos." />

      <Card>
        <CardHeader>
          <CardTitle>Horário de funcionamento</CardTitle>
          <CardDescription>
            Dias e horários em que a barbearia abre. Novos barbeiros começam com esta jornada.
          </CardDescription>
        </CardHeader>
        <CardContent className="pt-2">
          {hours.isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar os horários.</AlertDescription></Alert>}
          {hours.isPending ? <Skeleton className="h-80 w-full" /> : hours.data && (
            <WeekEditor key={hours.dataUpdatedAt} value={hours.data} allowBreaks={false} readOnly={!canEdit}
              saving={saveHours.isPending}
              onSave={async (week) => {
                try {
                  await saveHours.mutateAsync(week);
                  toast.success("Horário de funcionamento salvo.");
                } catch (e) {
                  toast.error(e instanceof ApiError ? e.message : "Não foi possível salvar o horário.");
                  throw e;
                }
              }} />
          )}
        </CardContent>
      </Card>

      {settings.isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar as regras.</AlertDescription></Alert>}
      {settings.isPending && <Skeleton className="h-96 w-full" />}
      {settings.data && <RulesForm key={settings.dataUpdatedAt} settings={settings.data} canEdit={canEdit} />}
    </div>
  );
}

function RulesForm({ settings, canEdit }: { settings: TenantSettings; canEdit: boolean }) {
  const update = useUpdateTenantSettings();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, control, setError, reset, formState } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: toValues(settings),
  });

  const submit = handleSubmit(async (v) => {
    setFormError(null);
    try {
      const saved = await update.mutateAsync({
        autoConfirmAppointments: v.autoConfirmAppointments,
        minAdvanceMinutes: Number(v.minAdvanceMinutes),
        maxDaysAhead: Number(v.maxDaysAhead),
        cancellationMinHours: Number(v.cancellationMinHours),
        slotIntervalMinutes: Number(v.slotIntervalMinutes),
        managerCanManageBarbers: v.managerCanManageBarbers,
        managerCanViewRevenue: v.managerCanViewRevenue,
        timezone: v.timezone,
      });
      reset(toValues(saved));
      toast.success("Regras salvas.");
    } catch (e) {
      setFormError(applyApiError(e, setError, { INVALID_TIMEZONE: "timezone", INVALID_SLOT_INTERVAL: "slotIntervalMinutes" }));
    }
  });

  const advanceOptions = ADVANCE_OPTIONS.some((o) => o.value === settings.minAdvanceMinutes)
    ? ADVANCE_OPTIONS
    : [...ADVANCE_OPTIONS, { value: settings.minAdvanceMinutes, label: `${settings.minAdvanceMinutes} minutos` }];

  return (
    <form onSubmit={submit} noValidate>
      <fieldset disabled={!canEdit || formState.isSubmitting} className="space-y-6">
        {formError && <Alert variant="destructive"><AlertDescription>{formError}</AlertDescription></Alert>}
        <Card>
          <CardHeader>
            <CardTitle>Regras de agendamento</CardTitle>
            <CardDescription>Aplicadas à agenda e à página pública de agendamento.</CardDescription>
          </CardHeader>
          <CardContent className="grid gap-5 pt-2 sm:grid-cols-2">
            <div className="flex items-start justify-between gap-4 rounded-lg border p-4 sm:col-span-2">
              <div className="space-y-1">
                <Label htmlFor="autoConfirm">Confirmar agendamentos automaticamente</Label>
                <p className="text-sm text-muted-foreground">
                  Desligado, os agendamentos feitos pela página pública ficam pendentes até a barbearia aprovar.
                </p>
              </div>
              <Controller control={control} name="autoConfirmAppointments" render={({ field }) => (
                <Switch id="autoConfirm" checked={field.value} onCheckedChange={field.onChange} disabled={!canEdit} />
              )} />
            </div>
            <SelectField label="Antecedência mínima" name="minAdvanceMinutes" control={control} disabled={!canEdit}
              hint="Quanto tempo antes o cliente pode agendar."
              options={advanceOptions.map((o) => ({ value: String(o.value), label: o.label }))} />
            <SelectField label="Intervalo entre horários" name="slotIntervalMinutes" control={control} disabled={!canEdit}
              hint="De quanto em quanto tempo os horários são oferecidos."
              options={SLOT_OPTIONS.map((m) => ({ value: String(m), label: `A cada ${m} minutos` }))} />
            <FormField label="Agendar com até (dias)" type="number" inputMode="numeric" min={1} max={365}
              registration={register("maxDaysAhead")} error={formState.errors.maxDaysAhead}
              hint="Limite de dias no futuro para novos agendamentos." />
            <FormField label="Cancelamento pelo cliente até (horas antes)" type="number" inputMode="numeric" min={0} max={168}
              registration={register("cancellationMinHours")} error={formState.errors.cancellationMinHours} />
            <div className="sm:col-span-2">
              <SelectField label="Fuso horário" name="timezone" control={control} disabled={!canEdit}
                hint="Todos os horários da barbearia usam este fuso."
                options={settings.availableTimezones.map((tz) => ({ value: tz, label: TIMEZONE_LABELS[tz] ?? tz }))} />
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Permissões da equipe</CardTitle>
          </CardHeader>
          <CardContent className="space-y-3 pt-2">
            <div className="flex items-start justify-between gap-4 rounded-lg border p-4">
              <div className="space-y-1">
                <Label htmlFor="managerBarbers">Gerentes podem gerenciar barbeiros</Label>
                <p className="text-sm text-muted-foreground">
                  Cadastrar e editar barbeiros, jornadas, folgas e os serviços de cada um. Vale a partir da próxima ação do gerente.
                </p>
              </div>
              <Controller control={control} name="managerCanManageBarbers" render={({ field }) => (
                <Switch id="managerBarbers" checked={field.value} onCheckedChange={field.onChange} disabled={!canEdit} />
              )} />
            </div>
            <div className="flex items-start justify-between gap-4 rounded-lg border p-4">
              <div className="space-y-1">
                <Label htmlFor="managerRevenue">Gerentes podem ver o faturamento estimado</Label>
                <p className="text-sm text-muted-foreground">
                  Valores em reais nos Indicadores e nos relatórios. Sem esta opção, o gerente vê apenas as quantidades.
                </p>
              </div>
              <Controller control={control} name="managerCanViewRevenue" render={({ field }) => (
                <Switch id="managerRevenue" checked={field.value} onCheckedChange={field.onChange} disabled={!canEdit} />
              )} />
            </div>
          </CardContent>
          {canEdit && (
            <CardFooter className="justify-end pt-4">
              <Button type="submit" disabled={!formState.isDirty || formState.isSubmitting}>
                {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
                Salvar regras
              </Button>
            </CardFooter>
          )}
        </Card>
      </fieldset>
    </form>
  );
}

function SelectField({ label, name, control, options, hint, disabled }: {
  label: string;
  name: "minAdvanceMinutes" | "slotIntervalMinutes" | "timezone";
  control: Control<Values>;
  options: { value: string; label: string }[];
  hint?: string;
  disabled?: boolean;
}) {
  return (
    <div className="grid gap-1.5">
      <Label htmlFor={name}>{label}</Label>
      <Controller control={control} name={name} render={({ field, fieldState }) => (
        <>
          <Select value={field.value} onValueChange={field.onChange} disabled={disabled}>
            <SelectTrigger id={name} className="h-10 w-full"><SelectValue /></SelectTrigger>
            <SelectContent>
              {options.map((o) => <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>)}
            </SelectContent>
          </Select>
          {fieldState.error ? (
            <p role="alert" className="text-sm text-destructive">{fieldState.error.message}</p>
          ) : hint ? (
            <p className="text-sm text-muted-foreground">{hint}</p>
          ) : null}
        </>
      )} />
    </div>
  );
}
