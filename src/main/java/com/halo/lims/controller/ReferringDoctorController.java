package com.halo.lims.controller;

import com.halo.lims.model.Organization;
import com.halo.lims.model.ReferringDoctor;
import com.halo.lims.repository.EncounterRepository;
import com.halo.lims.repository.OrganizationRepository;
import com.halo.lims.repository.ReferringDoctorRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/referring-doctors")
public class ReferringDoctorController {

    private final ReferringDoctorRepository doctorRepository;
    private final OrganizationRepository organizationRepository;
    private final EncounterRepository encounterRepository;

    public ReferringDoctorController(ReferringDoctorRepository doctorRepository,
                                     OrganizationRepository organizationRepository,
                                     EncounterRepository encounterRepository) {
        this.doctorRepository = doctorRepository;
        this.organizationRepository = organizationRepository;
        this.encounterRepository = encounterRepository;
    }

    @GetMapping
    public ResponseEntity<List<ReferringDoctor>> getDoctors(@RequestParam Integer organizationId) {
        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + organizationId));
        return ResponseEntity.ok(doctorRepository.findByOrganization(org));
    }

    @PostMapping
    public ResponseEntity<ReferringDoctor> createDoctor(@RequestParam Integer organizationId,
                                                        @RequestBody Map<String, Object> body) {
        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + organizationId));

        String doctorName = body.get("doctorName") != null ? body.get("doctorName").toString().trim() : "";
        if (doctorName.isEmpty()) {
            throw new IllegalArgumentException("Doctor name is required");
        }

        var existing = doctorRepository.findFirstByOrganizationAndDoctorNameIgnoreCase(org, doctorName);
        if (existing.isPresent()) {
            ReferringDoctor doc = existing.get();
            if (Boolean.FALSE.equals(doc.getIsActive())) {
                doc.setIsActive(true);
                doc = doctorRepository.save(doc);
            }
            return ResponseEntity.ok(doc);
        }

        ReferringDoctor doc = ReferringDoctor.builder()
                .organization(org)
                .doctorName(doctorName)
                .clinicName((String) body.get("clinicName"))
                .contactPhone((String) body.get("contactPhone"))
                .contactEmail((String) body.get("contactEmail"))
                .mciRegNo((String) body.get("mciRegNo"))
                .commissionPercent(body.get("commissionPercent") != null 
                        ? new BigDecimal(body.get("commissionPercent").toString()) 
                        : BigDecimal.ZERO)
                .isActive(body.get("isActive") != null ? (Boolean) body.get("isActive") : true)
                .build();

        return new ResponseEntity<>(doctorRepository.save(doc), HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ReferringDoctor> updateDoctor(@PathVariable Long id,
                                                        @RequestBody Map<String, Object> body) {
        ReferringDoctor doc = doctorRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Doctor not found: " + id));

        if (body.containsKey("doctorName")) doc.setDoctorName((String) body.get("doctorName"));
        if (body.containsKey("clinicName")) doc.setClinicName((String) body.get("clinicName"));
        if (body.containsKey("contactPhone")) doc.setContactPhone((String) body.get("contactPhone"));
        if (body.containsKey("contactEmail")) doc.setContactEmail((String) body.get("contactEmail"));
        if (body.containsKey("mciRegNo")) doc.setMciRegNo((String) body.get("mciRegNo"));
        if (body.containsKey("commissionPercent") && body.get("commissionPercent") != null) {
            doc.setCommissionPercent(new BigDecimal(body.get("commissionPercent").toString()));
        }
        if (body.containsKey("isActive") && body.get("isActive") != null) {
            doc.setIsActive((Boolean) body.get("isActive"));
        }

        return ResponseEntity.ok(doctorRepository.save(doc));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> deleteDoctor(@PathVariable Long id) {
        encounterRepository.clearReferringDoctorByDoctorId(id);
        doctorRepository.deleteById(id);
        return ResponseEntity.noContent().build();
    }
}
