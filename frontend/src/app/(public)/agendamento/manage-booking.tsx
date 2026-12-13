"use client";

import { useState, useSyncExternalStore } from "react";
import Link from "next/link";
import { CalendarX, Loader2, ShieldCheck } from "lucide-react";
import { toast } from "sonner";
import { StatusPill } from "@/components/appointments/status-pill";
import { Alert, AlertDescription } from "@/components/ui/alert";
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { Textarea } from "@/components/ui/textarea";
import { ApiError } from "@/lib/api";
import { datePart, formatDayLong, formatLocalDateTime, formatMoney, timePart } from "@/lib/format";
import { useCancelBooking, useManageLookup, useRequestDataDeletion } from "@/lib/public-booking";

/** O token fica no fragmento (#…): nunca vai ao servidor nem aparece em logs. */
function subscribe(callback: () => void) {
  window.addEventListener("hashchange", callback);
  return () => window.removeEventListener("hashchange", callback);
}

function readToken(): string | null {
  const token = window.location.hash.slice(1).trim();
  return token.length > 0 && token.length <= 100 ? token : null;
}

export function ManageBooking() {
  const token = useSyncExternalStore(subscribe, readToken, () => undefined);
  if (token === undefined) return <Skeleton className="h-80 w-full" />;
  if (token === null) return <Invalid />;
  return <BookingCard token={token} />;
}

function Invalid() {
  return (
    <Card>
      <CardContent className="space-y-2 py-10 text-center">
        <CalendarX className="mx-auto size-8 text-muted-foreground" aria-hidden />
        <p className="font-medium">Link de agendamento inválido</p>
        <p className="text-sm text-muted-foreground">Use o link completo recebido ao agendar ou fale com a barbearia.</p>
      </CardContent>
    </Card>
  );
}

function BookingCard({ token }: { token: string }) {
  const { data, isPending, error } = useManageLookup(token);
  const cancel = useCancelBooking();
  const [reason, setReason] = useState("");
  const booking = cancel.data ?? data;

  if (isPending) return <Skeleton className="h-80 w-full" />;
  if (error instanceof ApiError && error.status === 404) return <Invalid />;
  if (error || !booking) {
    return <Alert variant="destructive"><AlertDescription>Não foi possível carregar o agendamento. Tente novamente.</AlertDescription></Alert>;
  }

  const doCancel = async () => {
    try {
      await cancel.mutateAsync({ token, reason: reason.trim() || null });
      toast.success("Agendamento cancelado.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível cancelar.");
    }
  };

  const open = booking.status === "PENDING" || booking.status === "CONFIRMED";

  return (
    <div className="space-y-6">
      <div className="space-y-1">
        <p className="text-sm text-muted-foreground">{booking.barbershopName}</p>
        <h1 className="text-2xl font-semibold tracking-tight">Seu agendamento</h1>
      </div>
      <Card>
        <CardContent className="space-y-4">
          <StatusPill status={booking.status} />
          <dl className="grid gap-2 text-sm">
            <div className="flex justify-between gap-3"><dt className="text-muted-foreground">Quando</dt>
              <dd className="text-right font-medium first-letter:uppercase">{formatDayLong(datePart(booking.startsAt))}, {timePart(booking.startsAt)}</dd></div>
            <div className="flex justify-between gap-3"><dt className="text-muted-foreground">Serviço</dt><dd className="text-right">{booking.serviceName}</dd></div>
            <div className="flex justify-between gap-3"><dt className="text-muted-foreground">Profissional</dt><dd className="text-right">{booking.barberName}</dd></div>
            <div className="flex justify-between gap-3"><dt className="text-muted-foreground">Valor</dt><dd className="text-right tabular-nums">{formatMoney(booking.priceCents)}</dd></div>
            <div className="flex justify-between gap-3"><dt className="text-muted-foreground">Nome</dt><dd className="text-right">{booking.customerName}</dd></div>
          </dl>

          {booking.canCancel && (
            <AlertDialog>
              <AlertDialogTrigger asChild>
                <Button variant="outline" className="w-full text-destructive">Cancelar agendamento</Button>
              </AlertDialogTrigger>
              <AlertDialogContent>
                <AlertDialogHeader>
                  <AlertDialogTitle>Cancelar este horário?</AlertDialogTitle>
                  <AlertDialogDescription>O horário fica livre para outra pessoa. Para voltar, será preciso agendar de novo.</AlertDialogDescription>
                </AlertDialogHeader>
                <Textarea aria-label="Motivo (opcional)" placeholder="Motivo (opcional)" rows={2} maxLength={300}
                  value={reason} onChange={(e) => setReason(e.target.value)} />
                <AlertDialogFooter>
                  <AlertDialogCancel>Manter agendamento</AlertDialogCancel>
                  <Button variant="destructive" disabled={cancel.isPending} onClick={doCancel}>
                    {cancel.isPending && <Loader2 className="animate-spin" aria-hidden />} Cancelar
                  </Button>
                </AlertDialogFooter>
              </AlertDialogContent>
            </AlertDialog>
          )}
          {open && !booking.canCancel && (
            <p className="text-sm text-muted-foreground">
              O cancelamento online era possível até {formatLocalDateTime(booking.cancellationDeadline)}. Para mudanças, fale com a barbearia.
            </p>
          )}
        </CardContent>
      </Card>
      <Button variant="ghost" asChild className="w-full">
        <Link href={`/b/${booking.barbershopSlug}`}>Agendar outro horário</Link>
      </Button>
      <PrivacyCard token={token} barbershopName={booking.barbershopName} />
    </div>
  );
}

