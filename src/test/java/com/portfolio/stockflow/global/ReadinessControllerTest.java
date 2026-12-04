package com.portfolio.stockflow.global;

import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReadinessControllerTest {
    private final DataSource dataSource = mock(DataSource.class);
    private final ReadinessController controller = new ReadinessController(dataSource);

    @Test
    void returnsUpAndReleasesTheConnection() throws Exception {
        var connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(1)).thenReturn(true);
        var response = controller.readiness();
        assertEquals(200, response.getStatusCode().value());
        assertEquals("UP", response.getBody().status());
        assertEquals("no-store", response.getHeaders().getCacheControl());
        verify(connection).close();
    }

    @Test
    void returnsUnavailableWhenTheConnectionIsNotValid() throws Exception {
        var connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(1)).thenReturn(false);
        assertEquals(503, controller.readiness().getStatusCode().value());
        verify(connection).close();
    }

    @Test
    void returnsOnlyDownWhenDatabaseConnectionFails() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("private connection details"));
        var response = controller.readiness();
        assertEquals(503, response.getStatusCode().value());
        assertEquals(new ReadinessController.ReadinessResponse("DOWN"), response.getBody());
    }
}
