"use client";

import { ShieldAlert } from "lucide-react";
import { EmptyState } from "@/components/feedback/empty-state";
import { Skeleton } from "@/components/ui/skeleton";
import { useMe } from "@/lib/auth";

/** Conteúdo exclusivo da equipe da plataforma (a API também recusa os demais). */
export function AdminOnly({ children }: { children: React.ReactNode }) {
  const { data: me, isPending } = useMe();
  if (isPending) return <Skeleton className="h-64 w-full max-w-5xl" />;
  if (!me?.superAdmin) {
    return <EmptyState icon={ShieldAlert} title="Acesso restrito" description="Esta área é exclusiva da equipe da plataforma." />;
  }
  return <>{children}</>;
}
