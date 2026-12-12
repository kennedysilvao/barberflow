"use client";

import { useEffect, useState } from "react";

/** Valor que só muda depois de {@code ms} sem alterações (ex.: busca enquanto digita). */
export function useDebounced<T>(value: T, ms = 300): T {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setDebounced(value), ms);
    return () => clearTimeout(timer);
  }, [value, ms]);
  return debounced;
}
