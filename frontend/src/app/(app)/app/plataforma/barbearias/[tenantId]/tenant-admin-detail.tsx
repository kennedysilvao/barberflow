"use client";

import Link from "next/link";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ArrowLeft, ExternalLink, Loader2, Lock, Mail, MessageCircle, Unlock } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { ConfirmDialog } from "@/components/feedback/confirm-dialog";
import { FormField } from "@/components/form/form-field";
import { AdminOnly } from "@/components/platform/admin-only";
import { SubscriptionBadge, TenantStatusBadge } from "@/components/platform/badges";
import { IntegrationBadge } from "@/components/whatsapp/badges";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Textarea } from "@/components/ui/textarea";
import { ApiError } from "@/lib/api";
import { applyApiError } from "@/lib/form-errors";
import { formatInstantDateTime } from "@/lib/format";
import {
  SUBSCRIPTION_LABEL,
  type SubscriptionStatus,
  type TenantDetail,
  usageText,
  useActivateTenant,
  useBlockTenant,
  useChangeSubscription,
  usePlans,
  useSendOwnerAccess,
  useTenantDetail,
  useTenantMembers,
  useUpdateTenantProfile,
} from "@/lib/platform";

const ROLE_LABEL = { OWNER: "Proprietário", MANAGER: "Gerente", BARBER: "Barbeiro" } as const;

export function TenantAdminDetail({ tenantId }: { tenantId: string }) {
  return <AdminOnly><Detail tenantId={tenantId} /></AdminOnly>;
}

function Detail({ tenantId }: { tenantId: string }) {
  const detail = useTenantDetail(tenantId);
  if (detail.isError) {
    return <Alert variant="destructive" className="max-w-5xl"><AlertDescription>Barbearia não encontrada.</AlertDescription></Alert>;
  }
  if (detail.isPending) return <Skeleton className="h-96 w-full max-w-5xl" />;
  const d = detail.data;
  const s = d.summary;
  return (
    <div className="max-w-5xl space-y-6">
      <Button asChild variant="ghost" size="sm" className="-ml-2">
        <Link href="/app/plataforma/barbearias"><ArrowLeft aria-hidden /> Barbearias</Link>
      </Button>
      <PageHeader title={s.tradeName}
        description={`/${s.slug} · cadastrada em ${formatInstantDateTime(s.createdAt)}`}
        actions={<div className="flex flex-wrap gap-2"><SubscriptionBadge status={s.subscription?.status} /><TenantStatusBadge status={s.status} /></div>} />

      <StatusCard data={d} tenantId={tenantId} />

      <div className="grid gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle>Uso e limites</CardTitle>
            <CardDescription>Limites valem para novos cadastros; o que já existe é mantido.</CardDescription>
          </CardHeader>
          <CardContent>
            <dl className="grid grid-cols-2 gap-4 text-sm">
              <Info label="Barbeiros ativos" value={usageText(d.limits.activeBarbers, d.limits.maxBarbers)} />
              <Info label="Acessos da equipe" value={usageText(d.limits.staffUsers, d.limits.maxStaffUsers)} />
              <Info label="Agendamentos (total)" value={String(s.usage.appointments)} />
              <Info label="Agendamentos (30 dias)" value={String(s.usage.appointmentsLast30Days)} />
              <Info label="WhatsApp no plano" value={d.limits.whatsappEnabled ? "Incluído" : "Não incluído"} />
            </dl>
          </CardContent>
        </Card>
        <Card>
          <CardHeader className="flex flex-row items-start justify-between gap-3">
            <div className="space-y-1.5">
              <CardTitle>WhatsApp</CardTitle>
              <CardDescription>{s.whatsapp.displayPhoneNumber ?? "Sem número conectado"}</CardDescription>
            </div>
            <IntegrationBadge status={s.whatsapp.status ?? "NOT_CONFIGURED"} />
          </CardHeader>
          <CardContent className="space-y-3 text-sm">
            <p className={s.whatsapp.failuresLast7Days > 0 ? "text-destructive" : "text-muted-foreground"}>
              {s.whatsapp.failuresLast7Days} falha(s) de envio nos últimos 7 dias.
            </p>
            <Button variant="outline" size="sm" asChild>
              <Link href={`/app/plataforma/whatsapp/${tenantId}`}><MessageCircle aria-hidden /> Configurar WhatsApp</Link>
            </Button>
          </CardContent>
        </Card>
      </div>

      <SubscriptionForm key={`${s.subscription?.plan?.id}-${s.subscription?.status}`} data={d} tenantId={tenantId} />
      <AccessCard data={d} tenantId={tenantId} />
      <ProfileForm key={d.profile.tradeName + d.profile.email} data={d} tenantId={tenantId} />
    </div>
  );
}

