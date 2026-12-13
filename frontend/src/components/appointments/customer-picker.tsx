"use client";

import { useState } from "react";
import { Loader2, Search, UserPlus } from "lucide-react";
import { CustomerDialog } from "@/components/customers/customer-dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { useCustomers } from "@/lib/customers";
import { formatPhone } from "@/lib/format";
import { useDebounced } from "@/lib/use-debounced";

export interface PickedCustomer {
  id: string;
  name: string;
  phone: string | null;
}

/** Busca de cliente por nome ou telefone, com cadastro rápido. */
export function CustomerPicker({ value, onChange }: {
  value: PickedCustomer | null;
  onChange: (customer: PickedCustomer | null) => void;
}) {
  const [query, setQuery] = useState("");
  const [creating, setCreating] = useState(false);
  const debounced = useDebounced(query, 250);
  const { data, isFetching } = useCustomers(debounced, 0, 6);

  if (value) {
    return (
      <div className="flex items-center justify-between gap-3 rounded-lg border p-3">
        <div className="min-w-0">
          <p className="truncate font-medium">{value.name}</p>
          <p className="text-sm text-muted-foreground">{formatPhone(value.phone)}</p>
        </div>
        <Button type="button" variant="outline" size="sm" onClick={() => onChange(null)}>Trocar</Button>
      </div>
    );
  }

  return (
    <div className="space-y-2">
      <div className="relative">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
        <Input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Nome ou telefone do cliente"
          aria-label="Buscar cliente" className="h-10 pl-9" autoComplete="off" />
        {isFetching && <Loader2 className="absolute top-1/2 right-3 size-4 -translate-y-1/2 animate-spin text-muted-foreground" aria-hidden />}
      </div>
      <ul className="divide-y rounded-lg border" aria-label="Clientes encontrados">
        {(data?.items ?? []).filter((c) => !c.anonymizedAt).map((c) => (
          <li key={c.id}>
            <button type="button" onClick={() => onChange({ id: c.id, name: c.name, phone: c.phone })}
              className="flex w-full items-center justify-between gap-3 px-3 py-2 text-left text-sm hover:bg-muted focus-visible:bg-muted focus-visible:outline-none">
              <span className="truncate font-medium">{c.name}</span>
              <span className="shrink-0 text-muted-foreground tabular-nums">{formatPhone(c.phone)}</span>
            </button>
          </li>
        ))}
        {data && data.items.length === 0 && (
          <li className="px-3 py-3 text-sm text-muted-foreground">Nenhum cliente encontrado.</li>
        )}
        <li>
          <button type="button" onClick={() => setCreating(true)}
            className="flex w-full items-center gap-2 px-3 py-2 text-left text-sm font-medium text-primary hover:bg-muted focus-visible:bg-muted focus-visible:outline-none">
            <UserPlus className="size-4" aria-hidden /> Cadastrar novo cliente
          </button>
        </li>
      </ul>
      <CustomerDialog open={creating} onOpenChange={setCreating}
        initialName={/\d/.test(query) ? "" : query.trim()}
        onSaved={(c) => onChange({ id: c.id, name: c.name, phone: c.phone })} />
    </div>
  );
}
