"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useMemo, useState } from "react";
import { ChevronRight, Plus, Scissors, Search } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { BarberAvatar } from "@/components/barbers/barber-avatar";
import { BarberForm } from "@/components/barbers/barber-form";
import { EmptyState } from "@/components/feedback/empty-state";
import { StatusBadge } from "@/components/feedback/status-badge";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { can, useMe } from "@/lib/auth";
import { useBarbers, useCreateBarber } from "@/lib/barbers";
import { formatPhone } from "@/lib/format";

type StatusFilter = "ALL" | "ACTIVE" | "INACTIVE";

export default function BarbersPage() {
  const router = useRouter();
  const { data: me } = useMe();
  const { data: barbers, isPending, isError } = useBarbers();
  const create = useCreateBarber();
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState("");
  const [status, setStatus] = useState<StatusFilter>("ACTIVE");
  const canManage = can(me, "BARBERS_MANAGE");

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    const digits = q.replace(/\D/g, "");
    return (barbers ?? []).filter((b) => {
      if (status !== "ALL" && b.status !== status) return false;
      if (!q) return true;
      return b.name.toLowerCase().includes(q) || (digits.length > 0 && b.phone.includes(digits));
    });
  }, [barbers, query, status]);

  const newButton = canManage && (
    <Button onClick={() => setOpen(true)}><Plus aria-hidden /> Novo barbeiro</Button>
  );

  return (
    <div className="max-w-4xl">
      <PageHeader title="Barbeiros" description="Profissionais que atendem e têm agenda própria." actions={newButton} />

      {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar os barbeiros.</AlertDescription></Alert>}
      {isPending && <Skeleton className="h-48 w-full" />}

      {barbers && barbers.length === 0 && (
        <EmptyState icon={Scissors} title="Nenhum barbeiro cadastrado"
          description="Cadastre os profissionais para definir horários, folgas e os serviços que cada um realiza."
          action={newButton} />
      )}

      {barbers && barbers.length > 0 && (
        <div className="space-y-3">
          <div className="flex flex-col gap-2 sm:flex-row">
            <div className="relative flex-1">
              <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
              <Input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Buscar por nome ou telefone"
                aria-label="Buscar barbeiro" className="h-10 pl-9" />
            </div>
            <Select value={status} onValueChange={(v) => setStatus(v as StatusFilter)}>
              <SelectTrigger className="h-10 w-full sm:w-44" aria-label="Filtrar por situação"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="ACTIVE">Ativos</SelectItem>
                <SelectItem value="INACTIVE">Inativos</SelectItem>
                <SelectItem value="ALL">Todos</SelectItem>
              </SelectContent>
            </Select>
          </div>
          <Card className="divide-y overflow-hidden py-0">
            {filtered.length === 0 && (
              <p className="px-4 py-8 text-center text-sm text-muted-foreground">Nenhum barbeiro encontrado com esses filtros.</p>
            )}
            {filtered.map((b) => (
              <Link key={b.id} href={`/app/barbeiros/${b.id}`}
                className="flex items-center gap-3 px-4 py-3 transition-colors hover:bg-muted/60">
                <BarberAvatar name={b.name} photoUrl={b.photoUrl} />
                <div className="min-w-0 flex-1">
                  <p className="truncate font-medium">{b.name}</p>
                  <p className="truncate text-sm text-muted-foreground">{formatPhone(b.phone)}</p>
                </div>
                {b.member && <Badge variant="outline" className="hidden sm:inline-flex">Acesso ao painel</Badge>}
                <StatusBadge active={b.status === "ACTIVE"} />
                <ChevronRight className="size-4 text-muted-foreground" aria-hidden />
              </Link>
            ))}
          </Card>
        </div>
      )}

      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="sm:max-w-lg">
          <DialogHeader>
            <DialogTitle>Novo barbeiro</DialogTitle>
            <DialogDescription>
              A jornada inicial segue o horário de funcionamento. Você poderá ajustá-la em seguida.
            </DialogDescription>
          </DialogHeader>
          {open && (
            <BarberForm submitLabel="Cadastrar" onSubmit={async (input) => {
              const barber = await create.mutateAsync(input);
              toast.success("Barbeiro cadastrado.");
              setOpen(false);
              router.push(`/app/barbeiros/${barber.id}`);
            }} />
          )}
        </DialogContent>
      </Dialog>
    </div>
  );
}
