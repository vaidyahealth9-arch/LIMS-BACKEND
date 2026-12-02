package com.halo.lims.dto.billing;

import java.math.BigDecimal;
import java.util.List;

public class BillableTest {
    private Integer testId;
    private String testName;
    private BigDecimal price;
    private String sourceType;
    private Long packageId;
    private List<String> includedTests;

    public BillableTest(Integer testId, String testName, BigDecimal price) {
        this(testId, testName, price, "TEST", null, null);
    }

    public BillableTest(
            Integer testId,
            String testName,
            BigDecimal price,
            String sourceType,
            Long packageId,
            List<String> includedTests) {
        this.testId = testId;
        this.testName = testName;
        this.price = price;
        this.sourceType = sourceType;
        this.packageId = packageId;
        this.includedTests = includedTests;
    }

    public Integer getTestId() {
        return testId;
    }

    public void setTestId(Integer testId) {
        this.testId = testId;
    }

    public String getTestName() {
        return testName;
    }

    public void setTestName(String testName) {
        this.testName = testName;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public String getSourceType() {
        return sourceType;
    }

    public void setSourceType(String sourceType) {
        this.sourceType = sourceType;
    }

    public Long getPackageId() {
        return packageId;
    }

    public void setPackageId(Long packageId) {
        this.packageId = packageId;
    }

    public List<String> getIncludedTests() {
        return includedTests;
    }

    public void setIncludedTests(List<String> includedTests) {
        this.includedTests = includedTests;
    }
}