function Info({ label, value }: { label: string; value: string | null | undefined }) {
  return (
    <div>
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="font-medium tabular-nums">{value || "—"}</dd>
    </div>
  );
}

// ---------------------------------------------------------------- situação

function StatusCard({ data, tenantId }: { data: TenantDetail; tenantId: string }) {
  const activate = useActivateTenant(tenantId);
  const [blocking, setBlocking] = useState(false);
  const blocked = data.summary.status !== "ACTIVE";
  return (
    <Card>
      <CardHeader>
        <CardTitle>Situação da conta</CardTitle>
        <CardDescription>
          Bloquear encerra na hora o acesso da equipe e tira do ar a página de agendamento e os links dos clientes.
          Nenhum dado é apagado e as mensagens automáticas param.
        </CardDescription>
      </CardHeader>
      <CardContent>
        {blocked ? (
          <Alert variant="destructive">
            <Lock aria-hidden />
            <AlertTitle>Barbearia bloqueada{data.statusChangedAt ? ` em ${formatInstantDateTime(data.statusChangedAt)}` : ""}</AlertTitle>
            <AlertDescription>Motivo (interno): {data.statusReason ?? "—"}</AlertDescription>
          </Alert>
        ) : (
          <p className="text-sm text-muted-foreground">
            Ativa{data.statusChangedAt ? ` desde ${formatInstantDateTime(data.statusChangedAt)}` : ""}. Página pública:{" "}
            <a href={`/b/${data.summary.slug}`} target="_blank" rel="noreferrer" className="inline-flex items-center gap-1 underline underline-offset-4">
              /b/{data.summary.slug} <ExternalLink className="size-3" aria-hidden />
            </a>
          </p>
        )}
      </CardContent>
      <CardFooter className="justify-end pt-4">
        {blocked ? (
          <ConfirmDialog
            trigger={<Button disabled={activate.isPending}><Unlock aria-hidden /> Reativar</Button>}
            title="Reativar a barbearia?"
            description="A equipe volta a entrar e a página de agendamento volta ao ar."
            confirmLabel="Reativar"
            onConfirm={async () => {
              try {
                await activate.mutateAsync(undefined);
                toast.success("Barbearia reativada.");
              } catch (e) {
                toast.error(e instanceof ApiError ? e.message : "Não foi possível reativar.");
              }
            }} />
        ) : (
          <Button variant="destructive" onClick={() => setBlocking(true)}><Lock aria-hidden /> Bloquear</Button>
        )}
      </CardFooter>
      <BlockDialog open={blocking} onOpenChange={setBlocking} tenantId={tenantId} name={data.summary.tradeName} />
    </Card>
  );
}

