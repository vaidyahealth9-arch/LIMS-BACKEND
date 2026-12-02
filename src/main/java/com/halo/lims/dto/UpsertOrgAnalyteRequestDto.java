package com.halo.lims.dto;

public class UpsertOrgAnalyteRequestDto {
    private Integer analyteId;
    private String name;
    private String code;
    private String bioReference;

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
}
