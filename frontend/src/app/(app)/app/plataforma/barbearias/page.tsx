"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ChevronLeft, ChevronRight, Loader2, Plus, Search } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { FormField } from "@/components/form/form-field";
import { AdminOnly } from "@/components/platform/admin-only";
import { SubscriptionBadge, TenantStatusBadge } from "@/components/platform/badges";
import { IntegrationBadge } from "@/components/whatsapp/badges";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { applyApiError } from "@/lib/form-errors";
import {
  SUBSCRIPTION_LABEL,
  type SubscriptionStatus,
  TENANT_STATUS_LABEL,
  type TenantStatus,
  useCreateTenant,
  usePlans,
  useTenants,
} from "@/lib/platform";
import { useDebounced } from "@/lib/use-debounced";

export default function PlatformTenantsPage() {
  return <AdminOnly><TenantList /></AdminOnly>;
}

function TenantList() {
  const router = useRouter();
  const [query, setQuery] = useState("");
  const [status, setStatus] = useState<TenantStatus | "ALL">("ALL");
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const debounced = useDebounced(query, 300);
  const { data, isPending, isError, isPlaceholderData } = useTenants(debounced, status, page);

  return (
    <div className="max-w-6xl">
      <PageHeader title="Barbearias" description="Cadastro, plano, uso e situação de cada barbearia."
        actions={<Button onClick={() => setCreating(true)}><Plus aria-hidden /> Nova barbearia</Button>} />
      <div className="mb-4 flex flex-wrap gap-3">
        <div className="relative w-full max-w-sm">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
          <Input value={query} onChange={(e) => { setQuery(e.target.value); setPage(0); }}
            placeholder="Nome, endereço ou e-mail" aria-label="Buscar barbearia" className="h-10 pl-9" />
        </div>
        <Select value={status} onValueChange={(v) => { setStatus(v as TenantStatus | "ALL"); setPage(0); }}>
          <SelectTrigger className="h-10 w-44" aria-label="Situação"><SelectValue /></SelectTrigger>
          <SelectContent>
            <SelectItem value="ALL">Todas</SelectItem>
            {(Object.keys(TENANT_STATUS_LABEL) as TenantStatus[]).map((s) => (
              <SelectItem key={s} value={s}>{TENANT_STATUS_LABEL[s]}</SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>
      {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar as barbearias.</AlertDescription></Alert>}
      {isPending && <Skeleton className="h-64 w-full" />}
      {data && (
        <Card className={`overflow-hidden py-0 ${isPlaceholderData ? "opacity-70" : ""}`}>
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="border-b bg-muted/50 text-left text-muted-foreground">
                <tr>
                  <th scope="col" className="px-4 py-3 font-medium">Barbearia</th>
                  <th scope="col" className="px-4 py-3 font-medium">Situação</th>
                  <th scope="col" className="px-4 py-3 font-medium">Plano</th>
                  <th scope="col" className="hidden px-4 py-3 text-right font-medium md:table-cell">Acessos</th>
                  <th scope="col" className="hidden px-4 py-3 text-right font-medium md:table-cell">Agend. (30 dias)</th>
                  <th scope="col" className="hidden px-4 py-3 font-medium lg:table-cell">WhatsApp</th>
                </tr>
              </thead>
              <tbody>
                {data.items.length === 0 && (
                  <tr><td colSpan={6} className="px-4 py-8 text-center text-muted-foreground">Nenhuma barbearia encontrada.</td></tr>
                )}
                {data.items.map((t) => (
                  <tr key={t.id} className="cursor-pointer border-b last:border-0 hover:bg-muted/40"
                    onClick={() => router.push(`/app/plataforma/barbearias/${t.id}`)}>
                    <td className="px-4 py-3">
                      <Link href={`/app/plataforma/barbearias/${t.id}`} onClick={(e) => e.stopPropagation()}
                        className="font-medium underline-offset-4 hover:underline">{t.tradeName}</Link>
                      <p className="text-xs text-muted-foreground">/{t.slug}{t.email ? ` · ${t.email}` : ""}</p>
                    </td>
                    <td className="px-4 py-3"><TenantStatusBadge status={t.status} /></td>
                    <td className="px-4 py-3">
                      <p>{t.subscription?.plan?.name ?? "—"}</p>
                      <SubscriptionBadge status={t.subscription?.status} />
                    </td>
                    <td className="hidden px-4 py-3 text-right tabular-nums md:table-cell">{t.usage.activeUsers}</td>
                    <td className="hidden px-4 py-3 text-right tabular-nums md:table-cell">{t.usage.appointmentsLast30Days}</td>
                    <td className="hidden px-4 py-3 lg:table-cell">
                      <IntegrationBadge status={t.whatsapp.status ?? "NOT_CONFIGURED"} />
                      {t.whatsapp.failuresLast7Days > 0 && (
                        <p className="mt-1 text-xs text-destructive">{t.whatsapp.failuresLast7Days} falha(s) em 7 dias</p>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {data.totalPages > 1 && (
            <div className="flex items-center justify-between border-t px-4 py-2 text-sm text-muted-foreground">
              <span>{data.totalItems} barbearias · página {data.page + 1} de {data.totalPages}</span>
              <div className="flex gap-1">
                <Button variant="ghost" size="icon" aria-label="Página anterior" disabled={page === 0}
                  onClick={() => setPage((p) => p - 1)}><ChevronLeft aria-hidden /></Button>
                <Button variant="ghost" size="icon" aria-label="Próxima página" disabled={page + 1 >= data.totalPages}
                  onClick={() => setPage((p) => p + 1)}><ChevronRight aria-hidden /></Button>
              </div>
            </div>
          )}
        </Card>
      )}
      <CreateTenantDialog open={creating} onOpenChange={setCreating}
        onCreated={(id) => router.push(`/app/plataforma/barbearias/${id}`)} />
    </div>
  );
}

const schema = z.object({
  barbershopName: z.string().trim().min(2, "Informe o nome da barbearia.").max(120),
  slug: z.string().trim().regex(/^[a-z0-9]([a-z0-9-]{1,48}[a-z0-9])$/, "Use de 3 a 50 letras minúsculas, números ou hífens."),
  phone: z.string().trim().max(20),
  ownerName: z.string().trim().min(2, "Informe o nome do proprietário.").max(120),
  email: z.email("E-mail inválido.").max(254),
  planId: z.string(),
  subscriptionStatus: z.enum(["TRIAL", "ACTIVE", "PAST_DUE", "SUSPENDED", "CANCELLED"]),
});
type Values = z.infer<typeof schema>;

function CreateTenantDialog({ open, onOpenChange, onCreated }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onCreated: (id: string) => void;
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90dvh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Nova barbearia</DialogTitle>
          <DialogDescription>
            O proprietário recebe por e-mail um link para definir a própria senha (válido por 72 horas).
          </DialogDescription>
        </DialogHeader>
        {open && <CreateTenantForm onDone={(id) => { onOpenChange(false); onCreated(id); }} />}
      </DialogContent>
    </Dialog>
  );
}

function CreateTenantForm({ onDone }: { onDone: (id: string) => void }) {
  const create = useCreateTenant();
  const plans = usePlans();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, control, handleSubmit, setError, formState } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: { barbershopName: "", slug: "", phone: "", ownerName: "", email: "", planId: "default", subscriptionStatus: "TRIAL" },
  });

  const submit = handleSubmit(async (v) => {
    setFormError(null);
    try {
      const created = await create.mutateAsync({ ...v, planId: v.planId === "default" ? null : v.planId });
      toast.success("Barbearia cadastrada. O link de acesso foi enviado ao proprietário.");
      onDone(created.summary.id);
    } catch (e) {
      setFormError(applyApiError(e, setError, { SLUG_TAKEN: "slug", INVALID_SLUG: "slug", EMAIL_TAKEN: "email", PLAN_INACTIVE: "planId" }));
    }
  });

  const activePlans = (plans.data ?? []).filter((p) => p.active);

  return (
    <form onSubmit={submit} noValidate className="grid gap-4">
      {formError && <Alert variant="destructive"><AlertDescription>{formError}</AlertDescription></Alert>}
      <FormField label="Nome da barbearia" registration={register("barbershopName")} error={formState.errors.barbershopName} />
      <FormField label="Endereço da página" registration={register("slug")} error={formState.errors.slug}
        hint="Aparece em /b/endereco. Não pode ser alterado depois." autoCapitalize="none" spellCheck={false} />
      <FormField label="Telefone (opcional)" registration={register("phone")} error={formState.errors.phone} inputMode="tel" />
      <FormField label="Nome do proprietário" registration={register("ownerName")} error={formState.errors.ownerName} />
      <FormField label="E-mail do proprietário" type="email" registration={register("email")} error={formState.errors.email} />
      <div className="grid gap-4 sm:grid-cols-2">
        <div className="grid gap-1.5">
          <Label htmlFor="planId">Plano</Label>
          <Controller control={control} name="planId" render={({ field }) => (
            <Select value={field.value} onValueChange={field.onChange}>
              <SelectTrigger id="planId" className="h-10"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="default">Plano padrão</SelectItem>
                {activePlans.map((p) => <SelectItem key={p.id} value={p.id}>{p.name}</SelectItem>)}
              </SelectContent>
            </Select>
          )} />
          {formState.errors.planId && <p role="alert" className="text-sm text-destructive">{formState.errors.planId.message}</p>}
        </div>
        <div className="grid gap-1.5">
          <Label htmlFor="subscriptionStatus">Assinatura</Label>
          <Controller control={control} name="subscriptionStatus" render={({ field }) => (
            <Select value={field.value} onValueChange={field.onChange}>
              <SelectTrigger id="subscriptionStatus" className="h-10"><SelectValue /></SelectTrigger>
              <SelectContent>
                {(Object.keys(SUBSCRIPTION_LABEL) as SubscriptionStatus[]).map((s) => (
                  <SelectItem key={s} value={s}>{SUBSCRIPTION_LABEL[s]}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )} />
        </div>
      </div>
      <DialogFooter>
        <Button type="submit" disabled={formState.isSubmitting}>
          {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
          Cadastrar e enviar acesso
        </Button>
      </DialogFooter>
    </form>
  );
}
