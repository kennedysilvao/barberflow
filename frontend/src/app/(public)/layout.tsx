import Link from "next/link";

/** Páginas públicas (clientes da barbearia): sem menu do painel, foco no celular. */
export default function PublicLayout({ children }: { children: React.ReactNode }) {
  return (
    <div className="flex min-h-svh flex-col bg-muted/30">
      <main className="mx-auto w-full max-w-2xl flex-1 px-4 py-6 sm:py-10">{children}</main>
      <footer className="flex items-center justify-center gap-2 py-6 text-xs text-muted-foreground">
        Agendamento por
        <Link href="/" className="font-medium underline-offset-4 hover:underline">BarblyDigital</Link>
        <span aria-hidden>·</span>
        <Link href="/privacidade" className="underline-offset-4 hover:underline">Privacidade</Link>
        <span aria-hidden>·</span>
        <Link href="/termos" className="underline-offset-4 hover:underline">Termos</Link>
      </footer>
    </div>
  );
}
