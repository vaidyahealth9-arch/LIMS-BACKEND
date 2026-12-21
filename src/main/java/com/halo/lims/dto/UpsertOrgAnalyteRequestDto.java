package com.halo.lims.dto;

public class UpsertOrgAnalyteRequestDto {
    private Integer analyteId;
    private String name;
    private String code;
    private String bioReference;
    private Integer unitId;
    private String method;
    private String resultType;
    private Integer decimalPlaces;

    public UpsertOrgAnalyteRequestDto() {}

    // Getters and Setters
    public Integer getAnalyteId() { return analyteId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public void setAnalyteId(Integer analyteId) { this.analyteId = analyteId; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getBioReference() { return bioReference; }
    public void setBioReference(String bioReference) { this.bioReference = bioReference; }

    public Integer getUnitId() { return unitId; }
    public void setUnitId(Integer unitId) { this.unitId = unitId; }

    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }

    public String getResultType() { return resultType; }
    public void setResultType(String resultType) { this.resultType = resultType; }

    public Integer getDecimalPlaces() { return decimalPlaces; }
    public void setDecimalPlaces(Integer decimalPlaces) { this.decimalPlaces = decimalPlaces; }
}
