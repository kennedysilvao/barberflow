"use client";

import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Loader2 } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { PlanCard } from "@/components/platform/plan-card";
import { PublicLinkCard } from "@/components/booking/public-link-card";
import { ImageUpload } from "@/components/media/image-upload";
import { FormField } from "@/components/form/form-field";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { can, useMe } from "@/lib/auth";
import { applyApiError } from "@/lib/form-errors";
import { type Tenant, type TenantProfileInput, useTenant, useTenantLogo, useUpdateTenant } from "@/lib/tenant";

const optional = (max: number) => z.string().trim().max(max, `Use no máximo ${max} caracteres.`);

const schema = z.object({
  tradeName: z.string().trim().min(2, "Informe o nome da barbearia.").max(120),
  legalName: optional(160),
  cnpj: z.string().trim().refine((v) => v === "" || v.replace(/\D/g, "").length === 14, "CNPJ deve ter 14 dígitos."),
  phone: optional(20),
  whatsapp: optional(20),
  email: z.string().trim().refine((v) => v === "" || z.email().safeParse(v).success, "E-mail inválido."),
  postalCode: z.string().trim().refine((v) => v === "" || /^\d{5}-?\d{3}$/.test(v), "CEP inválido."),
  addressStreet: optional(160),
  addressNumber: optional(20),
  addressComplement: optional(80),
  addressDistrict: optional(80),
  city: optional(80),
  state: z.string().trim().refine((v) => v === "" || /^[A-Za-z]{2}$/.test(v), "Use a sigla da UF (ex.: SP)."),
  description: optional(1000),
});
type Values = z.infer<typeof schema>;

function toValues(t: Tenant): Values {
  return {
    tradeName: t.tradeName,
    legalName: t.legalName ?? "",
    cnpj: t.cnpj ?? "",
    phone: t.phone ?? "",
    whatsapp: t.whatsapp ?? "",
    email: t.email ?? "",
    postalCode: t.postalCode ?? "",
    addressStreet: t.addressStreet ?? "",
    addressNumber: t.addressNumber ?? "",
    addressComplement: t.addressComplement ?? "",
    addressDistrict: t.addressDistrict ?? "",
    city: t.city ?? "",
    state: t.state ?? "",
    description: t.description ?? "",
  };
}

function toInput(v: Values): TenantProfileInput {
  const n = (s: string) => (s.trim() === "" ? null : s.trim());
  return {
    tradeName: v.tradeName.trim(),
    legalName: n(v.legalName),
    cnpj: n(v.cnpj),
    phone: n(v.phone),
    whatsapp: n(v.whatsapp),
    email: n(v.email),
    postalCode: n(v.postalCode),
    addressStreet: n(v.addressStreet),
    addressNumber: n(v.addressNumber),
    addressComplement: n(v.addressComplement),
    addressDistrict: n(v.addressDistrict),
    city: n(v.city),
    state: n(v.state)?.toUpperCase() ?? null,
    description: n(v.description),
  };
}

