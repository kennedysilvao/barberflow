"use client";

import { useState } from "react";
import Link from "next/link";
import { ChevronLeft, ChevronRight, MessageCircle, Plus, Search, UserRound } from "lucide-react";
import { useRouter } from "next/navigation";
import { PageHeader } from "@/components/app-shell/page-header";
import { CustomerDialog } from "@/components/customers/customer-dialog";
import { DeletionRequests } from "@/components/customers/deletion-requests";
import { EmptyState } from "@/components/feedback/empty-state";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { useCustomers } from "@/lib/customers";
import { formatInstantDate, formatPhone } from "@/lib/format";
import { useDebounced } from "@/lib/use-debounced";

const PAGE_SIZE = 20;

export default function CustomersPage() {
  const router = useRouter();
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const debounced = useDebounced(query, 300);
  const { data, isPending, isError, isPlaceholderData } = useCustomers(debounced, page, PAGE_SIZE);
  const pages = data ? Math.max(1, Math.ceil(data.total / PAGE_SIZE)) : 1;

  const newButton = <Button onClick={() => setCreating(true)}><Plus aria-hidden /> Novo cliente</Button>;

  return (
    <div className="max-w-5xl">
      <PageHeader title="Clientes" description="Cadastro, observações e histórico de atendimentos." actions={newButton} />

      <DeletionRequests />

      <div className="relative mb-3">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
        <Input value={query} onChange={(e) => { setQuery(e.target.value); setPage(0); }}
          placeholder="Buscar por nome ou telefone" aria-label="Buscar cliente" className="h-10 pl-9" />
      </div>

      {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar os clientes.</AlertDescription></Alert>}
      {isPending && <Skeleton className="h-64 w-full" />}

      {data && data.total === 0 && !debounced && (
        <EmptyState icon={UserRound} title="Nenhum cliente ainda"
          description="Os clientes que agendam pela página pública aparecem aqui automaticamente. Você também pode cadastrar manualmente."
          action={newButton} />
      )}

      {data && (data.total > 0 || debounced) && (
        <Card className={`overflow-hidden py-0 ${isPlaceholderData ? "opacity-70" : ""}`}>
          <table className="w-full text-sm">
            <thead className="border-b bg-muted/50 text-left text-muted-foreground">
              <tr>
                <th scope="col" className="px-4 py-3 font-medium">Nome</th>
                <th scope="col" className="px-4 py-3 font-medium">Telefone</th>
                <th scope="col" className="hidden px-4 py-3 font-medium sm:table-cell">WhatsApp</th>
                <th scope="col" className="hidden px-4 py-3 font-medium md:table-cell">Cliente desde</th>
              </tr>
            </thead>
            <tbody>
              {data.items.length === 0 && (
                <tr><td colSpan={4} className="px-4 py-8 text-center text-muted-foreground">Nenhum cliente encontrado.</td></tr>
              )}
              {data.items.map((c) => (
                <tr key={c.id} className="cursor-pointer border-b last:border-0 hover:bg-muted/40"
                  onClick={() => router.push(`/app/clientes/${c.id}`)}>
                  <td className="px-4 py-3">
                    <Link href={`/app/clientes/${c.id}`} className="font-medium underline-offset-4 hover:underline"
                      onClick={(e) => e.stopPropagation()}>{c.name}</Link>
                  </td>
                  <td className="px-4 py-3 tabular-nums">
                    {c.anonymizedAt ? <span className="text-muted-foreground">Dados excluídos</span> : formatPhone(c.phone)}
                  </td>
                  <td className="hidden px-4 py-3 sm:table-cell">
                    {c.whatsappOptIn
                      ? <span className="inline-flex items-center gap-1 text-emerald-700 dark:text-emerald-300"><MessageCircle className="size-3.5" aria-hidden /> Autorizado</span>
                      : <span className="text-muted-foreground">Não autorizado</span>}
                  </td>
                  <td className="hidden px-4 py-3 text-muted-foreground md:table-cell">{formatInstantDate(c.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}

      {data && pages > 1 && (
        <nav className="mt-3 flex items-center justify-end gap-2 text-sm" aria-label="Paginação">
          <span className="text-muted-foreground">Página {page + 1} de {pages}</span>
          <Button variant="outline" size="icon" aria-label="Página anterior" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
            <ChevronLeft aria-hidden />
          </Button>
          <Button variant="outline" size="icon" aria-label="Próxima página" disabled={page + 1 >= pages} onClick={() => setPage((p) => p + 1)}>
            <ChevronRight aria-hidden />
          </Button>
        </nav>
      )}

      <CustomerDialog open={creating} onOpenChange={setCreating} onSaved={(c) => router.push(`/app/clientes/${c.id}`)} />
    </div>
  );
}
