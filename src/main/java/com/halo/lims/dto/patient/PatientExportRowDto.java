package com.halo.lims.dto.patient;

import java.math.BigDecimal;

public class PatientExportRowDto {
    private Integer id;
    private String mrn;
    private String firstName;
    private String lastName;
    private String gender;
    private String dateOfBirth;
    private String contactPhone;
    private String contactEmail;
    private String testsDone;
    private String invoiceNumbers;
    private String billStatuses;
    private BigDecimal totalBilled;
    private BigDecimal totalPaid;
    private BigDecimal totalDue;
    private String lastPaymentMethod;
    private String lastPaymentDate;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getMrn() {
        return mrn;
    }

    public void setMrn(String mrn) {
        this.mrn = mrn;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getGender() {
        return gender;
    }

    public void setGender(String gender) {
        this.gender = gender;
    }

    public String getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(String dateOfBirth) {
        this.dateOfBirth = dateOfBirth;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public void setContactPhone(String contactPhone) {
        this.contactPhone = contactPhone;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail;
    }

    public String getTestsDone() {
        return testsDone;
    }

    public void setTestsDone(String testsDone) {
        this.testsDone = testsDone;
    }

    public String getInvoiceNumbers() {
        return invoiceNumbers;
    }

    public void setInvoiceNumbers(String invoiceNumbers) {
        this.invoiceNumbers = invoiceNumbers;
    }

    public String getBillStatuses() {
        return billStatuses;
    }

    public void setBillStatuses(String billStatuses) {
        this.billStatuses = billStatuses;
    }

    public BigDecimal getTotalBilled() {
        return totalBilled;
    }

    public void setTotalBilled(BigDecimal totalBilled) {
        this.totalBilled = totalBilled;
    }

    public BigDecimal getTotalPaid() {
        return totalPaid;
    }

    public void setTotalPaid(BigDecimal totalPaid) {
        this.totalPaid = totalPaid;
    }

    public BigDecimal getTotalDue() {
        return totalDue;
    }

    public void setTotalDue(BigDecimal totalDue) {
        this.totalDue = totalDue;
    }

    public String getLastPaymentMethod() {
        return lastPaymentMethod;
    }

    public void setLastPaymentMethod(String lastPaymentMethod) {
        this.lastPaymentMethod = lastPaymentMethod;
    }

    public String getLastPaymentDate() {
        return lastPaymentDate;
    }

    public void setLastPaymentDate(String lastPaymentDate) {
        this.lastPaymentDate = lastPaymentDate;
    }
}
