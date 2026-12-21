package com.halo.lims.dto;

public class AnalyteResponseDto {
    private Long id;
    private String name;
    private String code;
    private String associatedTest;
    private String bioReference;
    private Integer unitId;
    private String unitName;
    private String method;
    private String resultType;
    private Integer decimalPlaces;
    private boolean isOrgSpecific;

    public AnalyteResponseDto() {}

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getAssociatedTest() { return associatedTest; }
    public void setAssociatedTest(String associatedTest) { this.associatedTest = associatedTest; }

    public String getBioReference() { return bioReference; }
    public void setBioReference(String bioReference) { this.bioReference = bioReference; }

    public Integer getUnitId() { return unitId; }
    public void setUnitId(Integer unitId) { this.unitId = unitId; }

    public String getUnitName() { return unitName; }
    public void setUnitName(String unitName) { this.unitName = unitName; }

    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }

    public String getResultType() { return resultType; }
    public void setResultType(String resultType) { this.resultType = resultType; }

    public Integer getDecimalPlaces() { return decimalPlaces; }
    public void setDecimalPlaces(Integer decimalPlaces) { this.decimalPlaces = decimalPlaces; }

    public boolean isOrgSpecific() { return isOrgSpecific; }
    public void setOrgSpecific(boolean isOrgSpecific) { this.isOrgSpecific = isOrgSpecific; }
}
