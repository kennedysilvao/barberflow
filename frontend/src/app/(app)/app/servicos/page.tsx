"use client";

import { useMemo, useState } from "react";
import { MoreHorizontal, Plus, Search, Tag } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { EmptyState } from "@/components/feedback/empty-state";
import { StatusBadge } from "@/components/feedback/status-badge";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { Input } from "@/components/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiError } from "@/lib/api";
import { can, useMe } from "@/lib/auth";
import { useBarbers } from "@/lib/barbers";
import { formatDuration, formatMoney } from "@/lib/format";
import { type Service, useServices, useServiceStatus } from "@/lib/services";
import { ServiceDialog } from "./service-dialog";

type StatusFilter = "ALL" | "ACTIVE" | "INACTIVE";

export default function ServicesPage() {
  const { data: me } = useMe();
  const { data: services, isPending, isError } = useServices();
  const { data: barbers } = useBarbers();
  const status = useServiceStatus();
  const [editing, setEditing] = useState<Service | null>(null);
  const [creating, setCreating] = useState(false);
  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState<StatusFilter>("ACTIVE");
  const canManage = can(me, "SERVICES_MANAGE");

  const barberNames = useMemo(() => new Map((barbers ?? []).map((b) => [b.id, b.name])), [barbers]);
  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (services ?? []).filter((s) => (filter === "ALL" || s.status === filter) && (!q || s.name.toLowerCase().includes(q)));
  }, [services, query, filter]);

  const toggleStatus = async (s: Service) => {
    try {
      await status.mutateAsync({ id: s.id, status: s.status === "ACTIVE" ? "INACTIVE" : "ACTIVE" });
      toast.success(s.status === "ACTIVE" ? "Serviço desativado." : "Serviço reativado.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível alterar o serviço.");
    }
  };

  const newButton = canManage && <Button onClick={() => setCreating(true)}><Plus aria-hidden /> Novo serviço</Button>;

  return (
    <div className="max-w-5xl">
      <PageHeader title="Serviços" description="Preços, durações e quem realiza cada serviço." actions={newButton} />

      {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar os serviços.</AlertDescription></Alert>}
      {isPending && <Skeleton className="h-48 w-full" />}

      {services && services.length === 0 && (
        <EmptyState icon={Tag} title="Nenhum serviço cadastrado"
          description="Cadastre serviços como corte, barba e sobrancelha, com preço e duração."
          action={newButton} />
      )}

      {services && services.length > 0 && (
        <div className="space-y-3">
          <div className="flex flex-col gap-2 sm:flex-row">
            <div className="relative flex-1">
              <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
              <Input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Buscar serviço"
                aria-label="Buscar serviço" className="h-10 pl-9" />
            </div>
            <Select value={filter} onValueChange={(v) => setFilter(v as StatusFilter)}>
              <SelectTrigger className="h-10 w-full sm:w-44" aria-label="Filtrar por situação"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="ACTIVE">Ativos</SelectItem>
                <SelectItem value="INACTIVE">Inativos</SelectItem>
                <SelectItem value="ALL">Todos</SelectItem>
              </SelectContent>
            </Select>
          </div>
          <Card className="overflow-hidden py-0">
            <table className="w-full text-sm">
              <thead className="border-b bg-muted/50 text-left text-muted-foreground">
                <tr>
                  <th scope="col" className="px-4 py-3 font-medium">Serviço</th>
                  <th scope="col" className="hidden px-4 py-3 font-medium md:table-cell">Quem realiza</th>
                  <th scope="col" className="px-4 py-3 text-right font-medium">Preço</th>
                  <th scope="col" className="hidden px-4 py-3 font-medium sm:table-cell">Situação</th>
                  {canManage && <th scope="col" className="w-12 px-2 py-3"><span className="sr-only">Ações</span></th>}
                </tr>
              </thead>
              <tbody>
                {filtered.length === 0 && (
                  <tr><td colSpan={5} className="px-4 py-8 text-center text-muted-foreground">Nenhum serviço encontrado com esses filtros.</td></tr>
                )}
                {filtered.map((s) => {
                  const names = s.barberIds.map((id) => barberNames.get(id)).filter(Boolean);
                  return (
                    <tr key={s.id} className="border-b last:border-0">
                      <td className="px-4 py-3">
                        <p className="font-medium">{s.name}</p>
                        <p className="text-xs text-muted-foreground">{formatDuration(s.durationMinutes)}</p>
                      </td>
                      <td className="hidden px-4 py-3 text-muted-foreground md:table-cell">
                        {names.length === 0 ? <span className="text-destructive">Ninguém vinculado</span> : names.join(", ")}
                      </td>
                      <td className="px-4 py-3 text-right tabular-nums">{formatMoney(s.priceCents)}</td>
                      <td className="hidden px-4 py-3 sm:table-cell"><StatusBadge active={s.status === "ACTIVE"} /></td>
                      {canManage && (
                        <td className="px-2 py-3">
                          <DropdownMenu>
                            <DropdownMenuTrigger asChild>
                              <Button variant="ghost" size="icon" aria-label={`Ações para ${s.name}`}><MoreHorizontal aria-hidden /></Button>
                            </DropdownMenuTrigger>
                            <DropdownMenuContent align="end">
                              <DropdownMenuItem onSelect={() => setEditing(s)}>Editar</DropdownMenuItem>
                              <DropdownMenuItem onSelect={() => toggleStatus(s)}>
                                {s.status === "ACTIVE" ? "Desativar" : "Reativar"}
                              </DropdownMenuItem>
                            </DropdownMenuContent>
                          </DropdownMenu>
                        </td>
                      )}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </Card>
        </div>
      )}

      <ServiceDialog open={creating} onOpenChange={setCreating} barbers={barbers ?? []} />
      <ServiceDialog open={!!editing} onOpenChange={(o) => !o && setEditing(null)} service={editing ?? undefined}
        barbers={barbers ?? []} />
    </div>
  );
}
