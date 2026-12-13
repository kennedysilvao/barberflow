"use client";

import Link from "next/link";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ArrowLeft, Loader2, RefreshCw, ShieldAlert, Unplug } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { ConfirmDialog } from "@/components/feedback/confirm-dialog";
import { EmptyState } from "@/components/feedback/empty-state";
import { FormField } from "@/components/form/form-field";
import { IntegrationBadge, TemplateStatusBadge } from "@/components/whatsapp/badges";
import { TemplateVariablesHelp } from "@/components/whatsapp/template-variables";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiError } from "@/lib/api";
import { useMe } from "@/lib/auth";
import { applyApiError } from "@/lib/form-errors";
import { formatInstantDateTime } from "@/lib/format";
import {
  type AdminWhatsAppDetail,
  PURPOSE_LABEL,
  useAdminWhatsApp,
  useConfigureWhatsApp,
  useDisconnectWhatsApp,
  useValidateWhatsApp,
} from "@/lib/whatsapp";

export function PlatformWhatsAppDetail({ tenantId }: { tenantId: string }) {
  const { data: me } = useMe();
  const detail = useAdminWhatsApp(tenantId);
  if (me && !me.superAdmin) {
    return <EmptyState icon={ShieldAlert} title="Acesso restrito" description="Esta área é exclusiva da equipe da plataforma." />;
  }
  if (detail.isError) {
    return <Alert variant="destructive" className="max-w-4xl"><AlertDescription>Barbearia não encontrada ou indisponível.</AlertDescription></Alert>;
  }
  if (detail.isPending) return <Skeleton className="h-96 w-full max-w-4xl" />;
  return <DetailView data={detail.data} tenantId={tenantId} />;
}

