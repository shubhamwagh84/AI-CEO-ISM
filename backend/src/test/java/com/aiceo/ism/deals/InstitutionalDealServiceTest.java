package com.aiceo.ism.deals;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.fasterxml.jackson.databind.ObjectMapper;

class InstitutionalDealServiceTest {

    @Test
    void extractsUniqueSymbolsFromChangingJsonShapes() {
        InstitutionalDealService service = new InstitutionalDealService(jdbcTemplate(), new ObjectMapper());

        InstitutionalDealUploadResponse response = service.replaceLatest("BULK_DEAL", """
                {
                  "data": [
                    { "BD_SYMBOL": "RELIANCE", "qty": 100 },
                    { "security": { "symbol": "NSE:INFY-EQ" } },
                    { "details": { "tradingSymbol": "DMART" } },
                    { "nested": [{ "underlyingSymbol": "RELIANCE" }, { "CH_SYMBOL": "TCS" }] }
                  ]
                }
                """);

        assertThat(response.symbols()).containsExactly("RELIANCE", "INFY", "DMART", "TCS");
        assertThat(response.symbolsCsv()).isEqualTo("RELIANCE,INFY,DMART,TCS");
        assertThat(service.latestSymbols("BULK_DEAL")).containsExactly("RELIANCE", "INFY", "DMART", "TCS");
    }

    private JdbcTemplate jdbcTemplate() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("org.h2.Driver");
        dataSource.setUrl("jdbc:h2:mem:institutional_deals_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        dataSource.setUsername("sa");
        dataSource.setPassword("");
        return new JdbcTemplate(dataSource);
    }
}
