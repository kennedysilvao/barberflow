"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Loader2 } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { FormField } from "@/components/form/form-field";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { api } from "@/lib/api";
import { ROLE_LABEL, useMe } from "@/lib/auth";
import { applyApiError } from "@/lib/form-errors";
import { passwordSchema } from "@/lib/validation";

const schema = z
  .object({
    currentPassword: z.string().min(1, "Informe a senha atual."),
    newPassword: passwordSchema,
    confirm: z.string(),
  })
  .refine((v) => v.newPassword === v.confirm, { message: "As senhas não conferem.", path: ["confirm"] });
type Values = z.infer<typeof schema>;

export default function AccountPage() {
  const { data: me } = useMe();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, reset, formState } = useForm<Values>({ resolver: zodResolver(schema) });

  const onSubmit = handleSubmit(async ({ currentPassword, newPassword }) => {
    setFormError(null);
    try {
      await api("/auth/password/change", { method: "POST", body: { currentPassword, newPassword } });
      reset();
      toast.success("Senha alterada. As outras sessões abertas foram encerradas.");
    } catch (e) {
      setFormError(
        applyApiError(e, setError, {
          INVALID_CURRENT_PASSWORD: "currentPassword",
          WEAK_PASSWORD: "newPassword",
          SAME_PASSWORD: "newPassword",
        }),
      );
    }
  });

  return (
    <div className="max-w-2xl space-y-6">
      <PageHeader title="Minha conta" description="Seus dados de acesso." />
      <Card>
        <CardHeader>
          <CardTitle>Dados pessoais</CardTitle>
        </CardHeader>
        <CardContent className="grid gap-3 text-sm sm:grid-cols-2">
          <div>
            <p className="text-muted-foreground">Nome</p>
            <p className="font-medium">{me?.user.fullName}</p>
          </div>
          <div>
            <p className="text-muted-foreground">E-mail</p>
            <p className="font-medium">{me?.user.email}</p>
          </div>
          {me?.tenant && (
            <div>
              <p className="text-muted-foreground">Perfil</p>
              <p className="font-medium">{ROLE_LABEL[me.tenant.role]}</p>
            </div>
          )}
        </CardContent>
      </Card>

      <Card>
        <form onSubmit={onSubmit} noValidate>
          <CardHeader>
            <CardTitle>Alterar senha</CardTitle>
            <CardDescription>Por segurança, as suas outras sessões abertas serão encerradas.</CardDescription>
          </CardHeader>
          <CardContent className="grid gap-4 pt-4">
            {formError && (
              <Alert variant="destructive">
                <AlertDescription>{formError}</AlertDescription>
              </Alert>
            )}
            <FormField label="Senha atual" type="password" autoComplete="current-password"
              registration={register("currentPassword")} error={formState.errors.currentPassword} />
            <FormField label="Nova senha" type="password" autoComplete="new-password"
              registration={register("newPassword")} error={formState.errors.newPassword}
              hint="Mínimo de 8 caracteres, com letras e números." />
            <FormField label="Confirme a nova senha" type="password" autoComplete="new-password"
              registration={register("confirm")} error={formState.errors.confirm} />
          </CardContent>
          <CardFooter className="pt-4">
            <Button type="submit" disabled={formState.isSubmitting}>
              {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
              Alterar senha
            </Button>
          </CardFooter>
        </form>
      </Card>
    </div>
  );
}
