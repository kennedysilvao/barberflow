"use client";

import { useMemo, useState } from "react";
import Link from "next/link";
import { ArrowLeft, Cake, Mail, MessageCircle, Pencil, Phone, ShieldOff, UserX } from "lucide-react";
import { toast } from "sonner";
import { StatusPill } from "@/components/appointments/status-pill";
import { CustomerDialog } from "@/components/customers/customer-dialog";
import { ConfirmDialog } from "@/components/feedback/confirm-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiError } from "@/lib/api";
import { useCustomerHistory } from "@/lib/appointments";
import { can, useMe } from "@/lib/auth";
import { useCustomer } from "@/lib/customers";
import { datePart, formatInstantDate, formatLocalDate, formatLocalDateTime, formatMoney, formatPhone } from "@/lib/format";
import { useAnonymizeCustomer } from "@/lib/privacy";

export function CustomerDetail({ id }: { id: string }) {
  const { data: customer, isPending, error } = useCustomer(id);
  const history = useCustomerHistory(id);
  const [editing, setEditing] = useState(false);
  const { data: me } = useMe();
  const anonymize = useAnonymizeCustomer();

  const erase = async () => {
    try {
      await anonymize.mutateAsync(id);
      toast.success("Dados pessoais excluídos.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível excluir os dados.");
    }
  };

  const stats = useMemo(() => {
    const list = history.data ?? [];
    const completed = list.filter((a) => a.status === "COMPLETED");
    return {
      visits: completed.length,
      spent: completed.reduce((sum, a) => sum + a.priceCents, 0),
      noShows: list.filter((a) => a.status === "NO_SHOW").length,
      lastVisit: completed[0]?.startsAt ?? null,
    };
  }, [history.data]);

  if (isPending) return <Skeleton className="h-96 w-full max-w-4xl" />;
  if (error || !customer) {
    return (
      <Alert variant="destructive" className="max-w-4xl">
        <AlertDescription>
          {error instanceof ApiError && error.status === 404 ? "Cliente não encontrado." : "Não foi possível carregar o cliente."}
        </AlertDescription>
      </Alert>
    );
  }

  return (
    <div className="max-w-4xl space-y-6">
      <Button variant="ghost" size="sm" asChild className="-ml-2">
        <Link href="/app/clientes"><ArrowLeft aria-hidden /> Clientes</Link>
      </Button>

      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="space-y-1">
          <h1 className="text-2xl font-semibold tracking-tight">{customer.name}</h1>
          <p className="text-sm text-muted-foreground">Cliente desde {formatInstantDate(customer.createdAt)}</p>
        </div>
        {!customer.anonymizedAt && (
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" onClick={() => setEditing(true)}><Pencil aria-hidden /> Editar</Button>
            {can(me, "CUSTOMER_DATA_ERASE") && (
              <ConfirmDialog
                trigger={<Button variant="outline" className="text-destructive" disabled={anonymize.isPending}><UserX aria-hidden /> Excluir dados pessoais</Button>}
                title="Excluir os dados pessoais deste cliente?"
                description="Nome, telefone, e-mail, nascimento, observações e autorização de WhatsApp serão apagados, e os links de agendamento deixam de funcionar. O histórico de atendimentos continua, sem identificar a pessoa. Não é possível desfazer."
                confirmLabel="Excluir dados"
                destructive
                onConfirm={erase}
              />
            )}
          </div>
        )}
      </div>

      <div className="grid gap-4 md:grid-cols-3">
        <Card className="md:col-span-2">
          <CardHeader><CardTitle className="text-base">Contato</CardTitle></CardHeader>
          <CardContent className="space-y-3 text-sm">
            {customer.anonymizedAt && (
              <p className="flex items-start gap-2 rounded-lg bg-muted/60 p-3">
                <ShieldOff className="mt-0.5 size-4 shrink-0 text-muted-foreground" aria-hidden />
                Os dados pessoais deste cliente foram excluídos em {formatInstantDate(customer.anonymizedAt)}, a pedido (LGPD).
                O histórico continua na agenda e nos indicadores, sem identificar a pessoa.
              </p>
            )}
            {customer.phone && (
              <p className="flex items-center gap-2"><Phone className="size-4 text-muted-foreground" aria-hidden />
                <a href={`tel:+${customer.phone}`} className="underline-offset-4 hover:underline">{formatPhone(customer.phone)}</a></p>
            )}
            {customer.email && <p className="flex items-center gap-2"><Mail className="size-4 text-muted-foreground" aria-hidden />{customer.email}</p>}
            {customer.birthDate && <p className="flex items-center gap-2"><Cake className="size-4 text-muted-foreground" aria-hidden />{formatLocalDate(`${customer.birthDate}T00:00:00`)}</p>}
            <p className="flex items-start gap-2"><MessageCircle className="mt-0.5 size-4 text-muted-foreground" aria-hidden />
              {customer.whatsappOptIn
                ? `Autorizou mensagens pelo WhatsApp em ${formatInstantDate(customer.whatsappOptInAt!)} (${customer.whatsappOptInSource === "ONLINE_BOOKING" ? "agendamento online" : "informado à equipe"}).`
                : "Não autorizou mensagens pelo WhatsApp."}
            </p>
            {customer.notes && <p className="rounded-lg bg-muted/60 p-3">{customer.notes}</p>}
          </CardContent>
        </Card>
        <Card>
          <CardHeader><CardTitle className="text-base">Resumo</CardTitle></CardHeader>
          <CardContent>
            <dl className="grid grid-cols-2 gap-3 text-sm md:grid-cols-1">
              <div><dt className="text-muted-foreground">Atendimentos</dt><dd className="text-lg font-semibold">{stats.visits}</dd></div>
              <div><dt className="text-muted-foreground">Total gasto</dt><dd className="text-lg font-semibold">{formatMoney(stats.spent)}</dd></div>
              <div><dt className="text-muted-foreground">Última visita</dt><dd>{stats.lastVisit ? formatLocalDate(stats.lastVisit) : "—"}</dd></div>
              <div><dt className="text-muted-foreground">Faltas</dt><dd>{stats.noShows}</dd></div>
            </dl>
          </CardContent>
        </Card>
      </div>

      <Card className="py-0">
        <CardHeader className="pt-6"><CardTitle className="text-base">Histórico</CardTitle></CardHeader>
        {history.isPending && <CardContent><Skeleton className="h-32 w-full" /></CardContent>}
        {history.data && history.data.length === 0 && (
          <CardContent className="pb-6 text-sm text-muted-foreground">Nenhum agendamento ainda.</CardContent>
        )}
        {history.data && history.data.length > 0 && (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="border-y bg-muted/50 text-left text-muted-foreground">
                <tr>
                  <th scope="col" className="px-4 py-3 font-medium">Data</th>
                  <th scope="col" className="px-4 py-3 font-medium">Serviço</th>
                  <th scope="col" className="hidden px-4 py-3 font-medium sm:table-cell">Profissional</th>
                  <th scope="col" className="px-4 py-3 text-right font-medium">Valor</th>
                  <th scope="col" className="px-4 py-3 font-medium">Situação</th>
                </tr>
              </thead>
              <tbody>
                {history.data.map((a) => (
                  <tr key={a.id} className="border-b last:border-0">
                    <td className="px-4 py-3 tabular-nums" title={datePart(a.startsAt)}>{formatLocalDateTime(a.startsAt)}</td>
                    <td className="px-4 py-3">{a.serviceName}</td>
                    <td className="hidden px-4 py-3 sm:table-cell">{a.barber.name}</td>
                    <td className="px-4 py-3 text-right tabular-nums">{formatMoney(a.priceCents)}</td>
                    <td className="px-4 py-3"><StatusPill status={a.status} /></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <CustomerDialog open={editing} onOpenChange={setEditing} customer={customer} />
    </div>
  );
}
