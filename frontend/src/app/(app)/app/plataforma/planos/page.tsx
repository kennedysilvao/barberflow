"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Loader2, Plus, Star } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { ConfirmDialog } from "@/components/feedback/confirm-dialog";
import { FormField } from "@/components/form/form-field";
import { AdminOnly } from "@/components/platform/admin-only";
import { ToneBadge } from "@/components/whatsapp/badges";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { ApiError } from "@/lib/api";
import { applyApiError } from "@/lib/form-errors";
import { centsToInput, formatMoney, parseMoney } from "@/lib/format";
import { limitText, type Plan, useMakeDefaultPlan, usePlans, useSavePlan } from "@/lib/platform";

export default function PlatformPlansPage() {
  return <AdminOnly><Plans /></AdminOnly>;
}

function Plans() {
  const { data, isPending, isError } = usePlans();
  const makeDefault = useMakeDefaultPlan();
  const [editing, setEditing] = useState<Plan | null>(null);
  const [creating, setCreating] = useState(false);

  return (
    <div className="max-w-5xl">
      <PageHeader title="Planos e limites"
        description="Limites valem para novos cadastros de barbeiros e acessos. O preço é informativo: não há cobrança automática."
        actions={<Button onClick={() => setCreating(true)}><Plus aria-hidden /> Novo plano</Button>} />
      {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar os planos.</AlertDescription></Alert>}
      {isPending && <Skeleton className="h-48 w-full" />}
      {data && (
        <Card className="overflow-hidden py-0">
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="border-b bg-muted/50 text-left text-muted-foreground">
                <tr>
                  <th scope="col" className="px-4 py-3 font-medium">Plano</th>
                  <th scope="col" className="px-4 py-3 text-right font-medium">Preço/mês</th>
                  <th scope="col" className="px-4 py-3 text-right font-medium">Barbeiros</th>
                  <th scope="col" className="px-4 py-3 text-right font-medium">Acessos</th>
                  <th scope="col" className="px-4 py-3 font-medium">WhatsApp</th>
                  <th scope="col" className="px-4 py-3 text-right font-medium">Barbearias</th>
                  <th scope="col" className="px-4 py-3"><span className="sr-only">Ações</span></th>
                </tr>
              </thead>
              <tbody className="divide-y">
                {data.map((p) => (
                  <tr key={p.id} className={p.active ? "" : "text-muted-foreground"}>
                    <td className="px-4 py-3">
                      <p className="font-medium">{p.name}</p>
                      <p className="flex flex-wrap items-center gap-1.5 font-mono text-xs text-muted-foreground">
                        {p.code}
                        {p.defaultPlan && <ToneBadge tone="ok"><Star className="size-3" aria-hidden /> Padrão</ToneBadge>}
                        {!p.active && <ToneBadge tone="muted">Inativo</ToneBadge>}
                      </p>
                    </td>
                    <td className="px-4 py-3 text-right tabular-nums">{p.priceCents == null ? "—" : formatMoney(p.priceCents)}</td>
                    <td className="px-4 py-3 text-right tabular-nums">{limitText(p.maxBarbers)}</td>
                    <td className="px-4 py-3 text-right tabular-nums">{limitText(p.maxStaffUsers)}</td>
                    <td className="px-4 py-3">{p.whatsappEnabled ? "Incluído" : "Não incluído"}</td>
                    <td className="px-4 py-3 text-right tabular-nums">{p.tenants}</td>
                    <td className="px-4 py-3 text-right">
                      <div className="flex justify-end gap-1">
                        {!p.defaultPlan && p.active && (
                          <ConfirmDialog
                            trigger={<Button variant="ghost" size="sm">Tornar padrão</Button>}
                            title={`Tornar "${p.name}" o plano padrão?`}
                            description="Novas barbearias passam a começar neste plano. As atuais não mudam."
                            confirmLabel="Tornar padrão"
                            onConfirm={async () => {
                              try {
                                await makeDefault.mutateAsync(p.id);
                                toast.success("Plano padrão alterado.");
                              } catch (e) {
                                toast.error(e instanceof ApiError ? e.message : "Não foi possível alterar.");
                              }
                            }} />
                        )}
                        <Button variant="outline" size="sm" onClick={() => setEditing(p)}>Editar</Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Card>
      )}
      <PlanDialog open={creating} onOpenChange={setCreating} />
      <PlanDialog open={!!editing} onOpenChange={(o) => !o && setEditing(null)} plan={editing ?? undefined} />
    </div>
  );
}

const limit = z.string().trim().refine((v) => v === "" || (/^\d+$/.test(v) && +v >= 1 && +v <= 1000),
  "Use de 1 a 1000, ou deixe em branco para não limitar.");

const schema = z.object({
  code: z.string().trim(),
  name: z.string().trim().min(2, "Informe o nome.").max(80, "Use no máximo 80 caracteres."),
  description: z.string().trim().max(500, "Use no máximo 500 caracteres."),
  price: z.string().trim().refine((v) => v === "" || parseMoney(v) !== null, "Informe um preço válido (ex.: 99,90) ou deixe em branco."),
  maxBarbers: limit,
  maxStaffUsers: limit,
  whatsappEnabled: z.boolean(),
  active: z.boolean(),
});
type Values = z.infer<typeof schema>;

function PlanDialog({ open, onOpenChange, plan }: { open: boolean; onOpenChange: (o: boolean) => void; plan?: Plan }) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90dvh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{plan ? `Editar ${plan.name}` : "Novo plano"}</DialogTitle>
          <DialogDescription>
            Reduzir um limite não remove barbeiros nem acessos existentes; apenas impede novos cadastros acima do limite.
          </DialogDescription>
        </DialogHeader>
        {open && <PlanForm plan={plan} onDone={() => onOpenChange(false)} />}
      </DialogContent>
    </Dialog>
  );
}

function PlanForm({ plan, onDone }: { plan?: Plan; onDone: () => void }) {
  const save = useSavePlan();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, control, handleSubmit, setError, formState } = useForm<Values>({
    resolver: zodResolver(schema.refine((v) => !!plan || /^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$/.test(v.code),
      { path: ["code"], message: "Use de 3 a 40 letras minúsculas, números ou hífens." })),
    defaultValues: {
      code: plan?.code ?? "",
      name: plan?.name ?? "",
      description: plan?.description ?? "",
      price: plan?.priceCents == null ? "" : centsToInput(plan.priceCents),
      maxBarbers: plan?.maxBarbers == null ? "" : String(plan.maxBarbers),
      maxStaffUsers: plan?.maxStaffUsers == null ? "" : String(plan.maxStaffUsers),
      whatsappEnabled: plan?.whatsappEnabled ?? true,
      active: plan?.active ?? true,
    },
  });
  const submit = handleSubmit(async (v) => {
    setFormError(null);
    const num = (s: string) => (s === "" ? null : Number(s));
    try {
      await save.mutateAsync({
        id: plan?.id,
        code: plan ? undefined : v.code,
        active: v.active,
        terms: {
          name: v.name, description: v.description || null, priceCents: v.price === "" ? null : parseMoney(v.price),
          maxBarbers: num(v.maxBarbers), maxStaffUsers: num(v.maxStaffUsers), whatsappEnabled: v.whatsappEnabled,
        },
      });
      toast.success(plan ? "Plano atualizado." : "Plano criado.");
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, setError, { PLAN_CODE_TAKEN: "code" }));
    }
  });
  return (
    <form onSubmit={submit} noValidate className="grid gap-4">
      {formError && <Alert variant="destructive"><AlertDescription>{formError}</AlertDescription></Alert>}
      {!plan && (
        <FormField label="Código" registration={register("code")} error={formState.errors.code}
          hint="Identificador fixo, ex.: basico, profissional." autoCapitalize="none" spellCheck={false} />
      )}
      <FormField label="Nome" registration={register("name")} error={formState.errors.name} />
      <div className="grid gap-1.5">
        <Label htmlFor="plan-description">Descrição (opcional)</Label>
        <Textarea id="plan-description" maxLength={500} {...register("description")} />
      </div>
      <FormField label="Preço mensal (informativo)" inputMode="decimal" registration={register("price")}
        error={formState.errors.price} placeholder="Ex.: 99,90" />
      <div className="grid gap-4 sm:grid-cols-2">
        <FormField label="Máximo de barbeiros ativos" inputMode="numeric" registration={register("maxBarbers")}
          error={formState.errors.maxBarbers} placeholder="Sem limite" />
        <FormField label="Máximo de acessos da equipe" inputMode="numeric" registration={register("maxStaffUsers")}
          error={formState.errors.maxStaffUsers} placeholder="Sem limite" hint="Inclui o proprietário e convites pendentes." />
      </div>
      <SwitchRow control={control} name="whatsappEnabled" label="Mensagens automáticas pelo WhatsApp" />
      {plan && (
        <SwitchRow control={control} name="active" label="Plano ativo"
          hint={plan.defaultPlan ? "O plano padrão não pode ser desativado." : "Planos inativos não podem ser atribuídos a novas barbearias."} />
      )}
      <DialogFooter>
        <Button type="submit" disabled={formState.isSubmitting}>
          {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
          {plan ? "Salvar" : "Criar plano"}
        </Button>
      </DialogFooter>
    </form>
  );
}

function SwitchRow({ control, name, label, hint }: {
  control: ReturnType<typeof useForm<Values>>["control"];
  name: "whatsappEnabled" | "active";
  label: string;
  hint?: string;
}) {
  const id = `plan-${name}`;
  return (
    <div className="flex items-start justify-between gap-4 rounded-lg border p-3">
      <div className="space-y-1">
        <Label htmlFor={id}>{label}</Label>
        {hint && <p className="text-xs text-muted-foreground">{hint}</p>}
      </div>
      <Controller control={control} name={name} render={({ field }) => (
        <Switch id={id} checked={field.value} onCheckedChange={field.onChange} />
      )} />
    </div>
  );
}
