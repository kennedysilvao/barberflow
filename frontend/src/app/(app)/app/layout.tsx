import { Suspense } from "react";
import { AppShell, ShellSkeleton } from "@/components/app-shell/app-shell";

/**
 * O painel depende da sessão e da URL (menu ativo, rotas com ID), dados que só
 * existem na requisição. O Suspense define o esqueleto como parte estática
 * (Cache Components) e o restante chega por streaming.
 */
export default function PanelLayout({ children }: { children: React.ReactNode }) {
  return (
    <Suspense fallback={<ShellSkeleton />}>
      <AppShell>{children}</AppShell>
    </Suspense>
  );
}