export default function BarbershopPage() {
  const { data: me } = useMe();
  const { data: tenant, isPending, isError } = useTenant();
  const update = useUpdateTenant();
  const logo = useTenantLogo();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, reset, formState } = useForm<Values>({ resolver: zodResolver(schema) });
  const canEdit = can(me, "TENANT_SETTINGS_MANAGE");

  useEffect(() => {
    if (tenant) reset(toValues(tenant));
  }, [tenant, reset]);

  const onSubmit = handleSubmit(async (values) => {
    setFormError(null);
    try {
      const saved = await update.mutateAsync(toInput(values));
      reset(toValues(saved));
      toast.success("Dados da barbearia salvos.");
    } catch (e) {
      setFormError(applyApiError(e, setError, { INVALID_CNPJ: "cnpj" }));
    }
  });

  if (isError) {
    return <Alert variant="destructive"><AlertDescription>Não foi possível carregar os dados da barbearia.</AlertDescription></Alert>;
  }

  return (
    <div className="max-w-3xl">
      <PageHeader title="Barbearia" description="Dados exibidos na sua página pública e usados nas mensagens aos clientes." />
      {isPending ? (
        <Skeleton className="h-96 w-full" />
      ) : (
        <div className="space-y-6">
          {tenant && <PublicLinkCard slug={tenant.slug} />}
          <PlanCard />
          <Card>
            <CardHeader>
              <CardTitle>Logo</CardTitle>
              <CardDescription>Exibido na página pública e no painel. Prefira uma imagem quadrada.</CardDescription>
            </CardHeader>
            <CardContent className="pt-2">
              <ImageUpload url={tenant.logoUrl} alt={`Logo da ${tenant.tradeName}`} disabled={!canEdit}
                uploading={logo.upload.isPending} removing={logo.remove.isPending}
                onUpload={(file) => logo.upload.mutateAsync(file)} onRemove={() => logo.remove.mutateAsync()} />
            </CardContent>
          </Card>
          <form onSubmit={onSubmit} noValidate className="space-y-6">
            {formError && (
              <Alert variant="destructive">
                <AlertDescription>{formError}</AlertDescription>
              </Alert>
            )}
            <fieldset disabled={!canEdit || formState.isSubmitting} className="space-y-6">
              <Card>
                <CardHeader>
                  <CardTitle>Identificação</CardTitle>
                  <CardDescription>
                    Endereço da página: <span className="font-medium text-foreground">/b/{tenant.slug}</span>
                  </CardDescription>
                </CardHeader>
                <CardContent className="grid gap-4 pt-4 sm:grid-cols-2">
                  <div className="sm:col-span-2">
                    <FormField label="Nome fantasia" registration={register("tradeName")} error={formState.errors.tradeName} />
                  </div>
                  <FormField label="Razão social (opcional)" registration={register("legalName")} error={formState.errors.legalName} />
                  <FormField label="CNPJ (opcional)" inputMode="numeric" registration={register("cnpj")} error={formState.errors.cnpj} />
                  <div className="grid gap-1.5 sm:col-span-2">
                    <Label htmlFor="description">Descrição</Label>
                    <textarea
                      id="description"
                      rows={3}
                      className="rounded-lg border border-input bg-transparent px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                      placeholder="Conte um pouco sobre a barbearia."
                      {...register("description")}
                    />
                  </div>
                </CardContent>
              </Card>

              <Card>
                <CardHeader>
                  <CardTitle>Contato</CardTitle>
                </CardHeader>
                <CardContent className="grid gap-4 pt-4 sm:grid-cols-3">
                  <FormField label="Telefone" type="tel" registration={register("phone")} error={formState.errors.phone} />
                  <FormField label="WhatsApp" type="tel" registration={register("whatsapp")} error={formState.errors.whatsapp} />
                  <FormField label="E-mail" type="email" registration={register("email")} error={formState.errors.email} />
                </CardContent>
              </Card>

              <Card>
                <CardHeader>
                  <CardTitle>Endereço</CardTitle>
                </CardHeader>
                <CardContent className="grid gap-4 pt-4 sm:grid-cols-6">
                  <div className="sm:col-span-2">
                    <FormField label="CEP" inputMode="numeric" registration={register("postalCode")} error={formState.errors.postalCode} />
                  </div>
                  <div className="sm:col-span-4">
                    <FormField label="Rua" registration={register("addressStreet")} error={formState.errors.addressStreet} />
                  </div>
                  <div className="sm:col-span-2">
                    <FormField label="Número" registration={register("addressNumber")} error={formState.errors.addressNumber} />
                  </div>
                  <div className="sm:col-span-4">
                    <FormField label="Complemento" registration={register("addressComplement")} error={formState.errors.addressComplement} />
                  </div>
                  <div className="sm:col-span-2">
                    <FormField label="Bairro" registration={register("addressDistrict")} error={formState.errors.addressDistrict} />
                  </div>
                  <div className="sm:col-span-3">
                    <FormField label="Cidade" registration={register("city")} error={formState.errors.city} />
                  </div>
                  <div className="sm:col-span-1">
                    <FormField label="UF" maxLength={2} registration={register("state")} error={formState.errors.state} />
                  </div>
                </CardContent>
                {canEdit && (
                  <CardFooter className="justify-end pt-4">
                    <Button type="submit" disabled={!formState.isDirty || formState.isSubmitting}>
                      {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
                      Salvar alterações
                    </Button>
                  </CardFooter>
                )}
              </Card>
            </fieldset>
          </form>
        </div>
      )}
    </div>
  );
}
