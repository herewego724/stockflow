package com.portfolio.stockflow.product.dto;

import com.portfolio.stockflow.product.domain.StockMovementType;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

public record StockMovementFilter(LocalDate from, LocalDate to, StockMovementType type) {
    private static final ZoneId HISTORY_ZONE = ZoneId.of("Asia/Seoul");

    public StockMovementFilter {
        if ((from != null && (from.getYear() < 1 || from.getYear() > 9999))
                || (to != null && (to.getYear() < 1 || to.getYear() > 9999))) {
            throw new IllegalArgumentException("날짜는 0001~9999년 범위로 입력해 주세요.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("시작일은 종료일보다 늦을 수 없습니다.");
        }
    }

    public Instant fromInclusive() {
        return from == null ? null : from.atStartOfDay(HISTORY_ZONE).toInstant();
    }

    public Instant toExclusive() {
        return to == null ? null : to.plusDays(1).atStartOfDay(HISTORY_ZONE).toInstant();
    }
}
