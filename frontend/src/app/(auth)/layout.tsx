import Link from "next/link";
import { CalendarCheck, MessageCircle, Users } from "lucide-react";
import { Logo } from "@/components/brand/logo";

const highlights = [
  { icon: CalendarCheck, text: "Agenda por barbeiro, sem conflitos de horário" },
  { icon: Users, text: "Clientes com histórico de atendimentos" },
  { icon: MessageCircle, text: "Confirmações e lembretes pelo WhatsApp" },
];

export default function AuthLayout({ children }: { children: React.ReactNode }) {
  return (
    <div className="grid min-h-svh lg:grid-cols-2">
      <aside className="relative hidden flex-col justify-between bg-sidebar p-10 text-sidebar-foreground lg:flex">
        <Link href="/" aria-label="BarberFlow — início">
          <Logo inverted />
        </Link>
        <div className="max-w-md space-y-6">
          <h2 className="text-3xl font-semibold leading-tight text-white">
            A gestão da sua barbearia, simples do primeiro corte ao último cliente do dia.
          </h2>
          <ul className="space-y-3">
            {highlights.map(({ icon: Icon, text }) => (
              <li key={text} className="flex items-center gap-3 text-sidebar-foreground/80">
                <Icon className="size-5 text-gold" aria-hidden />
                {text}
              </li>
            ))}
          </ul>
        </div>
        <p className="text-sm text-sidebar-foreground/50">© BarberFlow</p>
      </aside>
      <main className="flex flex-col items-center justify-center px-4 py-10 sm:px-8">
        <Link href="/" className="mb-8 lg:hidden" aria-label="BarberFlow — início">
          <Logo />
        </Link>
        <div className="w-full max-w-sm">{children}</div>
      </main>
    </div>
  );
}
