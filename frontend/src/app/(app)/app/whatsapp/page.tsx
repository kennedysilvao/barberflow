"use client";

import Link from "next/link";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Info, Loader2, RefreshCw } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { IntegrationBadge, TemplateStatusBadge } from "@/components/whatsapp/badges";
import { TemplateVariablesHelp } from "@/components/whatsapp/template-variables";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiError } from "@/lib/api";
import { formatInstantDateTime } from "@/lib/format";
import {
  PURPOSE_HINT,
  PURPOSE_LABEL,
  type TemplatePurpose,
  useCheckTemplates,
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
      <PageHeader title="WhatsApp" description="Conexão com a API oficial do WhatsApp (Meta)." />
      <Alert>
        <Info aria-hidden />
        <AlertTitle>Os avisos aos clientes agora vão por e-mail</AlertTitle>
        <AlertDescription>
          <p>
            Confirmação, remarcação, cancelamento e lembretes são enviados por e-mail. O WhatsApp não envia mensagens
            automáticas. Configure os envios em{" "}
            <Link href="/app/notificacoes" className="font-medium underline underline-offset-4">Notificações</Link>.
          </p>
        </AlertDescription>
      </Alert>
      {status.isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar a situação do WhatsApp.</AlertDescription></Alert>}
      {status.isPending ? <Skeleton className="h-40 w-full" /> : status.data && <ConnectionCard status={status.data} />}
      <TemplatesSection connected={status.data?.status === "CONNECTED"} />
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
              ? "Número da barbearia conectado à API do WhatsApp."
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
            <AlertTitle>Conexão com problema</AlertTitle>
            <AlertDescription>
              {status.lastError ?? "A Meta recusou a conexão."} Fale com o suporte do BarberFlow.
            </AlertDescription>
          </Alert>
        )}
        {!configured && (
          <p className="text-sm text-muted-foreground">
            Você vai precisar de uma conta do WhatsApp Business Platform (Meta) e de um número exclusivo para a barbearia.
          </p>
        )}
      </CardContent>
    </Card>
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

