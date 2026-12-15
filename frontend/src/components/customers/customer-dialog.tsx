"use client";

import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Loader2 } from "lucide-react";
import { toast } from "sonner";
import { FormField } from "@/components/form/form-field";
import { TextareaField } from "@/components/form/textarea-field";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { type Customer, useCreateCustomer, useUpdateCustomer } from "@/lib/customers";
import { formatPhone } from "@/lib/format";
import { applyApiError } from "@/lib/form-errors";

const schema = z.object({
  name: z.string().trim().min(2, "Informe o nome.").max(120, "Use no máximo 120 caracteres."),
  phone: z.string().trim().refine((v) => {
    const digits = v.replace(/\D/g, "");
    return digits.length >= 10 && digits.length <= 13;
  }, "Informe DDD e número."),
  email: z.union([z.literal(""), z.email("E-mail inválido.").max(254)]),
  birthDate: z.string().refine((v) => !v || v <= new Date().toISOString().slice(0, 10), "Data inválida."),
  notes: z.string().trim().max(1000, "Use no máximo 1000 caracteres."),
  whatsappOptIn: z.boolean(),
});
type Values = z.infer<typeof schema>;

/** Cadastro e edição de cliente. {@code onSaved} recebe o cliente gravado. */
export function CustomerDialog({ open, onOpenChange, customer, initialName, onSaved }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  customer?: Customer;
  initialName?: string;
  onSaved?: (customer: Customer) => void;
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90dvh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{customer ? "Editar cliente" : "Novo cliente"}</DialogTitle>
          <DialogDescription>Guarde só o necessário para o atendimento.</DialogDescription>
        </DialogHeader>
        {open && (
          <CustomerForm customer={customer} initialName={initialName}
            onDone={(c) => { onSaved?.(c); onOpenChange(false); }} />
        )}
      </DialogContent>
    </Dialog>
  );
}

function CustomerForm({ customer, initialName, onDone }: {
  customer?: Customer;
  initialName?: string;
  onDone: (c: Customer) => void;
}) {
  const create = useCreateCustomer();
  const update = useUpdateCustomer();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setValue, setError, control, formState } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      name: customer?.name ?? initialName ?? "",
      phone: customer ? formatPhone(customer.phone) : "",
      email: customer?.email ?? "",
      birthDate: customer?.birthDate ?? "",
      notes: customer?.notes ?? "",
      whatsappOptIn: customer?.whatsappOptIn ?? false,
    },
  });
  const optIn = useWatch({ control, name: "whatsappOptIn" });

  const submit = handleSubmit(async (v) => {
    setFormError(null);
    const input = {
      name: v.name.trim(),
      phone: v.phone.trim(),
      email: v.email.trim() || null,
      birthDate: v.birthDate || null,
      notes: v.notes.trim() || null,
      whatsappOptIn: v.whatsappOptIn,
    };
    try {
      const saved = customer ? await update.mutateAsync({ id: customer.id, ...input }) : await create.mutateAsync(input);
      toast.success(customer ? "Cliente atualizado." : "Cliente cadastrado.");
      onDone(saved);
    } catch (e) {
      setFormError(applyApiError(e, setError, { CUSTOMER_PHONE_TAKEN: "phone", INVALID_PHONE: "phone", INVALID_BIRTH_DATE: "birthDate" }));
    }
  });

  return (
    <form onSubmit={submit} noValidate className="space-y-4">
      {formError && <Alert variant="destructive"><AlertDescription>{formError}</AlertDescription></Alert>}
      <FormField label="Nome" autoComplete="off" registration={register("name")} error={formState.errors.name} />
      <div className="grid gap-4 sm:grid-cols-2">
        <FormField label="Telefone (WhatsApp)" inputMode="tel" placeholder="(11) 98888-7777"
          registration={register("phone")} error={formState.errors.phone} />
        <FormField label="Nascimento (opcional)" type="date" registration={register("birthDate")} error={formState.errors.birthDate} />
      </div>
      <FormField label="E-mail (opcional)" type="email" registration={register("email")} error={formState.errors.email}
        hint="Recebe por e-mail a confirmação, as remarcações, os cancelamentos e os lembretes dos agendamentos." />
      <TextareaField label="Observações (opcional)" rows={3} placeholder="Preferências, cuidados no atendimento…"
        registration={register("notes")} error={formState.errors.notes} />
      <label className="flex cursor-pointer items-start gap-3 rounded-lg border p-3 text-sm">
        <Checkbox checked={optIn} onCheckedChange={(c) => setValue("whatsappOptIn", c === true, { shouldDirty: true })}
          className="mt-0.5" />
        <span>
          <span className="font-medium">O cliente autorizou mensagens pelo WhatsApp</span>
          <span className="block text-muted-foreground">
            Registro da autorização. No momento, os avisos dos agendamentos são enviados por e-mail.
          </span>
        </span>
      </label>
      <DialogFooter>
        <Button type="submit" disabled={formState.isSubmitting || (!!customer && !formState.isDirty)}>
          {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
          {customer ? "Salvar alterações" : "Cadastrar cliente"}
        </Button>
      </DialogFooter>
    </form>
  );
}
