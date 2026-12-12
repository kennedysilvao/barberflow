import {
  Building2,
  CalendarDays,
  LayoutDashboard,
  type LucideIcon,
  Scissors,
  UserCircle,
  UserRound,
  Users,
} from "lucide-react";
import type { Permission } from "@/lib/auth";

export interface NavItem {
  label: string;
  href: string;
  icon: LucideIcon;
  /** Permissão exigida; ausente = visível a todos os membros. */
  permission?: Permission;
  /** Funcionalidade de uma fase futura (exibida desabilitada). */
  soon?: boolean;
}

export const NAV_ITEMS: NavItem[] = [
  { label: "Início", href: "/app", icon: LayoutDashboard },
  { label: "Agenda", href: "/app/agenda", icon: CalendarDays, permission: "APPOINTMENTS_OWN", soon: true },
  { label: "Clientes", href: "/app/clientes", icon: UserRound, permission: "CUSTOMERS_VIEW", soon: true },
  { label: "Barbeiros", href: "/app/barbeiros", icon: Scissors, permission: "BARBERS_MANAGE", soon: true },
  { label: "Equipe", href: "/app/equipe", icon: Users, permission: "TEAM_VIEW" },
  { label: "Barbearia", href: "/app/barbearia", icon: Building2, permission: "TENANT_SETTINGS_MANAGE" },
  { label: "Minha conta", href: "/app/conta", icon: UserCircle },
];
