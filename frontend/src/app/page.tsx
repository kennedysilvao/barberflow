import Link from "next/link";
import { CalendarCheck, Clock, Mail, Smartphone, Users, BarChart3 } from "lucide-react";
import { Logo } from "@/components/brand/logo";
import { Button } from "@/components/ui/button";

const features = [
  { icon: CalendarCheck, title: "Agenda sem conflitos", text: "Cada barbeiro com sua agenda, respeitando horários, intervalos e folgas." },
  { icon: Smartphone, title: "Agendamento online", text: "Seus clientes agendam pelo celular, sem precisar criar conta." },
  { icon: Mail, title: "Avisos automáticos", text: "Confirmações, remarcações, cancelamentos e lembretes enviados por e-mail." },
  { icon: Users, title: "Clientes e histórico", text: "Serviços realizados, datas, barbeiros e valores em um só lugar." },
  { icon: Clock, title: "Menos faltas", text: "Lembretes configuráveis 24 h e 2 h antes do horário." },
  { icon: BarChart3, title: "Indicadores", text: "Atendimentos, cancelamentos e faturamento estimado por período." },
];

export default function LandingPage() {
  return (
    <div className="flex min-h-svh flex-col">
      <header className="border-b">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
          <Logo />
          <nav className="flex items-center gap-2">
            <Button asChild variant="ghost">
              <Link href="/login">Entrar</Link>
            </Button>
            <Button asChild>
              <Link href="/cadastro" aria-label="Cadastrar barbearia">Cadastrar<span className="hidden sm:inline"> barbearia</span></Link>
            </Button>
          </nav>
        </div>
      </header>

      <main className="flex-1">
        <section className="bg-sidebar text-sidebar-foreground">
          <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6 sm:py-28">
            <p className="mb-4 text-sm font-medium uppercase tracking-widest text-gold">Gestão para barbearias</p>
            <h1 className="max-w-3xl text-4xl font-semibold leading-tight text-white sm:text-5xl">
              Agenda cheia, cadeira ocupada e cliente sempre avisado.
            </h1>
            <p className="mt-6 max-w-2xl text-lg text-sidebar-foreground/75">
              O BarblyDigital organiza horários, barbeiros, clientes e agendamentos online da sua barbearia em um só lugar.
            </p>
            <div className="mt-10 flex flex-wrap gap-3">
              <Button asChild size="lg" className="h-11 bg-gold px-5 text-gold-foreground hover:bg-gold/90">
                <Link href="/cadastro">Começar agora</Link>
              </Button>
              <Button asChild size="lg" variant="outline" className="h-11 border-sidebar-border bg-transparent px-5 text-white hover:bg-sidebar-accent hover:text-white">
                <Link href="/login">Já tenho conta</Link>
              </Button>
            </div>
          </div>
        </section>

        <section className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
          <div className="grid gap-8 sm:grid-cols-2 lg:grid-cols-3">
            {features.map(({ icon: Icon, title, text }) => (
              <div key={title} className="space-y-2">
                <Icon className="size-6 text-gold" aria-hidden />
                <h2 className="font-semibold">{title}</h2>
                <p className="text-sm text-muted-foreground">{text}</p>
              </div>
            ))}
          </div>
        </section>
      </main>

      <footer className="border-t">
        <div className="mx-auto max-w-6xl px-4 py-6 text-sm text-muted-foreground sm:px-6">© BarblyDigital</div>
      </footer>
    </div>
  );
}
