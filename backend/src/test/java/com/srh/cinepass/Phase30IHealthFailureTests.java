package com.srh.cinepass;

import com.srh.cinepass.controller.HealthController;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import javax.sql.DataSource;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit-level proof that a database outage surfaces as HTTP 503. */
class Phase30IHealthFailureTests {

    @Test
    void readinessReturns503WhenDatabaseIsUnavailable() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("simulated outage"));

        var response = new HealthController(dataSource).ready();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).containsEntry("status", "NOT_READY");
        assertThat(response.getBody()).containsEntry("database", "DISCONNECTED");
    }
}