function BlockDialog({ open, onOpenChange, tenantId, name }: {
  open: boolean; onOpenChange: (o: boolean) => void; tenantId: string; name: string;
}) {
  const block = useBlockTenant(tenantId);
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const submit = async () => {
    if (!reason.trim()) {
      setError("Informe o motivo do bloqueio.");
      return;
    }
    try {
      await block.mutateAsync(reason.trim());
      toast.success("Barbearia bloqueada.");
      setReason("");
      onOpenChange(false);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Não foi possível bloquear.");
    }
  };
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Bloquear {name}?</DialogTitle>
          <DialogDescription>
            A equipe é desconectada imediatamente e não consegue entrar. A página pública sai do ar.
          </DialogDescription>
        </DialogHeader>
        <div className="grid gap-1.5">
          <Label htmlFor="reason">Motivo (fica só na plataforma e na auditoria)</Label>
          <Textarea id="reason" value={reason} maxLength={300} onChange={(e) => { setReason(e.target.value); setError(null); }}
            aria-invalid={!!error} aria-describedby={error ? "reason-error" : undefined} />
          {error && <p id="reason-error" role="alert" className="text-sm text-destructive">{error}</p>}
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancelar</Button>
          <Button variant="destructive" onClick={submit} disabled={block.isPending}>
            {block.isPending && <Loader2 className="animate-spin" aria-hidden />}
            Bloquear
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

// ---------------------------------------------------------------- assinatura

const subscriptionSchema = z.object({
  planId: z.string().min(1, "Escolha o plano."),
  status: z.enum(["TRIAL", "ACTIVE", "PAST_DUE", "SUSPENDED", "CANCELLED"]),
  trialEndsAt: z.string(),
  currentPeriodEnd: z.string(),
  notes: z.string().max(500, "Use no máximo 500 caracteres."),
});
type SubscriptionValues = z.infer<typeof subscriptionSchema>;

function SubscriptionForm({ data, tenantId }: { data: TenantDetail; tenantId: string }) {
  const plans = usePlans();
  const change = useChangeSubscription(tenantId);
  const sub = data.summary.subscription;
  const [formError, setFormError] = useState<string | null>(null);
  const { control, register, handleSubmit, setError, reset, formState } = useForm<SubscriptionValues>({
    resolver: zodResolver(subscriptionSchema),
    defaultValues: {
      planId: sub?.plan?.id ?? "",
      status: sub?.status ?? "ACTIVE",
      trialEndsAt: sub?.trialEndsAt ?? "",
      currentPeriodEnd: sub?.currentPeriodEnd ?? "",
      notes: sub?.notes ?? "",
    },
  });
  const submit = handleSubmit(async (v) => {
    setFormError(null);
    try {
      await change.mutateAsync({
        planId: v.planId, status: v.status, trialEndsAt: v.trialEndsAt || null,
        currentPeriodEnd: v.currentPeriodEnd || null, notes: v.notes.trim() || null,
      });
      reset(v);
      toast.success("Assinatura atualizada.");
    } catch (e) {
      setFormError(applyApiError(e, setError, { PLAN_INACTIVE: "planId", INVALID_SUBSCRIPTION_DATES: "currentPeriodEnd" }));
    }
  });
  const options = (plans.data ?? []).filter((p) => p.active || p.id === sub?.plan?.id);
  return (
    <form onSubmit={submit} noValidate>
      <Card>
        <CardHeader>
          <CardTitle>Assinatura</CardTitle>
          <CardDescription>
            Controle manual (sem cobrança automática). A situação da assinatura é informativa: para impedir o acesso, bloqueie a conta.
          </CardDescription>
        </CardHeader>
        <CardContent className="grid gap-4 sm:grid-cols-2">
          {formError && <Alert variant="destructive" className="sm:col-span-2"><AlertDescription>{formError}</AlertDescription></Alert>}
          <div className="grid gap-1.5">
            <Label htmlFor="sub-plan">Plano</Label>
            <Controller control={control} name="planId" render={({ field }) => (
              <Select value={field.value} onValueChange={field.onChange}>
                <SelectTrigger id="sub-plan" className="h-10"><SelectValue placeholder="Escolha" /></SelectTrigger>
                <SelectContent>
                  {options.map((p) => (
                    <SelectItem key={p.id} value={p.id}>{p.name}{p.active ? "" : " (inativo)"}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )} />
            {formState.errors.planId && <p role="alert" className="text-sm text-destructive">{formState.errors.planId.message}</p>}
          </div>
          <div className="grid gap-1.5">
            <Label htmlFor="sub-status">Situação</Label>
            <Controller control={control} name="status" render={({ field }) => (
              <Select value={field.value} onValueChange={field.onChange}>
                <SelectTrigger id="sub-status" className="h-10"><SelectValue /></SelectTrigger>
                <SelectContent>
                  {(Object.keys(SUBSCRIPTION_LABEL) as SubscriptionStatus[]).map((s) => (
                    <SelectItem key={s} value={s}>{SUBSCRIPTION_LABEL[s]}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )} />
          </div>
          <FormField label="Fim do teste (opcional)" type="date" registration={register("trialEndsAt")}
            error={formState.errors.trialEndsAt} />
          <FormField label="Pago até (opcional)" type="date" registration={register("currentPeriodEnd")}
            error={formState.errors.currentPeriodEnd} />
          <div className="grid gap-1.5 sm:col-span-2">
            <Label htmlFor="sub-notes">Observações internas</Label>
            <Textarea id="sub-notes" maxLength={500} {...register("notes")} placeholder="Ex.: forma de pagamento, negociação" />
            <p className="text-xs text-muted-foreground">Não aparecem para a barbearia.</p>
          </div>
        </CardContent>
        <CardFooter className="justify-end pt-4">
          <Button type="submit" disabled={!formState.isDirty || formState.isSubmitting}>
            {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
            Salvar assinatura
          </Button>
        </CardFooter>
      </Card>
    </form>
  );
}

// ---------------------------------------------------------------- acessos

function AccessCard({ data, tenantId }: { data: TenantDetail; tenantId: string }) {
  const members = useTenantMembers(tenantId);
  const sendAccess = useSendOwnerAccess(tenantId);
  const owner = data.owners[0];
  return (
    <Card>
      <CardHeader>
        <CardTitle>Acessos</CardTitle>
        <CardDescription>
          {owner ? `Proprietário: ${owner.fullName} (${owner.email}) · último acesso ${owner.lastLoginAt ? formatInstantDateTime(owner.lastLoginAt) : "nunca"}` : "Sem proprietário."}
        </CardDescription>
      </CardHeader>
      <CardContent>
        {members.isPending && <Skeleton className="h-24 w-full" />}
        {members.data && (
          <div className="overflow-x-auto rounded-lg border">
            <table className="w-full text-sm">
              <thead className="border-b bg-muted/50 text-left text-muted-foreground">
                <tr>
                  <th scope="col" className="px-3 py-2 font-medium">Nome</th>
                  <th scope="col" className="px-3 py-2 font-medium">Perfil</th>
                  <th scope="col" className="hidden px-3 py-2 font-medium sm:table-cell">Último acesso</th>
                </tr>
              </thead>
              <tbody className="divide-y">
                {members.data.map((m) => (
                  <tr key={m.membershipId}>
                    <td className="px-3 py-2">
                      <p className="font-medium">{m.fullName}</p>
                      <p className="text-xs text-muted-foreground">{m.email}</p>
                    </td>
                    <td className="px-3 py-2">
                      {ROLE_LABEL[m.role]}
                      {m.status !== "ACTIVE" && <Badge variant="secondary" className="ml-2">Inativo</Badge>}
                    </td>
                    <td className="hidden px-3 py-2 text-muted-foreground sm:table-cell">
                      {m.lastLoginAt ? formatInstantDateTime(m.lastLoginAt) : "Nunca"}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </CardContent>
      {owner && (
        <CardFooter className="justify-end pt-4">
          <ConfirmDialog
            trigger={<Button variant="outline" disabled={sendAccess.isPending}><Mail aria-hidden /> Enviar link de acesso</Button>}
            title="Enviar link de acesso ao proprietário?"
            description={`${owner.email} recebe um link para definir uma nova senha (válido por 72 horas). A senha atual continua valendo até ser trocada.`}
            confirmLabel="Enviar"
            onConfirm={async () => {
              try {
                await sendAccess.mutateAsync();
                toast.success("Link enviado.");
              } catch (e) {
                toast.error(e instanceof ApiError ? e.message : "Não foi possível enviar.");
              }
            }} />
        </CardFooter>
      )}
    </Card>
  );
}

// ---------------------------------------------------------------- dados cadastrais

const profileSchema = z.object({
  tradeName: z.string().trim().min(2, "Informe o nome da barbearia.").max(120),
  legalName: z.string().trim().max(160),
  cnpj: z.string().trim().refine((v) => v === "" || v.replace(/\D/g, "").length === 14, "CNPJ inválido."),
  phone: z.string().trim().max(20),
  email: z.string().trim().max(254).refine((v) => v === "" || z.email().safeParse(v).success, "E-mail inválido."),
  city: z.string().trim().max(80),
  state: z.string().trim().refine((v) => v === "" || /^[A-Za-z]{2}$/.test(v), "UF inválida."),
});
type ProfileValues = z.infer<typeof profileSchema>;

function ProfileForm({ data, tenantId }: { data: TenantDetail; tenantId: string }) {
  const update = useUpdateTenantProfile(tenantId);
  const p = data.profile;
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, reset, formState } = useForm<ProfileValues>({
    resolver: zodResolver(profileSchema),
    defaultValues: {
      tradeName: p.tradeName, legalName: p.legalName ?? "", cnpj: p.cnpj ?? "", phone: p.phone ?? "",
      email: p.email ?? "", city: p.city ?? "", state: p.state ?? "",
    },
  });
  const submit = handleSubmit(async (v) => {
    setFormError(null);
    const empty = (s: string) => (s.trim() === "" ? null : s.trim());
    try {
      // O PUT substitui todos os dados cadastrais: os campos não exibidos aqui são reenviados como estão.
      await update.mutateAsync({
        tradeName: v.tradeName.trim(), legalName: empty(v.legalName), cnpj: empty(v.cnpj), phone: empty(v.phone),
        whatsapp: p.whatsapp, email: empty(v.email), addressStreet: p.addressStreet, addressNumber: p.addressNumber,
        addressComplement: p.addressComplement, addressDistrict: p.addressDistrict, city: empty(v.city),
        state: empty(v.state), postalCode: p.postalCode, description: p.description,
      });
      reset(v);
      toast.success("Dados atualizados.");
    } catch (e) {
      setFormError(applyApiError(e, setError, { INVALID_CNPJ: "cnpj" }));
    }
  });
  return (
    <form onSubmit={submit} noValidate>
      <Card>
        <CardHeader>
          <CardTitle>Dados cadastrais</CardTitle>
          <CardDescription>O endereço da página (/{p.slug}) não muda. Endereço completo, logo e descrição são editados pelo proprietário.</CardDescription>
        </CardHeader>
        <CardContent className="grid gap-4 sm:grid-cols-2">
          {formError && <Alert variant="destructive" className="sm:col-span-2"><AlertDescription>{formError}</AlertDescription></Alert>}
          <FormField label="Nome fantasia" registration={register("tradeName")} error={formState.errors.tradeName} />
          <FormField label="Razão social" registration={register("legalName")} error={formState.errors.legalName} />
          <FormField label="CNPJ" inputMode="numeric" registration={register("cnpj")} error={formState.errors.cnpj} />
          <FormField label="Telefone" inputMode="tel" registration={register("phone")} error={formState.errors.phone} />
          <FormField label="E-mail de contato" type="email" registration={register("email")} error={formState.errors.email} />
          <div className="grid grid-cols-[1fr_5rem] gap-3">
            <FormField label="Cidade" registration={register("city")} error={formState.errors.city} />
            <FormField label="UF" maxLength={2} registration={register("state")} error={formState.errors.state} />
          </div>
        </CardContent>
        <CardFooter className="justify-end pt-4">
          <Button type="submit" disabled={!formState.isDirty || formState.isSubmitting}>
            {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
            Salvar dados
          </Button>
        </CardFooter>
      </Card>
    </form>
  );
}

