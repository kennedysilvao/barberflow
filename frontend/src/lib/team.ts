"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { type Me, ME_QUERY_KEY, type TenantRole } from "@/lib/auth";

export type MembershipStatus = "ACTIVE" | "DISABLED";
export type InvitableRole = Exclude<TenantRole, "OWNER">;

export interface TeamMember {
  id: string;
  userId: string;
  fullName: string;
  email: string;
  role: TenantRole;
  status: MembershipStatus;
  createdAt: string;
}

export interface Invitation {
  id: string;
  fullName: string;
  email: string;
  role: InvitableRole;
  barberId: string | null;
  expiresAt: string;
  expired: boolean;
  createdAt: string;
}

export interface InviteInput {
  fullName: string;
  email: string;
  role: InvitableRole;
  barberId: string | null;
}

export interface InvitationPreview {
  tenantName: string;
  fullName: string;
  email: string;
  role: InvitableRole;
}

export function useTeam(enabled = true) {
  return useQuery({ queryKey: ["team"], queryFn: () => api<TeamMember[]>("/team"), enabled });
}

export function useInvitations(enabled = true) {
  return useQuery({ queryKey: ["team", "invitations"], queryFn: () => api<Invitation[]>("/team/invitations"), enabled });
}

function useTeamMutation<TInput, TOutput>(fn: (input: TInput) => Promise<TOutput>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["team"] });
      qc.invalidateQueries({ queryKey: ["barbers"] });
    },
  });
}

export function useInvite() {
  return useTeamMutation((input: InviteInput) => api<Invitation>("/team/invitations", { method: "POST", body: input }));
}

export function useResendInvitation() {
  return useTeamMutation((id: string) => api<Invitation>(`/team/invitations/${id}/resend`, { method: "POST" }));
}

export function useCancelInvitation() {
  return useTeamMutation((id: string) => api(`/team/invitations/${id}`, { method: "DELETE" }));
}

export function useUpdateMember() {
  return useTeamMutation(({ id, role, status }: { id: string; role: InvitableRole; status: MembershipStatus }) =>
    api<TeamMember>(`/team/${id}`, { method: "PUT", body: { role, status } }),
  );
}

export function useInvitationPreview(token: string | null) {
  return useQuery({
    queryKey: ["invitation-preview", token],
    queryFn: () => api<InvitationPreview>("/auth/invitations/preview", { method: "POST", body: { token } }),
    enabled: !!token,
    retry: false,
  });
}

export function useAcceptInvitation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: { token: string; password: string; acceptTerms: boolean }) =>
      api<Me>("/auth/invitations/accept", { method: "POST", body: input }),
    onSuccess: (me) => {
      qc.clear();
      qc.setQueryData(ME_QUERY_KEY, me);
    },
  });
}
