"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Loader2 } from "lucide-react";
import { FormField } from "@/components/form/form-field";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { useRegister } from "@/lib/auth";
import { applyApiError } from "@/lib/form-errors";
import { emailSchema, passwordSchema, slugSchema, toSlug } from "@/lib/validation";

const schema = z.object({
  barbershopName: z.string().trim().min(2, "Informe o nome da barbearia.").max(120),
  slug: slugSchema,
  phone: z.string().trim().max(20).optional(),
  ownerName: z.string().trim().min(2, "Informe seu nome.").max(120),
  email: emailSchema,
  password: passwordSchema,
  acceptTerms: z.boolean().refine((v) => v, "É necessário aceitar os termos para continuar."),
});
type Values = z.infer<typeof schema>;

export function RegisterForm() {
  const router = useRouter();
  const registerMutation = useRegister();
  const [formError, setFormError] = useState<string | null>(null);
  const [slugEdited, setSlugEdited] = useState(false);
  const { register, handleSubmit, setError, setValue, control, formState } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: { acceptTerms: false, slug: "" },
  });
  const slug = useWatch({ control, name: "slug" });

  const nameField = register("barbershopName", {
    onChange: (e) => {
      if (!slugEdited) setValue("slug", toSlug(e.target.value), { shouldValidate: formState.isSubmitted });
    },
  });
  const slugField = register("slug", { onChange: () => setSlugEdited(true) });

  const onSubmit = handleSubmit(async (values) => {
    setFormError(null);
    try {
      await registerMutation.mutateAsync(values);
      router.replace("/app");
    } catch (e) {
      setFormError(
        applyApiError(e, setError, {
          SLUG_TAKEN: "slug",
          INVALID_SLUG: "slug",
          EMAIL_TAKEN: "email",
          WEAK_PASSWORD: "password",
        }),
      );
    }
  });

  return (
    <form onSubmit={onSubmit} className="space-y-4" noValidate>
      {formError && (
        <Alert variant="destructive">
          <AlertDescription>{formError}</AlertDescription>
        </Alert>
      )}
      <FormField label="Nome da barbearia" autoComplete="organization" registration={nameField}
        error={formState.errors.barbershopName} />
      <FormField
        label="Endereço da sua página"
        autoCapitalize="none"
        spellCheck={false}
        registration={slugField}
        error={formState.errors.slug}
        hint={
          <>
            Seus clientes vão agendar em <span className="font-medium text-foreground">/b/{slug || "sua-barbearia"}</span>
          </>
        }
      />
      <FormField label="Telefone da barbearia (opcional)" type="tel" autoComplete="tel" inputMode="tel"
        registration={register("phone")} error={formState.errors.phone} />

      <Separator />

      <FormField label="Seu nome" autoComplete="name" registration={register("ownerName")}
        error={formState.errors.ownerName} />
      <FormField label="E-mail" type="email" autoComplete="email" inputMode="email"
        registration={register("email")} error={formState.errors.email} />
      <FormField label="Senha" type="password" autoComplete="new-password" registration={register("password")}
        error={formState.errors.password} hint="Mínimo de 8 caracteres, com letras e números." />

      <div className="space-y-1">
        <label className="flex items-start gap-2 text-sm">
          <input type="checkbox" className="mt-0.5 size-4 accent-[var(--primary)]" {...register("acceptTerms")} />
          <span className="text-muted-foreground">
            Li e aceito os <Link href="/termos" target="_blank" className="underline underline-offset-4">termos de uso</Link> e a{" "}
            <Link href="/privacidade" target="_blank" className="underline underline-offset-4">política de privacidade</Link> do BarblyDigital.
          </span>
        </label>
        {formState.errors.acceptTerms && (
          <p role="alert" className="text-sm text-destructive">{formState.errors.acceptTerms.message}</p>
        )}
      </div>

      <Button type="submit" className="h-10 w-full" disabled={formState.isSubmitting}>
        {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
        Criar conta
      </Button>
      <p className="text-center text-sm text-muted-foreground">
        Já tem conta?{" "}
        <Link href="/login" className="font-medium text-foreground underline-offset-4 hover:underline">Entrar</Link>
      </p>
    </form>
  );
}
