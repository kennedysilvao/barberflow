"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Loader2 } from "lucide-react";
import { FormField } from "@/components/form/form-field";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { useLogin } from "@/lib/auth";
import { applyApiError } from "@/lib/form-errors";
import { emailSchema } from "@/lib/validation";
import { safeNextPath } from "@/lib/navigation";

const schema = z.object({
  email: emailSchema,
  password: z.string().min(1, "Informe a senha."),
});
type Values = z.infer<typeof schema>;

export function LoginForm() {
  const router = useRouter();
  const params = useSearchParams();
  const login = useLogin();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, formState } = useForm<Values>({ resolver: zodResolver(schema) });

  const onSubmit = handleSubmit(async (values) => {
    setFormError(null);
    try {
      const me = await login.mutateAsync(values);
      router.replace(me.superAdmin && !me.tenant ? "/app" : safeNextPath(params.get("next")));
    } catch (e) {
      setFormError(applyApiError(e, setError));
    }
  });

  return (
    <form onSubmit={onSubmit} className="space-y-4" noValidate>
      {params.get("motivo") === "sessao" && !formError && (
        <Alert>
          <AlertDescription>Sua sessão terminou. Entre novamente para continuar.</AlertDescription>
        </Alert>
      )}
      {formError && (
        <Alert variant="destructive">
          <AlertDescription>{formError}</AlertDescription>
        </Alert>
      )}
      <FormField
        label="E-mail"
        type="email"
        autoComplete="email"
        inputMode="email"
        registration={register("email")}
        error={formState.errors.email}
      />
      <div className="space-y-1.5">
        <FormField
          label="Senha"
          type="password"
          autoComplete="current-password"
          registration={register("password")}
          error={formState.errors.password}
        />
        <div className="text-right">
          <Link href="/recuperar-senha" className="text-sm text-muted-foreground underline-offset-4 hover:underline">
            Esqueci minha senha
          </Link>
        </div>
      </div>
      <Button type="submit" className="h-10 w-full" disabled={formState.isSubmitting}>
        {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
        Entrar
      </Button>
      <p className="text-center text-sm text-muted-foreground">
        Ainda não tem conta?{" "}
        <Link href="/cadastro" className="font-medium text-foreground underline-offset-4 hover:underline">
          Cadastre sua barbearia
        </Link>
      </p>
    </form>
  );
}
