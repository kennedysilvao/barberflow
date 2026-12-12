"use client";

import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Loader2 } from "lucide-react";
import { FormField } from "@/components/form/form-field";
import { TextareaField } from "@/components/form/textarea-field";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import type { Barber, BarberInput } from "@/lib/barbers";
import { formatPhone } from "@/lib/format";
import { applyApiError } from "@/lib/form-errors";
import type { TeamMember } from "@/lib/team";

const NO_MEMBER = "none";

const schema = z.object({
  name: z.string().trim().min(2, "Informe o nome.").max(120, "Use no máximo 120 caracteres."),
  phone: z.string().trim().refine((v) => {
    const digits = v.replace(/\D/g, "").replace(/^55(?=\d{10,11}$)/, "");
    return digits.length === 10 || digits.length === 11;
  }, "Informe DDD e número."),
  email: z.string().trim().refine((v) => v === "" || z.email().safeParse(v).success, "E-mail inválido."),
  bio: z.string().trim().max(500, "Use no máximo 500 caracteres."),
  memberId: z.string(),
});
type Values = z.infer<typeof schema>;

/**
 * Dados do barbeiro. O vínculo com um usuário da equipe é opcional e só aparece
 * quando a lista de membros está disponível (permissão de ver a equipe).
 */
export function BarberForm({ barber, members, linkedMemberIds, readOnly, submitLabel, onSubmit }: {
  barber?: Barber;
  members?: TeamMember[];
  /** Membros já vinculados a outros barbeiros (não podem ser escolhidos). */
  linkedMemberIds?: Set<string>;
  readOnly?: boolean;
  submitLabel: string;
  onSubmit: (input: BarberInput) => Promise<unknown>;
}) {
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, setValue, reset, control, formState } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      name: barber?.name ?? "",
      phone: barber ? formatPhone(barber.phone) : "",
      email: barber?.email ?? "",
      bio: barber?.bio ?? "",
      memberId: barber?.member?.id ?? NO_MEMBER,
    },
  });
  const memberId = useWatch({ control, name: "memberId" });

  const submit = handleSubmit(async (v) => {
    setFormError(null);
    try {
      await onSubmit({
        name: v.name.trim(),
        phone: v.phone.trim(),
        email: v.email.trim() || null,
        bio: v.bio.trim() || null,
        memberId: v.memberId === NO_MEMBER ? null : v.memberId,
      });
      reset(v);
    } catch (e) {
      setFormError(applyApiError(e, setError, { INVALID_PHONE: "phone", INVALID_MEMBER: "memberId", MEMBER_ALREADY_LINKED: "memberId" }));
    }
  });

  const selectable = members?.filter((m) => m.status === "ACTIVE" && (!linkedMemberIds?.has(m.id) || m.id === barber?.member?.id));

  return (
    <form onSubmit={submit} noValidate className="space-y-4">
      {formError && <Alert variant="destructive"><AlertDescription>{formError}</AlertDescription></Alert>}
      <fieldset disabled={readOnly || formState.isSubmitting} className="grid gap-4 sm:grid-cols-2">
        <div className="sm:col-span-2">
          <FormField label="Nome" autoComplete="off" registration={register("name")} error={formState.errors.name} />
        </div>
        <FormField label="Telefone" type="tel" inputMode="tel" placeholder="(11) 98888-7777"
          registration={register("phone")} error={formState.errors.phone} />
        <FormField label="E-mail (opcional)" type="email" registration={register("email")} error={formState.errors.email} />
        <div className="sm:col-span-2">
          <TextareaField label="Apresentação (opcional)" rows={3} placeholder="Especialidades, experiência..."
            registration={register("bio")} error={formState.errors.bio}
            hint="Aparece na página pública de agendamento." />
        </div>
        {selectable && (
          <div className="grid gap-1.5 sm:col-span-2">
            <Label htmlFor="memberId">Acesso ao painel</Label>
            <Select value={memberId} disabled={readOnly}
              onValueChange={(v) => setValue("memberId", v, { shouldDirty: true })}>
              <SelectTrigger id="memberId" className="h-10 w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value={NO_MEMBER}>Sem acesso (apenas agenda)</SelectItem>
                {selectable.map((m) => (
                  <SelectItem key={m.id} value={m.id}>{m.fullName} — {m.email}</SelectItem>
                ))}
              </SelectContent>
            </Select>
            {formState.errors.memberId ? (
              <p role="alert" className="text-sm text-destructive">{formState.errors.memberId.message}</p>
            ) : (
              <p className="text-sm text-muted-foreground">
                Vincule a um usuário da equipe para que o barbeiro veja a própria agenda.
              </p>
            )}
          </div>
        )}
      </fieldset>
      {!readOnly && (
        <div className="flex justify-end">
          <Button type="submit" disabled={formState.isSubmitting || (!!barber && !formState.isDirty)}>
            {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
            {submitLabel}
          </Button>
        </div>
      )}
    </form>
  );
}
