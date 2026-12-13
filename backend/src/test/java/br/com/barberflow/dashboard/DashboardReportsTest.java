package br.com.barberflow.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class DashboardReportsTest {

    @Test
    void cellsThatLookLikeFormulasBecomeText() {
        assertThat(DashboardReports.cell("=SUM(A1)")).isEqualTo("'=SUM(A1)");
        assertThat(DashboardReports.cell("+5511")).isEqualTo("'+5511");
        assertThat(DashboardReports.cell("-1")).isEqualTo("'-1");
        assertThat(DashboardReports.cell("@cmd")).isEqualTo("'@cmd");
        assertThat(DashboardReports.cell("João")).isEqualTo("João");
        assertThat(DashboardReports.cell(null)).isEmpty();
    }

    @Test
    void separatorsQuotesAndLineBreaksAreQuoted() {
        assertThat(DashboardReports.cell("Corte; barba")).isEqualTo("\"Corte; barba\"");
        assertThat(DashboardReports.cell("O \"Zé\"")).isEqualTo("\"O \"\"Zé\"\"\"");
        assertThat(DashboardReports.cell("a\nb")).isEqualTo("\"a\nb\"");
        assertThat(DashboardReports.toCsv(List.of(List.of("A", "B"), List.of("1", "2"))))
                .isEqualTo("﻿A;B\r\n1;2\r\n");
    }

    @Test
    void moneyUsesDecimalComma() {
        assertThat(DashboardReports.money(0)).isEqualTo("0,00");
        assertThat(DashboardReports.money(4505)).isEqualTo("45,05");
        assertThat(DashboardReports.money(123456)).isEqualTo("1234,56");
    }
}
