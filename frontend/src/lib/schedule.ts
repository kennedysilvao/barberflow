"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import type { Weekday } from "@/lib/format";

export interface TimeRangeDto {
  start: string;
  end: string;
}

export interface DayDto extends TimeRangeDto {
  weekday: Weekday;
  breaks: TimeRangeDto[];
}

export interface Week {
  days: DayDto[];
}

export function useBusinessHours() {
  return useQuery({ queryKey: ["business-hours"], queryFn: () => api<Week>("/business-hours") });
}

export function useSaveBusinessHours() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (week: Week) => api<Week>("/business-hours", { method: "PUT", body: week }),
    onSuccess: (week) => qc.setQueryData(["business-hours"], week),
  });
}
