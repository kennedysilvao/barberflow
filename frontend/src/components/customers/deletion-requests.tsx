"use client";

import { useState } from "react";
import Link from "next/link";
import { Loader2, ShieldAlert } from "lucide-react";
import { toast } from "sonner";
import { ConfirmDialog } from "@/components/feedback/confirm-dialog";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { ApiError } from "@/lib/api";
import { can, useMe } from "@/lib/auth";
import { formatInstantDate } from "@/lib/format";
import {
  DELETION_SOURCE_LABEL,
  type DeletionRequest,
  useAnonymizeCustomer,
  useDeletionRequests,
  useRejectDeletion,
} from "@/lib/privacy";

/**
 * Solicitações de exclusão de dados (LGPD) em aberto. Só o proprietário vê e
 * responde; some quando não há nada pendente.
 */
export function DeletionRequests() {
  const { data: me } = useMe();
  const allowed = can(me, "CUSTOMER_DATA_ERASE");
  const { data } = useDeletionRequests("PENDING", allowed);
  if (!allowed || !data || data.length === 0) return null;

  return (
    <Card className="mb-4 border-amber-500/40">
      <CardHeader>
        <CardTitle className="flex items-center gap-2 text-base">
          <ShieldAlert className="size-4 text-amber-600" aria-hidden />
          {data.length === 1 ? "1 pedido de exclusão de dados" : `${data.length} pedidos de exclusão de dados`}
        </CardTitle>
        <CardDescription>
          A LGPD dá até 15 dias para responder. Exclua os dados ou, se houver obrigação legal de mantê-los, recuse informando o motivo.
        </CardDescription>
      </CardHeader>
      <CardContent className="divide-y p-0">
        {data.map((r) => <RequestRow key={r.id} request={r} />)}
      </CardContent>
    </Card>
  );
}

function RequestRow({ request }: { request: DeletionRequest }) {
  const anonymize = useAnonymizeCustomer();

  const erase = async () => {
    try {
      await anonymize.mutateAsync(request.customerId);
      toast.success("Dados pessoais excluídos.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível excluir os dados.");
    }
  };

  return (
    <div className="flex flex-col gap-3 px-6 py-4 sm:flex-row sm:items-center sm:justify-between">
      <div className="min-w-0 text-sm">
        <Link href={`/app/clientes/${request.customerId}`} className="font-medium underline-offset-4 hover:underline">
          {request.customerName ?? "Cliente"}
        </Link>
        <p className="text-muted-foreground">
          Pedido em {formatInstantDate(request.requestedAt)} · {DELETION_SOURCE_LABEL[request.source]}
        </p>
      </div>
      <div className="flex shrink-0 flex-wrap gap-2">
        <RejectDialog request={request} />
        <ConfirmDialog
          trigger={<Button size="sm" variant="destructive" disabled={anonymize.isPending}>
            {anonymize.isPending && <Loader2 className="animate-spin" aria-hidden />} Excluir dados</Button>}
          title="Excluir os dados pessoais deste cliente?"
          description="Nome, telefone, e-mail, nascimento, observações e autorização de WhatsApp serão apagados. O histórico de atendimentos continua, sem identificar a pessoa. Não é possível desfazer."
          confirmLabel="Excluir dados"
          destructive
          onConfirm={erase}
        />
      </div>
    </div>
  );
}

function RejectDialog({ request }: { request: DeletionRequest }) {
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState("");
  const reject = useRejectDeletion();

  const submit = async () => {
    try {
      await reject.mutateAsync({ id: request.id, reason: reason.trim() });
      toast.success("Pedido recusado e registrado.");
      setOpen(false);
      setReason("");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível registrar a recusa.");
    }
  };

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild><Button size="sm" variant="outline">Recusar</Button></DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Recusar o pedido de {request.customerName ?? "cliente"}</DialogTitle>
          <DialogDescription>
            Só recuse quando houver motivo legal para manter os dados (por exemplo, uma disputa em andamento).
            Informe esse motivo ao cliente pelos canais da barbearia.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-2">
          <Label htmlFor={`reason-${request.id}`}>Motivo</Label>
          <Textarea id={`reason-${request.id}`} rows={3} maxLength={300} value={reason}
            onChange={(e) => setReason(e.target.value)} />
        </div>
        <DialogFooter>
          <Button variant="ghost" onClick={() => setOpen(false)}>Voltar</Button>
          <Button onClick={submit} disabled={!reason.trim() || reject.isPending}>
            {reject.isPending && <Loader2 className="animate-spin" aria-hidden />} Recusar pedido
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
