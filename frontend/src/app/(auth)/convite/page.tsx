import type { Metadata } from "next";
import { Suspense } from "react";
import { Skeleton } from "@/components/ui/skeleton";
import { AcceptInvitationForm } from "./accept-invitation-form";

export const metadata: Metadata = { title: "Aceitar convite" };

export default function InvitationPage() {
  return (
    <div className="space-y-6">
      <div className="space-y-1.5">
        <h1 className="text-2xl font-semibold tracking-tight">Aceitar convite</h1>
        <p className="text-sm text-muted-foreground">Crie sua senha para acessar o painel da barbearia.</p>
      </div>
      <Suspense fallback={<Skeleton className="h-64 w-full" />}>
        <AcceptInvitationForm />
      </Suspense>
    </div>
  );
}
