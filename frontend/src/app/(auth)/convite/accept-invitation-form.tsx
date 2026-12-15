"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Loader2 } from "lucide-react";
import { toast } from "sonner";
import { FormField } from "@/components/form/form-field";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { ROLE_LABEL } from "@/lib/auth";
import { applyApiError } from "@/lib/form-errors";
import { useAcceptInvitation, useInvitationPreview } from "@/lib/team";
import { passwordSchema } from "@/lib/validation";

const schema = z
  .object({
    password: passwordSchema,
    confirm: z.string(),
    acceptTerms: z.boolean().refine((v) => v, "É necessário aceitar os termos para continuar."),
  })
  .refine((v) => v.password === v.confirm, { message: "As senhas não conferem.", path: ["confirm"] });
type Values = z.infer<typeof schema>;

export function AcceptInvitationForm() {
  const router = useRouter();
  const token = useSearchParams().get("token");
  const preview = useInvitationPreview(token);
  const accept = useAcceptInvitation();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, formState } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: { acceptTerms: false },
  });

  if (!token || preview.isError) {
    return (
      <Alert variant="destructive">
        <AlertDescription>
          {preview.error?.message ?? "Link de convite inválido."} Peça à barbearia que reenvie o convite.
          {" "}Já tem conta? <Link href="/login" className="underline">Entrar</Link>.
        </AlertDescription>
      </Alert>
    );
  }
  if (preview.isPending) return <Skeleton className="h-64 w-full" />;
  const invitation = preview.data;

  const onSubmit = handleSubmit(async ({ password, acceptTerms }) => {
    setFormError(null);
    try {
      await accept.mutateAsync({ token, password, acceptTerms });
      toast.success(`Bem-vindo(a) à equipe da ${invitation.tenantName}!`);
      router.replace("/app");
    } catch (e) {
      setFormError(applyApiError(e, setError, { WEAK_PASSWORD: "password" }));
    }
  });

  return (
    <form onSubmit={onSubmit} className="space-y-4" noValidate>
      <div className="rounded-lg border bg-muted/40 p-4 text-sm">
        <p>
          <span className="font-medium">{invitation.fullName}</span>, você foi convidado(a) para a equipe da{" "}
          <span className="font-medium">{invitation.tenantName}</span> como{" "}
          <span className="font-medium">{ROLE_LABEL[invitation.role].toLowerCase()}</span>.
        </p>
        <p className="mt-1 text-muted-foreground">Seu login será {invitation.email}.</p>
      </div>
      {formError && <Alert variant="destructive"><AlertDescription>{formError}</AlertDescription></Alert>}
      <input type="email" autoComplete="username" value={invitation.email} readOnly hidden />
      <FormField label="Crie uma senha" type="password" autoComplete="new-password"
        registration={register("password")} error={formState.errors.password}
        hint="Mínimo de 8 caracteres, com letras e números." />
      <FormField label="Confirme a senha" type="password" autoComplete="new-password"
        registration={register("confirm")} error={formState.errors.confirm} />
      <div className="space-y-1">
        <label className="flex items-start gap-2 text-sm">
          <input type="checkbox" className="mt-0.5 size-4 accent-[var(--primary)]" {...register("acceptTerms")} />
          <span className="text-muted-foreground">Li e aceito os <Link href="/termos" target="_blank" className="underline underline-offset-4">termos de uso</Link> e a{" "}
            <Link href="/privacidade" target="_blank" className="underline underline-offset-4">política de privacidade</Link> do BarblyDigital.</span>
        </label>
        {formState.errors.acceptTerms && (
          <p role="alert" className="text-sm text-destructive">{formState.errors.acceptTerms.message}</p>
        )}
      </div>
      <Button type="submit" className="h-10 w-full" disabled={formState.isSubmitting}>
        {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
        Aceitar e entrar
      </Button>
    </form>
  );
}
