package com.halo.lims.model.compositeKeys;

import java.io.Serializable;
import java.util.Objects;

/**
 * Composite primary key for {@link com.halo.lims.model.OrganizationTestAnalyteMapping}.
 */
public class OrganizationTestAnalyteMappingId implements Serializable {
    private Integer organization;
    private Integer test;
    private Integer testAnalyte;

    public OrganizationTestAnalyteMappingId() {}

    public OrganizationTestAnalyteMappingId(Integer organization, Integer test, Integer testAnalyte) {
        this.organization = organization;
        this.test = test;
        this.testAnalyte = testAnalyte;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        OrganizationTestAnalyteMappingId that = (OrganizationTestAnalyteMappingId) o;
        return Objects.equals(organization, that.organization)
                && Objects.equals(test, that.test)
                && Objects.equals(testAnalyte, that.testAnalyte);
    }

    @Override
    public int hashCode() {
        return Objects.hash(organization, test, testAnalyte);
    }
}