function DetailView({ data, tenantId }: { data: AdminWhatsAppDetail; tenantId: string }) {
  const validate = useValidateWhatsApp(tenantId);
  const disconnect = useDisconnectWhatsApp(tenantId);
  const i = data.integration;
  const configured = i.status !== "NOT_CONFIGURED";

  const revalidate = async () => {
    try {
      const result = await validate.mutateAsync(undefined);
      if (result.integration.status === "CONNECTED") toast.success("Integração validada.");
      else toast.error(result.integration.lastError ?? "A validação falhou.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível validar.");
    }
  };

  return (
    <div className="max-w-4xl space-y-6">
      <Button asChild variant="ghost" size="sm" className="-ml-2">
        <Link href="/app/plataforma/whatsapp"><ArrowLeft aria-hidden /> Barbearias</Link>
      </Button>
      <PageHeader title={data.tenant.tradeName} description={`WhatsApp da barbearia /${data.tenant.slug}`}
        actions={<IntegrationBadge status={i.status} />} />

      {!data.webhookConfigured && (
        <Alert>
          <AlertTitle>Webhook da plataforma não configurado</AlertTitle>
          <AlertDescription>
            Sem META_APP_SECRET no servidor, os status de entrega (entregue, lida) não são recebidos.
            As mensagens são enviadas normalmente. Veja docs/whatsapp.md.
          </AlertDescription>
        </Alert>
      )}

      {configured && (
        <Card>
          <CardHeader>
            <CardTitle>Situação</CardTitle>
            <CardDescription>Dados confirmados pela Meta na última validação.</CardDescription>
          </CardHeader>
          <CardContent className="space-y-4 pt-2">
            <dl className="grid gap-4 text-sm sm:grid-cols-3">
              <Info label="Número" value={i.displayPhoneNumber} />
              <Info label="Nome verificado" value={i.verifiedName} />
              <Info label="Conectado desde" value={i.connectedAt && formatInstantDateTime(i.connectedAt)} />
              <Info label="Última validação" value={i.lastValidatedAt && formatInstantDateTime(i.lastValidatedAt)} />
              <Info label="Token atualizado em" value={i.tokenUpdatedAt && formatInstantDateTime(i.tokenUpdatedAt)} />
              <Info label="Origem" value={i.onboardingMethod === "MANUAL" ? "Configuração assistida" : i.onboardingMethod} />
            </dl>
            {i.lastError && (
              <Alert variant="destructive"><AlertDescription>{i.lastError}</AlertDescription></Alert>
            )}
          </CardContent>
          <CardFooter className="flex-wrap justify-end gap-2 pt-4">
            <ConfirmDialog
              trigger={<Button variant="outline" disabled={disconnect.isPending}><Unplug aria-hidden /> Desconectar</Button>}
              title="Desconectar o WhatsApp?"
              description="O token é apagado e as mensagens param de ser enviadas. O histórico é mantido."
              confirmLabel="Desconectar" destructive
              onConfirm={async () => {
                try {
                  await disconnect.mutateAsync(undefined);
                  toast.success("WhatsApp desconectado.");
                } catch (e) {
                  toast.error(e instanceof ApiError ? e.message : "Não foi possível desconectar.");
                }
              }} />
            <Button onClick={revalidate} disabled={validate.isPending}>
              {validate.isPending ? <Loader2 className="animate-spin" aria-hidden /> : <RefreshCw aria-hidden />}
              Validar novamente
            </Button>
          </CardFooter>
        </Card>
      )}

      <CredentialsForm key={`${i.phoneNumberId}-${i.businessAccountId}`} data={data} tenantId={tenantId} />

      <Card>
        <CardHeader>
          <CardTitle>Modelos de mensagem</CardTitle>
          <CardDescription>Nomes definidos pelo proprietário; status consultado na Meta durante a validação.</CardDescription>
        </CardHeader>
        <CardContent className="space-y-3 pt-2">
          <ul className="divide-y rounded-lg border">
            {data.templates.map((t) => (
              <li key={t.purpose} className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 text-sm">
                <div>
                  <p className="font-medium">{PURPOSE_LABEL[t.purpose]}</p>
                  <p className="font-mono text-xs text-muted-foreground">{t.name} · {t.language}</p>
                </div>
                <TemplateStatusBadge status={t.metaStatus} />
              </li>
            ))}
          </ul>
          <TemplateVariablesHelp />
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Falhas de envio (7 dias)</CardTitle>
        </CardHeader>
        <CardContent className="pt-2">
          {data.failures.length === 0 ? (
            <p className="text-sm text-muted-foreground">Nenhuma falha registrada.</p>
          ) : (
            <ul className="divide-y rounded-lg border">
              {data.failures.map((f) => (
                <li key={f.id} className="space-y-1 px-4 py-3 text-sm">
                  <div className="flex flex-wrap justify-between gap-2">
                    <span className="font-medium">{PURPOSE_LABEL[f.purpose]} · {f.templateName}</span>
                    <span className="text-muted-foreground">{formatInstantDateTime(f.createdAt)}</span>
                  </div>
                  <p className="text-muted-foreground">
                    {f.status === "FAILED" ? "Falha definitiva" : "Será tentada de novo"} · {f.attempts} tentativa(s)
                    {f.errorCode != null && ` · código ${f.errorCode}`}
                  </p>
                  {f.errorTitle && <p className="text-destructive">{f.errorTitle}</p>}
                </li>
              ))}
            </ul>
          )}
        </CardContent>
      </Card>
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

const numeric = (what: string) => z.string().trim().regex(/^\d{5,32}$/, `${what}: use apenas números.`);

function CredentialsForm({ data, tenantId }: { data: AdminWhatsAppDetail; tenantId: string }) {
  const configure = useConfigureWhatsApp(tenantId);
  const hasToken = data.integration.tokenConfigured;
  const schema = z.object({
    phoneNumberId: numeric("Phone Number ID"),
    businessAccountId: numeric("WhatsApp Business Account ID"),
    accessToken: z.string().trim().refine((v) => (hasToken && v === "") || /^[\x21-\x7E]{20,2048}$/.test(v),
      hasToken ? "Token inválido. Deixe em branco para manter o atual." : "Informe o access token."),
  });
  type Values = z.infer<typeof schema>;
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, reset, formState } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      phoneNumberId: data.integration.phoneNumberId ?? "",
      businessAccountId: data.integration.businessAccountId ?? "",
      accessToken: "",
    },
  });

  const submit = handleSubmit(async (v) => {
    setFormError(null);
    try {
      const result = await configure.mutateAsync({
        phoneNumberId: v.phoneNumberId,
        businessAccountId: v.businessAccountId,
        ...(v.accessToken ? { accessToken: v.accessToken } : {}),
      });
      // O token digitado sai do formulário assim que é enviado.
      reset({ phoneNumberId: v.phoneNumberId, businessAccountId: v.businessAccountId, accessToken: "" });
      if (result.integration.status === "CONNECTED") toast.success("WhatsApp conectado e validado.");
      else setFormError(result.integration.lastError ?? "A validação na Meta falhou.");
    } catch (e) {
      setFormError(applyApiError(e, setError, { PHONE_NUMBER_IN_USE: "phoneNumberId", TOKEN_REQUIRED: "accessToken" }));
    }
  });

  return (
    <form onSubmit={submit} noValidate autoComplete="off">
      <Card>
        <CardHeader>
          <CardTitle>{data.integration.status === "NOT_CONFIGURED" ? "Conectar" : "Credenciais"}</CardTitle>
          <CardDescription>
            Dados do WhatsApp Business Platform da barbearia (Meta Business Manager). O token é criptografado e nunca é
            exibido de volta. Use um token de usuário do sistema com as permissões whatsapp_business_messaging e
            whatsapp_business_management.
          </CardDescription>
        </CardHeader>
        <CardContent className="grid gap-5 pt-2 sm:grid-cols-2">
          {formError && <Alert variant="destructive" className="sm:col-span-2"><AlertDescription>{formError}</AlertDescription></Alert>}
          <FormField label="Phone Number ID" inputMode="numeric" registration={register("phoneNumberId")}
            error={formState.errors.phoneNumberId} />
          <FormField label="WhatsApp Business Account ID (WABA)" inputMode="numeric"
            registration={register("businessAccountId")} error={formState.errors.businessAccountId} />
          <div className="sm:col-span-2">
            <FormField label="Access token" type="password" autoComplete="new-password" spellCheck={false}
              placeholder={hasToken ? "•••••••• (configurado: deixe em branco para manter)" : ""}
              registration={register("accessToken")} error={formState.errors.accessToken} />
          </div>
        </CardContent>
        <CardFooter className="justify-end pt-4">
          <Button type="submit" disabled={formState.isSubmitting}>
            {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
            Salvar e validar na Meta
          </Button>
        </CardFooter>
      </Card>
    </form>
  );
}
