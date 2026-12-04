package com.halo.lims.service;

import com.halo.lims.dto.patient.PatientExportRowDto;
import com.halo.lims.model.Patient;
import com.halo.lims.repository.PatientRepository;
import com.halo.lims.util.DateRangeUtils;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class PatientDataService {

    private final ExcelService excelService;
    private final PatientRepository patientRepository;

    public PatientDataService(ExcelService excelService, PatientRepository patientRepository) {
        this.excelService = excelService;
        this.patientRepository = patientRepository;
    }

    @Transactional(readOnly = true)
    public Page<PatientExportRowDto> previewPatients(
            Integer organizationId,
            LocalDate startDate,
            LocalDate endDate,
            String gender,
            String search,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Specification<Patient> spec = buildPatientSpecification(organizationId, startDate, endDate, gender, search);
        Page<Patient> patientPage = patientRepository.findAll(
                spec,
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"))
        );

        List<PatientExportRowDto> rows = excelService.buildPatientExportRows(patientPage.getContent());
        return new PageImpl<>(rows, patientPage.getPageable(), patientPage.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ByteArrayInputStream exportPatients(
            Integer organizationId,
            LocalDate startDate,
            LocalDate endDate,
            String gender,
            String search
    ) throws IOException {
        Specification<Patient> spec = buildPatientSpecification(organizationId, startDate, endDate, gender, search);
        List<Patient> patients = patientRepository.findAll(spec, Sort.by(Sort.Direction.DESC, "createdAt"));
        return excelService.exportPatients(patients);
    }

    private Specification<Patient> buildPatientSpecification(
            Integer organizationId,
            LocalDate startDate,
            LocalDate endDate,
            String gender,
            String search
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organization").get("id"), organizationId));

            OffsetDateTime startDateTime = DateRangeUtils.toStartOfDayUtc(startDate);
            if (startDateTime != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), startDateTime));
            }

            OffsetDateTime endDateTime = DateRangeUtils.toEndOfDayUtc(endDate);
            if (endDateTime != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), endDateTime));
            }

            if (gender != null && !gender.isBlank() && !"all".equalsIgnoreCase(gender)) {
                predicates.add(cb.equal(cb.lower(root.get("gender")), gender.toLowerCase()));
            }

            if (search != null && !search.isBlank()) {
                String likePattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("firstName")), likePattern),
                        cb.like(cb.lower(root.get("lastName")), likePattern),
                        cb.like(cb.lower(root.get("contactPhone")), likePattern),
                        cb.like(cb.lower(root.get("localMrnValue")), likePattern),
                        cb.like(cb.lower(root.get("abhaId")), likePattern)
                ));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