/** Direito do titular (LGPD): pedir à barbearia a exclusão dos dados pessoais. */
function PrivacyCard({ token, barbershopName }: { token: string; barbershopName: string }) {
  const request = useRequestDataDeletion();

  const send = async () => {
    try {
      await request.mutateAsync(token);
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível enviar o pedido. Tente novamente.");
    }
  };

  return (
    <Card>
      <CardContent className="space-y-3 text-sm">
        <p className="flex items-center gap-2 font-medium"><ShieldCheck className="size-4 text-muted-foreground" aria-hidden /> Seus dados</p>
        <p className="text-muted-foreground">
          {barbershopName} guarda seu nome, telefone e histórico para cuidar dos seus agendamentos.
          Veja a <Link href="/privacidade" className="underline underline-offset-4">política de privacidade</Link>.
        </p>
        {request.isSuccess ? (
          <p role="status" className="rounded-lg bg-muted/60 p-3">
            Pedido enviado. A barbearia tem até 15 dias para responder. Depois da exclusão, este link deixa de funcionar.
          </p>
        ) : (
          <AlertDialog>
            <AlertDialogTrigger asChild>
              <Button variant="outline" size="sm">Pedir a exclusão dos meus dados</Button>
            </AlertDialogTrigger>
            <AlertDialogContent>
              <AlertDialogHeader>
                <AlertDialogTitle>Pedir a exclusão dos seus dados?</AlertDialogTitle>
                <AlertDialogDescription>
                  A barbearia vai apagar seu nome, telefone, e-mail e observações. Se você tiver um horário marcado,
                  ela pode pedir que ele seja cancelado antes. Algumas informações podem ser mantidas quando a lei exigir.
                </AlertDialogDescription>
              </AlertDialogHeader>
              <AlertDialogFooter>
                <AlertDialogCancel>Voltar</AlertDialogCancel>
                <Button onClick={send} disabled={request.isPending}>
                  {request.isPending && <Loader2 className="animate-spin" aria-hidden />} Enviar pedido
                </Button>
              </AlertDialogFooter>
            </AlertDialogContent>
          </AlertDialog>
        )}
      </CardContent>
    </Card>
  );
}
