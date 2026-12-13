-- Fase 5: dashboard.
-- Os indicadores são calculados a partir de appointments (índice appointments_time_ix já cobre o período).
-- O faturamento estimado só é visível ao gerente se o proprietário permitir.

ALTER TABLE tenant_settings
    ADD COLUMN manager_can_view_revenue boolean NOT NULL DEFAULT false;
