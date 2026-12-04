package com.portfolio.stockflow.global;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.SQLException;

@RestController
public class ReadinessController {
    private final DataSource dataSource;

    public ReadinessController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping("/api/ready")
    public ResponseEntity<ReadinessResponse> readiness() {
        boolean ready = false;
        try (var connection = dataSource.getConnection()) {
            ready = connection.isValid(1);
        } catch (SQLException ignored) {
            // Connection details must not appear in the public response.
        }
        return ResponseEntity.status(ready ? 200 : 503).cacheControl(CacheControl.noStore())
                .body(new ReadinessResponse(ready ? "UP" : "DOWN"));
    }

    public record ReadinessResponse(String status) { }
}
