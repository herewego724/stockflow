package com.portfolio.stockflow.global;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StatusController {

    @GetMapping("/api/status")
    public StatusResponse status() {
        return new StatusResponse(
                "UP",
                "StockFlow",
                "서버가 정상적으로 실행 중입니다."
        );
    }

    public record StatusResponse(
            String status,
            String service,
            String message
    ) {
    }
}