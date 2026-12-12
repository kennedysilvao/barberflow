"use client";

import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Loader2 } from "lucide-react";
import { toast } from "sonner";
import { FormField } from "@/components/form/form-field";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import type { Barber } from "@/lib/barbers";
import { applyApiError } from "@/lib/form-errors";
import { type InvitableRole, useInvite } from "@/lib/team";
import { emailSchema } from "@/lib/validation";

const NO_BARBER = "none";

const schema = z.object({
  fullName: z.string().trim().min(2, "Informe o nome.").max(120, "Use no máximo 120 caracteres."),
  email: emailSchema,
  role: z.enum(["MANAGER", "BARBER"]),
  barberId: z.string(),
});
type Values = z.infer<typeof schema>;

export interface InviteDefaults {
  fullName?: string;
  email?: string;
  role?: InvitableRole;
  barberId?: string;
}

/**
 * Convite por e-mail. A pessoa convidada recebe um link, define a própria senha
 * e entra com o perfil escolhido. Opcionalmente o convite já vincula um barbeiro.
 */
export function InviteDialog({ open, onOpenChange, barbers, defaults }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Barbeiros sem acesso ao painel, que podem ser vinculados ao convite. */
  barbers?: Barber[];
  defaults?: InviteDefaults;
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Convidar para a equipe</DialogTitle>
          <DialogDescription>
            Enviaremos um link por e-mail. A pessoa cria a própria senha ao aceitar; o link vale por 7 dias.
          </DialogDescription>
        </DialogHeader>
        {open && <InviteForm barbers={barbers} defaults={defaults} onDone={() => onOpenChange(false)} />}
      </DialogContent>
    </Dialog>
  );
}

function InviteForm({ barbers, defaults, onDone }: { barbers?: Barber[]; defaults?: InviteDefaults; onDone: () => void }) {
  const invite = useInvite();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, setValue, control, formState } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      fullName: defaults?.fullName ?? "",
      email: defaults?.email ?? "",
      role: defaults?.role ?? "BARBER",
      barberId: defaults?.barberId ?? NO_BARBER,
    },
  });
  const role = useWatch({ control, name: "role" });
  const barberId = useWatch({ control, name: "barberId" });
  const lockedBarber = !!defaults?.barberId;

  const submit = handleSubmit(async (v) => {
    setFormError(null);
    try {
      await invite.mutateAsync({
        fullName: v.fullName.trim(),
        email: v.email.trim(),
        role: v.role,
        barberId: v.barberId === NO_BARBER ? null : v.barberId,
      });
      toast.success(`Convite enviado para ${v.email.trim()}.`);
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, setError, { EMAIL_TAKEN: "email", INVITATION_PENDING: "email", MEMBER_ALREADY_LINKED: "barberId" }));
    }
  });

  return (
    <form onSubmit={submit} noValidate className="space-y-4">
      {formError && <Alert variant="destructive"><AlertDescription>{formError}</AlertDescription></Alert>}
      <FormField label="Nome" registration={register("fullName")} error={formState.errors.fullName} />
      <FormField label="E-mail" type="email" autoComplete="off" registration={register("email")} error={formState.errors.email} />
      <div className="grid gap-1.5">
        <Label htmlFor="invite-role">Perfil</Label>
        <Select value={role} onValueChange={(v) => setValue("role", v as InvitableRole)}>
          <SelectTrigger id="invite-role" className="h-10 w-full"><SelectValue /></SelectTrigger>
          <SelectContent>
            <SelectItem value="BARBER">Barbeiro — vê a própria agenda</SelectItem>
            <SelectItem value="MANAGER">Gerente — administra agenda, clientes e barbeiros</SelectItem>
          </SelectContent>
        </Select>
      </div>
      {barbers && !lockedBarber && (
        <div className="grid gap-1.5">
          <Label htmlFor="invite-barber">Vincular a um barbeiro (opcional)</Label>
          <Select value={barberId} onValueChange={(v) => setValue("barberId", v)}>
            <SelectTrigger id="invite-barber" className="h-10 w-full"><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem value={NO_BARBER}>Nenhum</SelectItem>
              {barbers.map((b) => <SelectItem key={b.id} value={b.id}>{b.name}</SelectItem>)}
            </SelectContent>
          </Select>
          {formState.errors.barberId && <p role="alert" className="text-sm text-destructive">{formState.errors.barberId.message}</p>}
        </div>
      )}
      <DialogFooter>
        <Button type="submit" disabled={formState.isSubmitting}>
          {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
          Enviar convite
        </Button>
      </DialogFooter>
    </form>
  );
}
