import {
  BadgeDollarSign,
  BarChart3,
  Building2,
  CalendarDays,
  LayoutDashboard,
  Mail,
  MessageCircle,
  ShieldCheck,
  Settings,
  Store,
  Tag,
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
  /** Visível somente para a equipe da plataforma (SUPER_ADMIN). */
  superAdmin?: boolean;
}

export const NAV_ITEMS: NavItem[] = [
  { label: "Início", href: "/app", icon: LayoutDashboard },
  { label: "Indicadores", href: "/app/indicadores", icon: BarChart3, permission: "DASHBOARD_VIEW" },
  { label: "Agenda", href: "/app/agenda", icon: CalendarDays, permission: "APPOINTMENTS_OWN" },
  { label: "Clientes", href: "/app/clientes", icon: UserRound, permission: "CUSTOMERS_MANAGE" },
  { label: "Barbeiros", href: "/app/barbeiros", icon: Scissors, permission: "BARBERS_MANAGE" },
  { label: "Serviços", href: "/app/servicos", icon: Tag, permission: "SERVICES_MANAGE" },
  { label: "Equipe", href: "/app/equipe", icon: Users, permission: "TEAM_VIEW" },
  { label: "Barbearia", href: "/app/barbearia", icon: Building2, permission: "TENANT_SETTINGS_MANAGE" },
  { label: "Notificações", href: "/app/notificacoes", icon: Mail, permission: "NOTIFICATIONS_MANAGE" },
  { label: "WhatsApp", href: "/app/whatsapp", icon: MessageCircle, permission: "WHATSAPP_MANAGE" },
  { label: "Configurações", href: "/app/configuracoes", icon: Settings, permission: "TENANT_SETTINGS_MANAGE" },
  { label: "Plataforma", href: "/app/plataforma", icon: ShieldCheck, superAdmin: true },
  { label: "Barbearias", href: "/app/plataforma/barbearias", icon: Store, superAdmin: true },
  { label: "Planos", href: "/app/plataforma/planos", icon: BadgeDollarSign, superAdmin: true },
  { label: "WhatsApp (plataforma)", href: "/app/plataforma/whatsapp", icon: MessageCircle, superAdmin: true },
  { label: "Minha conta", href: "/app/conta", icon: UserCircle },
];
