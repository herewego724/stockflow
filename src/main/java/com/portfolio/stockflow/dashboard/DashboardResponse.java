package com.portfolio.stockflow.dashboard;

import java.time.Instant;
import java.util.List;

public record DashboardResponse(DashboardMetrics metrics, List<DashboardMovement> recentMovements, Instant generatedAt) { }
