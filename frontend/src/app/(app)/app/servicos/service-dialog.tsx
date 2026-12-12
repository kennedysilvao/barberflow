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
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import type { Barber } from "@/lib/barbers";
import { centsToInput, formatDuration, parseMoney } from "@/lib/format";
import { applyApiError } from "@/lib/form-errors";
import { type Service, useCreateService, useUpdateService } from "@/lib/services";

const DURATIONS = [10, 15, 20, 30, 40, 45, 50, 60, 75, 90, 105, 120, 150, 180, 240];

const schema = z.object({
  name: z.string().trim().min(2, "Informe o nome do serviço.").max(80, "Use no máximo 80 caracteres."),
  description: z.string().trim().max(500, "Use no máximo 500 caracteres."),
  price: z.string().trim().refine((v) => {
    const cents = parseMoney(v);
    return cents !== null && cents <= 10_000_000;
  }, "Informe um preço válido (ex.: 45,00)."),
  durationMinutes: z.string(),
  barberIds: z.array(z.string()),
});
type Values = z.infer<typeof schema>;

/** Cadastro e edição de serviço, com os barbeiros que o executam. */
export function ServiceDialog({ open, onOpenChange, service, barbers }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  service?: Service;
  barbers: Barber[];
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90dvh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{service ? "Editar serviço" : "Novo serviço"}</DialogTitle>
          <DialogDescription>
            O preço vale para novos agendamentos; os já marcados mantêm o valor do momento da reserva.
          </DialogDescription>
        </DialogHeader>
        {open && <ServiceForm service={service} barbers={barbers} onDone={() => onOpenChange(false)} />}
      </DialogContent>
    </Dialog>
  );
}

function ServiceForm({ service, barbers, onDone }: { service?: Service; barbers: Barber[]; onDone: () => void }) {
  const create = useCreateService();
  const update = useUpdateService();
  const [formError, setFormError] = useState<string | null>(null);
  const durations = service && !DURATIONS.includes(service.durationMinutes)
    ? [...DURATIONS, service.durationMinutes].sort((a, b) => a - b)
    : DURATIONS;
  const { register, handleSubmit, setValue, setError, control, formState } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      name: service?.name ?? "",
      description: service?.description ?? "",
      price: service ? centsToInput(service.priceCents) : "",
      durationMinutes: String(service?.durationMinutes ?? 30),
      barberIds: service?.barberIds ?? barbers.filter((b) => b.status === "ACTIVE").map((b) => b.id),
    },
  });
  const durationMinutes = useWatch({ control, name: "durationMinutes" });
  const barberIds = useWatch({ control, name: "barberIds" });

  const toggleBarber = (id: string, checked: boolean) => {
    const next = checked ? [...barberIds, id] : barberIds.filter((x) => x !== id);
    setValue("barberIds", next, { shouldDirty: true });
  };

  const submit = handleSubmit(async (v) => {
    setFormError(null);
    const input = {
      name: v.name.trim(),
      description: v.description.trim() || null,
      priceCents: parseMoney(v.price)!,
      durationMinutes: Number(v.durationMinutes),
      barberIds: v.barberIds,
    };
    try {
      if (service) await update.mutateAsync({ id: service.id, ...input });
      else await create.mutateAsync(input);
      toast.success(service ? "Serviço atualizado." : "Serviço cadastrado.");
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, setError, { SERVICE_NAME_TAKEN: "name", INVALID_DURATION: "durationMinutes", priceCents: "price" }));
    }
  });

  return (
    <form onSubmit={submit} noValidate className="space-y-4">
      {formError && <Alert variant="destructive"><AlertDescription>{formError}</AlertDescription></Alert>}
      <FormField label="Nome" placeholder="Ex.: Corte masculino" registration={register("name")} error={formState.errors.name} />
      <div className="grid gap-4 sm:grid-cols-2">
        <FormField label="Preço (R$)" inputMode="decimal" placeholder="45,00" registration={register("price")} error={formState.errors.price} />
        <div className="grid gap-1.5">
          <Label htmlFor="duration">Duração</Label>
          <Select value={durationMinutes} onValueChange={(v) => setValue("durationMinutes", v, { shouldDirty: true })}>
            <SelectTrigger id="duration" className="h-10 w-full"><SelectValue /></SelectTrigger>
            <SelectContent>
              {durations.map((d) => <SelectItem key={d} value={String(d)}>{formatDuration(d)}</SelectItem>)}
            </SelectContent>
          </Select>
          {formState.errors.durationMinutes && (
            <p role="alert" className="text-sm text-destructive">{formState.errors.durationMinutes.message}</p>
          )}
        </div>
      </div>
      <TextareaField label="Descrição (opcional)" rows={2} registration={register("description")} error={formState.errors.description} />
      <fieldset className="grid gap-2">
        <legend className="mb-1 text-sm font-medium">Quem realiza</legend>
        {barbers.length === 0 ? (
          <p className="text-sm text-muted-foreground">Cadastre barbeiros para vinculá-los a este serviço.</p>
        ) : (
          <ul className="divide-y rounded-lg border">
            {barbers.map((b) => (
              <li key={b.id}>
                <label className="flex cursor-pointer items-center gap-3 px-3 py-2 text-sm">
                  <Checkbox checked={barberIds.includes(b.id)} onCheckedChange={(c) => toggleBarber(b.id, c === true)} />
                  <span className="flex-1">{b.name}</span>
                  {b.status === "INACTIVE" && <span className="text-xs text-muted-foreground">inativo</span>}
                </label>
              </li>
            ))}
          </ul>
        )}
      </fieldset>
      <DialogFooter>
        <Button type="submit" disabled={formState.isSubmitting || (!!service && !formState.isDirty)}>
          {formState.isSubmitting && <Loader2 className="animate-spin" aria-hidden />}
          {service ? "Salvar alterações" : "Cadastrar serviço"}
        </Button>
      </DialogFooter>
    </form>
  );
}
