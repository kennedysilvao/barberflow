"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { LogOut, Menu } from "lucide-react";
import { cn } from "cn";
import { Logo } from "@/components/brand/logo";
import { Avatar, AvatarFallback } from "@/components/ui/avatar";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Sheet, SheetContent, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { Skeleton } from "@/components/ui/skeleton";
import { can, type Me, ROLE_LABEL, useLogout, useMe } from "@/lib/auth";
import { NAV_ITEMS } from "./nav-items";

function initials(name: string) {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((p) => p[0]!.toUpperCase())
    .join("");
}

function SidebarNav({ me, onNavigate }: { me: Me; onNavigate?: () => void }) {
  const pathname = usePathname();
  const items = NAV_ITEMS.filter((i) => (i.superAdmin ? me.superAdmin : !i.permission || can(me, i.permission)));
  // Item ativo = o de caminho mais longo que contém a página atual (evita destacar /app/plataforma e um subitem juntos).
  const activeHref = items.map((i) => i.href)
    .filter((h) => (h === "/app" ? pathname === "/app" : pathname === h || pathname.startsWith(`${h}/`)))
    .sort((a, b) => b.length - a.length)[0];
  return (
    <nav className="flex flex-col gap-1" aria-label="Menu principal">
      {items.map(({ label, href, icon: Icon, soon }) => {
        const active = href === activeHref;
        if (soon) {
          return (
            <span
              key={href}
              aria-disabled
              className="flex items-center gap-3 rounded-lg px-3 py-2 text-sm text-sidebar-foreground/40"
            >
              <Icon className="size-4" aria-hidden />
              {label}
              <Badge variant="outline" className="ml-auto border-sidebar-border text-[10px] text-sidebar-foreground/50">
                Em breve
              </Badge>
            </span>
          );
        }
        return (
          <Link
            key={href}
            href={href}
            onClick={onNavigate}
            aria-current={active ? "page" : undefined}
            className={cn(
              "flex items-center gap-3 rounded-lg px-3 py-2 text-sm transition-colors",
              active
                ? "bg-sidebar-accent font-medium text-sidebar-accent-foreground"
                : "text-sidebar-foreground/75 hover:bg-sidebar-accent/60 hover:text-sidebar-accent-foreground",
            )}
          >
            <Icon className={cn("size-4", active && "text-sidebar-primary")} aria-hidden />
            {label}
          </Link>
        );
      })}
    </nav>
  );
}

function SidebarContent({ me, onNavigate }: { me: Me; onNavigate?: () => void }) {
  return (
    <div className="flex h-full flex-col gap-6 bg-sidebar p-4 text-sidebar-foreground">
      <Link href="/app" onClick={onNavigate} className="px-2 pt-1 text-white">
        <Logo inverted />
      </Link>
      {me.tenant && (
        <div className="rounded-lg border border-sidebar-border px-3 py-2">
          <p className="truncate text-sm font-medium text-white">{me.tenant.tradeName}</p>
          <p className="text-xs text-sidebar-foreground/60">{ROLE_LABEL[me.tenant.role]}</p>
        </div>
      )}
      <SidebarNav me={me} onNavigate={onNavigate} />
    </div>
  );
}

function UserMenu({ me }: { me: Me }) {
  const router = useRouter();
  const logout = useLogout();
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button variant="ghost" className="h-9 gap-2 px-2" aria-label="Menu do usuário">
          <Avatar className="size-7">
            <AvatarFallback className="bg-primary text-xs text-gold">{initials(me.user.fullName)}</AvatarFallback>
          </Avatar>
          <span className="hidden max-w-40 truncate text-sm sm:inline">{me.user.fullName}</span>
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-56">
        <DropdownMenuLabel className="font-normal">
          <p className="truncate text-sm font-medium">{me.user.fullName}</p>
          <p className="truncate text-xs text-muted-foreground">{me.user.email}</p>
        </DropdownMenuLabel>
        <DropdownMenuSeparator />
        <DropdownMenuItem asChild>
          <Link href="/app/conta">Minha conta</Link>
        </DropdownMenuItem>
        <DropdownMenuItem
          onSelect={async () => {
            await logout.mutateAsync().catch(() => undefined);
            router.replace("/login");
          }}
        >
          <LogOut aria-hidden />
          Sair
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

export function ShellSkeleton() {
  return (
    <div className="flex min-h-svh" aria-busy="true" aria-label="Carregando">
      <div className="hidden w-64 bg-sidebar lg:block" />
      <div className="flex-1 space-y-4 p-8">
        <Skeleton className="h-8 w-48" />
        <Skeleton className="h-32 w-full max-w-3xl" />
      </div>
    </div>
  );
}

/**
 * Estrutura do painel. A verificação real de acesso acontece no backend a cada
 * requisição; aqui apenas redirecionamos para o login quando não há sessão.
 */
export function AppShell({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const { data: me, isPending, isError, refetch } = useMe();
  const [mobileOpen, setMobileOpen] = useState(false);

  useEffect(() => {
    if (!isPending && me === null) {
      router.replace(`/login?motivo=sessao&next=${encodeURIComponent(pathname)}`);
    }
  }, [isPending, me, pathname, router]);

  if (isError) {
    return (
      <div className="flex min-h-svh flex-col items-center justify-center gap-4 p-6 text-center">
        <p className="text-muted-foreground">Não foi possível carregar o painel.</p>
        <Button onClick={() => refetch()}>Tentar novamente</Button>
      </div>
    );
  }
  if (isPending || !me) return <ShellSkeleton />;

  return (
    <div className="flex min-h-svh">
      <aside className="sticky top-0 hidden h-svh w-64 shrink-0 lg:block">
        <SidebarContent me={me} />
      </aside>
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-10 flex h-14 items-center gap-2 border-b bg-background/95 px-4 backdrop-blur sm:px-6">
          <Sheet open={mobileOpen} onOpenChange={setMobileOpen}>
            <SheetTrigger asChild>
              <Button variant="ghost" size="icon" className="lg:hidden" aria-label="Abrir menu">
                <Menu />
              </Button>
            </SheetTrigger>
            <SheetContent side="left" className="w-72 border-none p-0">
              <SheetTitle className="sr-only">Menu</SheetTitle>
              <SidebarContent me={me} onNavigate={() => setMobileOpen(false)} />
            </SheetContent>
          </Sheet>
          <div className="ml-auto">
            <UserMenu me={me} />
          </div>
        </header>
        <main className="flex-1 p-4 sm:p-6 lg:p-8">{children}</main>
      </div>
    </div>
  );
}
