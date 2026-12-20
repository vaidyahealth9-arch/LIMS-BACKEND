package com.halo.lims.service;

import com.halo.lims.dto.integration.LabPublicInfoDto;
import com.halo.lims.dto.integration.WalkInCheckInRequest;
import com.halo.lims.dto.integration.WalkInQueueEntryDto;
import com.halo.lims.dto.patient.PatientRegistrationRequest;
import com.halo.lims.dto.patient.PatientRegistrationResponse;
import com.halo.lims.model.Organization;
import com.halo.lims.model.Patient;
import com.halo.lims.model.WalkInQueueEntry;
import com.halo.lims.repository.OrganizationRepository;
import com.halo.lims.repository.WalkInQueueEntryRepository;
import com.halo.lims.security.SecurityService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Service
public class WalkInQueueService {

    private static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");

    private final WalkInQueueEntryRepository walkInQueueEntryRepository;
    private final OrganizationRepository organizationRepository;
    private final PatientService patientService;
    private final SecurityService securityService;

    public WalkInQueueService(
            WalkInQueueEntryRepository walkInQueueEntryRepository,
            OrganizationRepository organizationRepository,
            PatientService patientService,
            SecurityService securityService
    ) {
        this.walkInQueueEntryRepository = walkInQueueEntryRepository;
        this.organizationRepository = organizationRepository;
        this.patientService = patientService;
        this.securityService = securityService;
    }

    @Transactional(readOnly = true)
    public LabPublicInfoDto getLabPublicInfo(Integer organizationId) {
        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Lab organization not found"));
        return new LabPublicInfoDto(
                org.getId(),
                org.getOrganizationName(),
                org.getOrgType(),
                org.getCity(),
                org.getState(),
                org.getContactPhone()
        );
    }

    @Transactional
    public WalkInQueueEntryDto createCheckIn(WalkInCheckInRequest request) {
        Organization org = organizationRepository.findById(request.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Lab organization not found"));

        String normalizedPhone = Patient.normalizePhone(request.getMobile());
        if (normalizedPhone == null || normalizedPhone.length() < 10) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid 10-digit mobile number is required");
        }
        String tenDigitPhone = normalizedPhone.length() > 10
                ? normalizedPhone.substring(normalizedPhone.length() - 10)
                : normalizedPhone;

        LocalDate today = LocalDate.now(IST_ZONE);
        long existingCount = walkInQueueEntryRepository.countByOrganizationIdAndQueueDate(org.getId(), today);
        String tokenNumber = String.format("W-%03d", existingCount + 1);

        WalkInQueueEntry entry = new WalkInQueueEntry();
        entry.setOrganization(org);
        entry.setTokenNumber(tokenNumber);
        entry.setQueueDate(today);
        entry.setFirstName(request.getFirstName().trim());
        entry.setLastName(request.getLastName() != null ? request.getLastName().trim() : null);
        entry.setGender(request.getGender().trim().toLowerCase());
        entry.setDateOfBirth(request.getDateOfBirth());
        entry.setAgeYears(request.getAgeYears());
        entry.setContactPhone(tenDigitPhone);
        entry.setRelationship(request.getRelationship());
        entry.setPhrPatientId(request.getPhrPatientId());
        entry.setStatus("WAITING");

        WalkInQueueEntry saved = walkInQueueEntryRepository.save(entry);
        return toDto(saved);
    }

