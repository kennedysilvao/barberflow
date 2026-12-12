"use client";

import Link from "next/link";
import { useState } from "react";
import { Loader2 } from "lucide-react";
import { toast } from "sonner";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Checkbox } from "@/components/ui/checkbox";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiError } from "@/lib/api";
import { useBarberServices, useSaveBarberServices } from "@/lib/barbers";
import { formatDuration, formatMoney } from "@/lib/format";
import { type Service, useServices } from "@/lib/services";

export function BarberServicesTab({ barberId, canManage }: { barberId: string; canManage: boolean }) {
  const services = useServices();
  const assigned = useBarberServices(barberId);

  return (
    <Card>
      <CardHeader>
        <CardTitle>Serviços que realiza</CardTitle>
        <CardDescription>Na página pública, o barbeiro só aparece para os serviços marcados.</CardDescription>
      </CardHeader>
      <CardContent className="pt-2">
        {(services.isError || assigned.isError) && (
          <Alert variant="destructive"><AlertDescription>Não foi possível carregar os serviços.</AlertDescription></Alert>
        )}
        {(services.isPending || assigned.isPending) && <Skeleton className="h-40 w-full" />}
        {services.data && assigned.data && (
          services.data.length === 0 ? (
            <p className="py-6 text-center text-sm text-muted-foreground">
              Nenhum serviço cadastrado. <Link href="/app/servicos" className="underline">Cadastre os serviços</Link> primeiro.
            </p>
          ) : (
            <Selection key={assigned.dataUpdatedAt} barberId={barberId} services={services.data}
              initial={assigned.data.serviceIds} readOnly={!canManage} />
          )
        )}
      </CardContent>
    </Card>
  );
}

function Selection({ barberId, services, initial, readOnly }: {
  barberId: string;
  services: Service[];
  initial: string[];
  readOnly: boolean;
}) {
  const save = useSaveBarberServices(barberId);
  const [selected, setSelected] = useState(() => new Set(initial));
  const dirty = selected.size !== initial.length || initial.some((id) => !selected.has(id));

  const toggle = (id: string, checked: boolean) => {
    setSelected((s) => {
      const next = new Set(s);
      if (checked) next.add(id);
      else next.delete(id);
      return next;
    });
  };

  const submit = async () => {
    try {
      await save.mutateAsync([...selected]);
      toast.success("Serviços do barbeiro salvos.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível salvar.");
    }
  };

  return (
    <div className="space-y-4">
      <ul className="divide-y rounded-lg border">
        {services.map((s) => (
          <li key={s.id}>
            <label className="flex cursor-pointer items-center gap-3 px-4 py-3 has-[button:disabled]:cursor-default">
              <Checkbox checked={selected.has(s.id)} disabled={readOnly}
                onCheckedChange={(c) => toggle(s.id, c === true)} />
              <span className="flex-1 text-sm font-medium">{s.name}</span>
              {s.status === "INACTIVE" && <Badge variant="outline">Inativo</Badge>}
              <span className="text-sm text-muted-foreground">{formatDuration(s.durationMinutes)} · {formatMoney(s.priceCents)}</span>
            </label>
          </li>
        ))}
      </ul>
      {!readOnly && (
        <div className="flex justify-end">
          <Button onClick={submit} disabled={!dirty || save.isPending}>
            {save.isPending && <Loader2 className="animate-spin" aria-hidden />}
            Salvar serviços
          </Button>
        </div>
      )}
    </div>
  );
}
