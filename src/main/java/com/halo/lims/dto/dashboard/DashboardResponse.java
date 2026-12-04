package com.halo.lims.dto.dashboard;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class DashboardResponse {
    private long newPatientsToday;
    private long totalPatients;
    private BigDecimal revenueToday = BigDecimal.ZERO;
    private BigDecimal collectedToday = BigDecimal.ZERO;
    private long pendingServiceRequests;
    private long urgentPendingCount;
    private long completedToday;
    private List<Map<String, Object>> weeklyRevenue = Collections.emptyList();
    private double averageTat;

    // Period financial metrics
    private BigDecimal totalBilled = BigDecimal.ZERO;
    private BigDecimal totalCollected = BigDecimal.ZERO;
    private BigDecimal pendingDues = BigDecimal.ZERO;
    private double collectionEfficiencyPct;
    private long invoicesCount;
    private long pendingInvoicesCount;

    // Operational queues & breakdowns
    private List<Map<String, Object>> recentWorklist = Collections.emptyList();
    private List<Map<String, Object>> topReferrers = Collections.emptyList();
    private List<Map<String, Object>> topTests = Collections.emptyList();

    public DashboardResponse() {}

    public long getNewPatientsToday() { return newPatientsToday; }
    public void setNewPatientsToday(long newPatientsToday) { this.newPatientsToday = newPatientsToday; }

    public long getTotalPatients() { return totalPatients; }
    public void setTotalPatients(long totalPatients) { this.totalPatients = totalPatients; }

    public BigDecimal getRevenueToday() { return revenueToday; }
    public void setRevenueToday(BigDecimal revenueToday) { this.revenueToday = revenueToday; }

    public BigDecimal getCollectedToday() { return collectedToday; }
    public void setCollectedToday(BigDecimal collectedToday) { this.collectedToday = collectedToday; }

    public long getPendingServiceRequests() { return pendingServiceRequests; }
    public void setPendingServiceRequests(long pendingServiceRequests) { this.pendingServiceRequests = pendingServiceRequests; }

    public long getUrgentPendingCount() { return urgentPendingCount; }
    public void setUrgentPendingCount(long urgentPendingCount) { this.urgentPendingCount = urgentPendingCount; }

    public long getCompletedToday() { return completedToday; }
    public void setCompletedToday(long completedToday) { this.completedToday = completedToday; }

    public List<Map<String, Object>> getWeeklyRevenue() { return weeklyRevenue; }
    public void setWeeklyRevenue(List<Map<String, Object>> weeklyRevenue) { this.weeklyRevenue = weeklyRevenue; }

    public double getAverageTat() { return averageTat; }
    public void setAverageTat(double averageTat) { this.averageTat = averageTat; }

    public BigDecimal getTotalBilled() { return totalBilled; }
    public void setTotalBilled(BigDecimal totalBilled) { this.totalBilled = totalBilled; }

    public BigDecimal getTotalCollected() { return totalCollected; }
    public void setTotalCollected(BigDecimal totalCollected) { this.totalCollected = totalCollected; }

    public BigDecimal getPendingDues() { return pendingDues; }
    public void setPendingDues(BigDecimal pendingDues) { this.pendingDues = pendingDues; }

    public double getCollectionEfficiencyPct() { return collectionEfficiencyPct; }
    public void setCollectionEfficiencyPct(double collectionEfficiencyPct) { this.collectionEfficiencyPct = collectionEfficiencyPct; }

    public long getInvoicesCount() { return invoicesCount; }
    public void setInvoicesCount(long invoicesCount) { this.invoicesCount = invoicesCount; }

    public long getPendingInvoicesCount() { return pendingInvoicesCount; }
    public void setPendingInvoicesCount(long pendingInvoicesCount) { this.pendingInvoicesCount = pendingInvoicesCount; }

    public List<Map<String, Object>> getRecentWorklist() { return recentWorklist; }
    public void setRecentWorklist(List<Map<String, Object>> recentWorklist) { this.recentWorklist = recentWorklist; }

    public List<Map<String, Object>> getTopReferrers() { return topReferrers; }
    public void setTopReferrers(List<Map<String, Object>> topReferrers) { this.topReferrers = topReferrers; }

    public List<Map<String, Object>> getTopTests() { return topTests; }
    public void setTopTests(List<Map<String, Object>> topTests) { this.topTests = topTests; }
}