    @Transactional
    public List<WalkInQueueEntryDto> getTodayWaitingQueue(Integer organizationId) {
        Integer orgId = organizationId != null ? organizationId : securityService.getCurrentOrganizationId();
        if (orgId == null || !securityService.isUserInOrganization(orgId)) {
            throw new AccessDeniedException("User is not authorized to access this organization's queue");
        }

        LocalDate today = LocalDate.now(IST_ZONE);
        walkInQueueEntryRepository.expireStaleEntriesBefore(today);

        return walkInQueueEntryRepository
                .findByOrganizationIdAndQueueDateAndStatusInOrderByCreatedAtAsc(
                        orgId,
                        today,
                        List.of("WAITING", "IN_PROGRESS")
                )
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public AdmitResult admitEntry(Integer entryId) {
        WalkInQueueEntry entry = walkInQueueEntryRepository.findById(entryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Queue entry not found"));

        Integer orgId = entry.getOrganization().getId();
        if (!securityService.isUserInOrganization(orgId)) {
            throw new AccessDeniedException("User is not authorized to admit this queue entry");
        }

        if ("IN_PROGRESS".equals(entry.getStatus()) && entry.getAdmittedPatientId() != null) {
            PatientRegistrationResponse existingPatient = patientService.getPatientById(entry.getAdmittedPatientId());
            return new AdmitResult(toDto(entry), existingPatient);
        }

        if (!"WAITING".equals(entry.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Queue entry is already " + entry.getStatus());
        }

        LocalDate dob = entry.getDateOfBirth();
        if (dob == null) {
            int years = entry.getAgeYears() != null && entry.getAgeYears() >= 0 && entry.getAgeYears() <= 120
                    ? entry.getAgeYears()
                    : 30;
            dob = LocalDate.now(IST_ZONE).minusYears(years);
        }

        PatientRegistrationRequest regRequest = new PatientRegistrationRequest();
        regRequest.setOrganizationId(orgId);
        regRequest.setFirstName(entry.getFirstName());
        regRequest.setLastName(entry.getLastName());
        regRequest.setGender(entry.getGender());
        regRequest.setDateOfBirth(dob);
        regRequest.setContactPhone(entry.getContactPhone());
        regRequest.setRelationship(entry.getRelationship());
        regRequest.setIsDependent(entry.getRelationship() != null && !"self".equalsIgnoreCase(entry.getRelationship()));

        PatientRegistrationResponse patient = patientService.registerPatient(regRequest);

        entry.setStatus("IN_PROGRESS");
        entry.setAdmittedPatientId(patient.getId());
        WalkInQueueEntry saved = walkInQueueEntryRepository.save(entry);

        return new AdmitResult(toDto(saved), patient);
    }

    @Transactional
    public WalkInQueueEntryDto completeEntry(Integer entryId) {
        WalkInQueueEntry entry = walkInQueueEntryRepository.findById(entryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Queue entry not found"));

        Integer orgId = entry.getOrganization().getId();
        if (!securityService.isUserInOrganization(orgId)) {
            throw new AccessDeniedException("User is not authorized to complete this queue entry");
        }

        if ("ADMITTED".equals(entry.getStatus())) {
            return toDto(entry);
        }

        if (!"WAITING".equals(entry.getStatus()) && !"IN_PROGRESS".equals(entry.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Queue entry is already " + entry.getStatus());
        }

        entry.setStatus("ADMITTED");
        return toDto(walkInQueueEntryRepository.save(entry));
    }

    @Transactional
    public WalkInQueueEntryDto dismissEntry(Integer entryId) {
        WalkInQueueEntry entry = walkInQueueEntryRepository.findById(entryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Queue entry not found"));

        Integer orgId = entry.getOrganization().getId();
        if (!securityService.isUserInOrganization(orgId)) {
            throw new AccessDeniedException("User is not authorized to dismiss this queue entry");
        }

        if (!"WAITING".equals(entry.getStatus()) && !"IN_PROGRESS".equals(entry.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Queue entry is already " + entry.getStatus());
        }

        entry.setStatus("DISMISSED");
        return toDto(walkInQueueEntryRepository.save(entry));
    }

    private WalkInQueueEntryDto toDto(WalkInQueueEntry e) {
        return new WalkInQueueEntryDto(
                e.getId(),
                e.getOrganization().getId(),
                e.getOrganization().getOrganizationName(),
                e.getTokenNumber(),
                e.getQueueDate(),
                e.getFirstName(),
                e.getLastName(),
                e.getGender(),
                e.getDateOfBirth(),
                e.getAgeYears(),
                e.getContactPhone(),
                e.getRelationship(),
                e.getPhrPatientId(),
                e.getStatus(),
                e.getAdmittedPatientId(),
                e.getCreatedAt()
        );
    }

    public record AdmitResult(WalkInQueueEntryDto queueEntry, PatientRegistrationResponse patient) {}
}
