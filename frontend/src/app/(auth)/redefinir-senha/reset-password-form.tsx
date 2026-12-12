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
import { api } from "@/lib/api";
import { applyApiError } from "@/lib/form-errors";
import { passwordSchema } from "@/lib/validation";

const schema = z
  .object({ newPassword: passwordSchema, confirm: z.string() })
  .refine((v) => v.newPassword === v.confirm, { message: "As senhas não conferem.", path: ["confirm"] });
type Values = z.infer<typeof schema>;

export function ResetPasswordForm() {
  const router = useRouter();
  const token = useSearchParams().get("token");
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, formState } = useForm<Values>({ resolver: zodResolver(schema) });

  if (!token) {
    return (
      <Alert variant="destructive">
        <AlertDescription>
          Link inválido. <Link href="/recuperar-senha" className="underline">Solicite um novo</Link>.
        </AlertDescription>
      </Alert>
    );
  }

  const onSubmit = handleSubmit(async ({ newPassword }) => {
    setFormError(null);
    try {
      await api("/auth/password/reset", { method: "POST", body: { token, newPassword } });
      toast.success("Senha alterada. Entre com a nova senha.");
      router.replace("/login");
    } catch (e) {
      setFormError(applyApiError(e, setError, { WEAK_PASSWORD: "newPassword" }));
    }
  });

  return (
    <form onSubmit={onSubmit} className="space-y-4" noValidate>
      {formError && (
        <Alert variant="destructive">
          <AlertDescription>
            {formError}{" "}
            <Link href="/recuperar-senha" className="underline">Solicitar novo link</Link>
          </AlertDescription>
        </Alert>
      )}
      <FormField label="Nova senha" type="password" autoComplete="new-password"
        registration={register("newPassword")} error={formState.errors.newPassword}
        hint="Mínimo de 8 caracteres, com letras e números." />
      <FormField label="Confirme a nova senha" type="password" autoComplete="new-password"
        registration={register("confirm")} error={formState.errors.confirm} />
      <Button type="submit" className="h-10 w-full" disabled={formState.isSubmitting}>
        {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
        Salvar nova senha
      </Button>
    </form>
  );
}
