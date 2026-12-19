package com.halo.lims.service;

import com.halo.lims.dto.SubscriptionPaymentDTO;
import com.halo.lims.dto.platform.*;
import com.halo.lims.dto.user.UserResponse;
import com.halo.lims.model.*;
import com.halo.lims.repository.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class PlatformAdminService {

    private static final Set<String> ALLOWED_MANUAL_STATUSES = Set.of("ACTIVE", "TRIAL");
    private static final Set<String> ALLOWED_ORG_USER_ROLES = Set.of(
            "ADMIN", "RECEPTIONIST", "TECHNICIAN", "DOCTOR", "PATHOLOGIST"
    );

    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final PractitionerRepository practitionerRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final SubscriptionPlanRepository subscriptionPlanRepository;
    private final SubscriptionPaymentRepository subscriptionPaymentRepository;
    private final SubscriptionService subscriptionService;
    private final TestRepository testRepository;
    private final OrganizationTestRepository organizationTestRepository;
    private final IdentifierGenerationService identifierGenerationService;
    private final PasswordEncoder passwordEncoder;

    public PlatformAdminService(
            OrganizationRepository organizationRepository,
            UserRepository userRepository,
            PractitionerRepository practitionerRepository,
            SubscriptionRepository subscriptionRepository,
            SubscriptionPlanRepository subscriptionPlanRepository,
            SubscriptionPaymentRepository subscriptionPaymentRepository,
            SubscriptionService subscriptionService,
            TestRepository testRepository,
            OrganizationTestRepository organizationTestRepository,
            IdentifierGenerationService identifierGenerationService,
            PasswordEncoder passwordEncoder) {
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.practitionerRepository = practitionerRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.subscriptionPlanRepository = subscriptionPlanRepository;
        this.subscriptionPaymentRepository = subscriptionPaymentRepository;
        this.subscriptionService = subscriptionService;
        this.testRepository = testRepository;
        this.organizationTestRepository = organizationTestRepository;
        this.identifierGenerationService = identifierGenerationService;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<PlatformOrganizationSummaryDTO> listParentOrganizations(String search, String statusFilter) {
        List<Organization> allOrgs = organizationRepository.findAll();

        Map<Integer, Long> branchCounts = allOrgs.stream()
                .filter(o -> o.getParentOrganization() != null)
                .collect(Collectors.groupingBy(o -> o.getParentOrganization().getId(), Collectors.counting()));

        List<PlatformOrganizationSummaryDTO> summaries = allOrgs.stream()
                .filter(o -> o.getParentOrganization() == null)
                .filter(o -> !"platform".equalsIgnoreCase(o.getOrgType()))
                .sorted(Comparator.comparing(Organization::getId).reversed())
                .map(org -> toSummaryDTO(org, branchCounts.getOrDefault(org.getId(), 0L)))
                .collect(Collectors.toList());

        return summaries.stream()
                .filter(dto -> matchesSearch(dto, search))
                .filter(dto -> matchesStatus(dto, statusFilter))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<PlatformOrganizationSummaryDTO> listSatelliteBranches(Integer parentOrgId) {
        Organization parent = organizationRepository.findById(parentOrgId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + parentOrgId));
        return organizationRepository.findByParentOrganization(parent).stream()
                .map(branch -> toSummaryDTO(branch, 0L))
                .collect(Collectors.toList());
    }

    @Transactional
    public OnboardOrganizationResponse onboardOrganization(OnboardOrganizationRequest request) {
        String labCode = request.getLocalIdentifierValue().trim();
        if (organizationRepository.findByLocalIdentifierValue(labCode).isPresent()) {
            throw new IllegalArgumentException("Organization with lab code '" + labCode + "' already exists.");
        }

        String adminUsername = request.getAdminUsername().trim();
        if (userRepository.existsByUsernameIgnoreCase(adminUsername)) {
            throw new IllegalArgumentException("Username '" + adminUsername + "' already exists.");
        }

        Organization organization = Organization.builder()
                .organizationName(request.getOrganizationName().trim())
                .orgType(request.getOrgType().trim())
                .localIdentifierSystem("http://com.lims/organization-id")
                .localIdentifierValue(labCode)
                .contactPhone(trimToNull(request.getContactPhone()))
                .contactEmail(trimToNull(request.getContactEmail()))
                .addressLine1(trimToNull(request.getAddressLine1()))
                .addressLine2(trimToNull(request.getAddressLine2()))
                .city(trimToNull(request.getCity()))
                .state(trimToNull(request.getState()))
                .postalCode(trimToNull(request.getPostalCode()))
                .country(request.getCountry() != null && !request.getCountry().isBlank() ? request.getCountry().trim() : "IND")
                .abdmFacilityId(trimToNull(request.getAbdmFacilityId()))
                .gstin(trimToNull(request.getGstin()))
                .isCollectionCentre(false)
                .isActive(true)
                .build();
        Organization savedOrg = organizationRepository.save(organization);
        identifierGenerationService.initializeCountersForOrganization(savedOrg.getId());

        Practitioner practitioner = Practitioner.builder()
                .firstName(request.getAdminFirstName().trim())
                .lastName(trimToNull(request.getAdminLastName()))
                .contactPhone(trimToNull(request.getAdminPhone()))
                .contactEmail(trimToNull(request.getAdminEmail()))
                .localIdentifierSystem("http://com.lims/practitioner-id")
                .localIdentifierValue("PRAC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .build();
        Practitioner savedPractitioner = practitionerRepository.save(practitioner);

        User adminUser = User.builder()
                .username(adminUsername)
                .password(passwordEncoder.encode(request.getAdminPassword()))
                .roles(new LinkedHashSet<>(Set.of("ADMIN")))
                .practitioner(savedPractitioner)
                .organization(savedOrg)
                .isActive(true)
                .build();
        userRepository.save(adminUser);

        // Auto-enable global master tests for the newly onboarded lab (at default price or 0)
        List<OrganizationTest> defaultOrgTests = testRepository.findAll().stream()
                .filter(t -> t.getOrganization() == null)
                .map(t -> OrganizationTest.builder()
                        .organization(savedOrg)
                        .test(t)
                        .isEnabled(true)
                        .price(t.getDefaultPrice() != null ? t.getDefaultPrice() : BigDecimal.ZERO)
                        .build())
                .collect(Collectors.toList());
        if (!defaultOrgTests.isEmpty()) {
            organizationTestRepository.saveAll(defaultOrgTests);
        }

        if (Boolean.TRUE.equals(request.getAssignSubscription())) {
            if (request.getPlanId() == null || request.getStartDate() == null || request.getEndDate() == null) {
                throw new IllegalArgumentException("Plan, start date, and end date are required when assigning an initial subscription.");
            }
            ManualSubscriptionRequest subReq = new ManualSubscriptionRequest();
            subReq.setPlanId(request.getPlanId());
            subReq.setStatus(request.getSubscriptionStatus() != null ? request.getSubscriptionStatus() : "ACTIVE");
            subReq.setStartDate(request.getStartDate());
            subReq.setEndDate(request.getEndDate());
            subReq.setPaymentMethod(request.getPaymentMethod() != null ? request.getPaymentMethod() : "COMPLIMENTARY");
            subReq.setAmountPaid(request.getAmountPaid());
            subReq.setReferenceNumber(request.getReferenceNumber());
            subReq.setNotes(request.getNotes() != null ? request.getNotes() : "Initial onboarding subscription");
            assignOrExtendManualSubscription(savedOrg.getId(), subReq);
        }

        return OnboardOrganizationResponse.builder()
                .organization(toSummaryDTO(savedOrg, 0L))
                .message("Organization and admin account onboarded successfully.")
                .build();
    }

    @Transactional
    public PlatformOrganizationSummaryDTO updateOrganization(Integer organizationId, OrganizationUpdateRequest request) {
        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + organizationId));

        org.setOrganizationName(request.getOrganizationName().trim());
        org.setOrgType(request.getOrgType().trim());
        org.setContactPhone(trimToNull(request.getContactPhone()));
        org.setContactEmail(trimToNull(request.getContactEmail()));
        org.setAddressLine1(trimToNull(request.getAddressLine1()));
        org.setAddressLine2(trimToNull(request.getAddressLine2()));
        org.setCity(trimToNull(request.getCity()));
        org.setState(trimToNull(request.getState()));
        org.setPostalCode(trimToNull(request.getPostalCode()));
        if (request.getCountry() != null && !request.getCountry().isBlank()) {
            org.setCountry(request.getCountry().trim());
        }
        org.setAbdmFacilityId(trimToNull(request.getAbdmFacilityId()));
        org.setGstin(trimToNull(request.getGstin()));

        Organization saved = organizationRepository.save(org);
        long branchCount = organizationRepository.findByParentOrganization(saved).size();
        return toSummaryDTO(saved, branchCount);
    }

    @Transactional
    public PlatformOrganizationSummaryDTO updateOrganizationActiveStatus(Integer organizationId, boolean active) {
        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + organizationId));
        org.setIsActive(active);
        Organization saved = organizationRepository.save(org);
        long branchCount = organizationRepository.findByParentOrganization(saved).size();
        return toSummaryDTO(saved, branchCount);
    }

    @Transactional
    public void resetAdminPassword(Integer organizationId, ResetAdminPasswordRequest request) {
        User targetUser;
        if (request.getUserId() != null) {
            targetUser = userRepository.findById(request.getUserId())
                    .orElseThrow(() -> new IllegalArgumentException("User not found: " + request.getUserId()));
            if (!isUserInOrgOrBranch(targetUser, organizationId)) {
                throw new IllegalArgumentException("User does not belong to organization " + organizationId);
            }
        } else {
            targetUser = findPrimaryAdminUser(organizationId)
                    .orElseThrow(() -> new IllegalArgumentException("No ADMIN user found for organization " + organizationId));
        }
        targetUser.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(targetUser);
    }

    @Transactional
    public PlatformOrganizationSummaryDTO assignOrExtendManualSubscription(Integer organizationId, ManualSubscriptionRequest request) {
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new IllegalArgumentException("End / validity date cannot be before start date.");
        }

        String normalizedStatus = request.getStatus().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_MANUAL_STATUSES.contains(normalizedStatus)) {
            throw new IllegalArgumentException("Manual subscription status must be ACTIVE or TRIAL.");
        }

        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + organizationId));

        SubscriptionPlan plan = subscriptionPlanRepository.findById(request.getPlanId())
                .orElseThrow(() -> new IllegalArgumentException("Subscription plan not found: " + request.getPlanId()));

        OffsetDateTime cycleStart = toStartOfDayUtc(request.getStartDate());
        OffsetDateTime cycleEnd = toEndOfDayUtc(request.getEndDate());

        Subscription subscription = subscriptionRepository.findByOrganizationId(organizationId)
                .orElseGet(() -> Subscription.builder()
                        .organization(org)
                        .autoRenewal(false)
                        .renewalAttempts(0)
                        .build());

        subscription.setPlan(plan);
        subscription.setStatus(normalizedStatus);
        subscription.setCurrentCycleStart(cycleStart);
        subscription.setCurrentCycleEnd(cycleEnd);
        subscription.setTrialEndDate("TRIAL".equals(normalizedStatus) ? cycleEnd : null);
        subscription.setMonthlyAmount(plan.getPrice() != null ? plan.getPrice() : BigDecimal.ZERO);
        subscription.setDiscountedAmount(plan.getDiscountedPrice() != null ? plan.getDiscountedPrice() : BigDecimal.ZERO);
        subscription.setPaymentMethod(request.getPaymentMethod().trim().toUpperCase(Locale.ROOT));
        subscription.setAutoRenewal(false);
        subscription.setCancellationReason(null);
        subscription.setCancelledAt(null);

        Subscription savedSubscription = subscriptionRepository.save(subscription);

        BigDecimal amountPaid = request.getAmountPaid() != null ? request.getAmountPaid() : BigDecimal.ZERO;
        SubscriptionPayment payment = SubscriptionPayment.builder()
                .subscription(savedSubscription)
                .status("CAPTURED")
                .amount(amountPaid)
                .transactionFee(BigDecimal.ZERO)
                .netAmount(amountPaid)
                .currency("INR")
                .paymentDate(OffsetDateTime.now())
                .cycleStart(cycleStart)
                .cycleEnd(cycleEnd)
                .paymentMethod(request.getPaymentMethod().trim().toUpperCase(Locale.ROOT))
                .referenceNumber(trimToNull(request.getReferenceNumber()))
                .notes(trimToNull(request.getNotes()))
                .build();
        subscriptionPaymentRepository.save(payment);

        long branchCount = organizationRepository.findByParentOrganization(org).size();
        return toSummaryDTO(org, branchCount);
    }

    @Transactional(readOnly = true)
    public List<SubscriptionPaymentDTO> getOrganizationPayments(Integer organizationId) {
        return subscriptionRepository.findByOrganizationId(organizationId)
                .map(sub -> subscriptionService.getPaymentHistory(sub.getId()))
                .orElse(Collections.emptyList());
    }

    private Optional<User> findPrimaryAdminUser(Integer organizationId) {
        List<User> orgUsers = userRepository.findByOrganizationId(organizationId);
        return orgUsers.stream()
                .filter(u -> u.getRoles() != null && u.getRoles().stream().anyMatch(r -> "ADMIN".equalsIgnoreCase(r)))
                .findFirst()
                .or(() -> orgUsers.stream().findFirst());
    }

    private PlatformOrganizationSummaryDTO toSummaryDTO(Organization org, long branchCount) {
        Optional<User> adminUser = findPrimaryAdminUser(org.getId());
        Optional<Subscription> subscription = subscriptionRepository.findByOrganizationId(org.getId());

        PlatformOrganizationSummaryDTO.PlatformOrganizationSummaryDTOBuilder builder = PlatformOrganizationSummaryDTO.builder()
                .id(org.getId())
                .organizationName(org.getOrganizationName())
                .orgType(org.getOrgType())
                .localIdentifierValue(org.getLocalIdentifierValue())
                .contactPhone(org.getContactPhone())
                .contactEmail(org.getContactEmail())
                .addressLine1(org.getAddressLine1())
                .addressLine2(org.getAddressLine2())
                .city(org.getCity())
                .state(org.getState())
                .postalCode(org.getPostalCode())
                .country(org.getCountry())
                .gstin(org.getGstin())
                .abdmFacilityId(org.getAbdmFacilityId())
                .isActive(org.getIsActive() != null ? org.getIsActive() : Boolean.TRUE)
                .createdAt(org.getCreatedAt())
                .parentOrganizationId(org.getParentOrganization() != null ? org.getParentOrganization().getId() : null)
                .isCollectionCentre(Boolean.TRUE.equals(org.getIsCollectionCentre()))
                .branchCount(branchCount);

        adminUser.ifPresent(u -> builder
                .adminUserId(u.getId())
                .adminUsername(u.getUsername())
                .adminUserActive(u.getIsActive()));

        subscription.ifPresent(s -> builder
                .subscriptionId(s.getId())
                .planId(s.getPlan() != null ? s.getPlan().getId() : null)
                .planName(s.getPlan() != null ? s.getPlan().getPlanName() : null)
                .subscriptionStatus(resolveEffectiveStatus(s))
                .currentCycleStart(s.getCurrentCycleStart())
                .currentCycleEnd(s.getCurrentCycleEnd())
                .trialEndDate(s.getTrialEndDate())
                .discountedAmount(s.getDiscountedAmount())
                .paymentMethod(s.getPaymentMethod()));

        if (subscription.isEmpty()) {
            builder.subscriptionStatus("NONE");
        }

        return builder.build();
    }

    private String resolveEffectiveStatus(Subscription sub) {
        if ("ACTIVE".equals(sub.getStatus()) && sub.getCurrentCycleEnd() != null
                && OffsetDateTime.now().isAfter(sub.getCurrentCycleEnd())) {
            return "EXPIRED";
        }
        if ("TRIAL".equals(sub.getStatus()) && sub.getTrialEndDate() != null
                && OffsetDateTime.now().isAfter(sub.getTrialEndDate())) {
            return "EXPIRED";
        }
        return sub.getStatus();
    }

    private boolean matchesSearch(PlatformOrganizationSummaryDTO dto, String search) {
        if (search == null || search.isBlank()) {
            return true;
        }
        String q = search.trim().toLowerCase(Locale.ROOT);
        return containsIgnoreCase(dto.getOrganizationName(), q)
                || containsIgnoreCase(dto.getLocalIdentifierValue(), q)
                || containsIgnoreCase(dto.getCity(), q)
                || containsIgnoreCase(dto.getAdminUsername(), q)
                || containsIgnoreCase(dto.getContactPhone(), q);
    }

    private boolean matchesStatus(PlatformOrganizationSummaryDTO dto, String statusFilter) {
        if (statusFilter == null || statusFilter.isBlank() || "ALL".equalsIgnoreCase(statusFilter)) {
            return true;
        }
        if ("SUSPENDED".equalsIgnoreCase(statusFilter)) {
            return Boolean.FALSE.equals(dto.getIsActive());
        }
        return statusFilter.equalsIgnoreCase(dto.getSubscriptionStatus());
    }

    private boolean containsIgnoreCase(String value, String needle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }

    private String trimToNull(String val) {
        if (val == null) return null;
        String trimmed = val.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private OffsetDateTime toStartOfDayUtc(LocalDate date) {
        return date.atStartOfDay().atOffset(ZoneOffset.UTC);
    }

    private OffsetDateTime toEndOfDayUtc(LocalDate date) {
        return date.atTime(LocalTime.of(23, 59, 59)).atOffset(ZoneOffset.UTC);
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listPlatformUsers(Integer organizationId, String role, String search, Boolean active) {
        List<User> users = organizationId != null
                ? userRepository.findByOrganizationId(organizationId)
                : userRepository.findAll();

        String q = search != null && !search.isBlank() ? search.trim().toLowerCase(Locale.ROOT) : null;
        String roleFilter = role != null && !role.isBlank() && !"ALL".equalsIgnoreCase(role)
                ? role.trim().toUpperCase(Locale.ROOT) : null;

        return users.stream()
                .filter(u -> active == null || Objects.equals(u.getIsActive(), active))
                .filter(u -> roleFilter == null || (u.getRoles() != null && u.getRoles().stream()
                        .anyMatch(r -> roleFilter.equalsIgnoreCase(r))))
                .filter(u -> q == null
                        || containsIgnoreCase(u.getUsername(), q)
                        || (u.getOrganization() != null && containsIgnoreCase(u.getOrganization().getOrganizationName(), q))
                        || (u.getPractitioner() != null && (containsIgnoreCase(u.getPractitioner().getFirstName(), q)
                                || containsIgnoreCase(u.getPractitioner().getLastName(), q))))
                .sorted(Comparator.comparing(User::getId).reversed())
                .map(this::toUserResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public UserResponse toggleUserActiveStatus(Integer userId, boolean active) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        if (!active && user.getRoles() != null && user.getRoles().stream().anyMatch(r -> "SUPER_ADMIN".equalsIgnoreCase(r))) {
            throw new IllegalArgumentException("SUPER_ADMIN accounts cannot be deactivated.");
        }
        user.setIsActive(active);
        return toUserResponse(userRepository.save(user));
    }

    @Transactional(readOnly = true)
    public GroupedOrganizationUsersDTO getGroupedOrganizationUsers(Integer parentOrgId) {
        Organization parent = organizationRepository.findById(parentOrgId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + parentOrgId));

        List<UserResponse> parentUsers = userRepository.findByOrganizationId(parent.getId()).stream()
                .sorted(Comparator.comparing(User::getId))
                .map(this::toUserResponse)
                .collect(Collectors.toList());

        List<Organization> branches = organizationRepository.findByParentOrganization(parent);
        List<GroupedOrganizationUsersDTO.BranchUsersGroup> branchGroups = branches.stream()
                .sorted(Comparator.comparing(Organization::getId))
                .map(branch -> GroupedOrganizationUsersDTO.BranchUsersGroup.builder()
                        .branchId(branch.getId())
                        .branchName(branch.getOrganizationName())
                        .localIdentifierValue(branch.getLocalIdentifierValue())
                        .isCollectionCentre(Boolean.TRUE.equals(branch.getIsCollectionCentre()))
                        .isActive(branch.getIsActive() != null ? branch.getIsActive() : Boolean.TRUE)
                        .users(userRepository.findByOrganizationId(branch.getId()).stream()
                                .sorted(Comparator.comparing(User::getId))
                                .map(this::toUserResponse)
                                .collect(Collectors.toList()))
                        .build())
                .collect(Collectors.toList());

        return GroupedOrganizationUsersDTO.builder()
                .organizationId(parent.getId())
                .organizationName(parent.getOrganizationName())
                .localIdentifierValue(parent.getLocalIdentifierValue())
                .parentUsers(parentUsers)
                .branches(branchGroups)
                .build();
    }

    @Transactional
    public UserResponse createPlatformUser(Integer parentOrgId, CreatePlatformUserRequest request) {
        Organization parent = organizationRepository.findById(parentOrgId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + parentOrgId));

        Organization targetOrg = parent;
        if (request.getTargetOrganizationId() != null && !parentOrgId.equals(request.getTargetOrganizationId())) {
            targetOrg = organizationRepository.findById(request.getTargetOrganizationId())
                    .orElseThrow(() -> new IllegalArgumentException("Target branch not found: " + request.getTargetOrganizationId()));
            if (targetOrg.getParentOrganization() == null || !parentOrgId.equals(targetOrg.getParentOrganization().getId())) {
                throw new IllegalArgumentException("Target organization is not a satellite branch of organization " + parentOrgId);
            }
        }

        String normalizedUsername = request.getUsername().trim();
        if (userRepository.existsByUsernameIgnoreCase(normalizedUsername)) {
            throw new IllegalArgumentException("Username '" + normalizedUsername + "' already exists.");
        }

        Set<String> normalizedRoles = request.getRoles().stream()
                .filter(Objects::nonNull)
                .map(r -> r.trim().toUpperCase(Locale.ROOT))
                .filter(r -> !r.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (normalizedRoles.isEmpty() || !ALLOWED_ORG_USER_ROLES.containsAll(normalizedRoles)) {
            throw new IllegalArgumentException("Invalid role(s). Allowed: " + String.join(", ", ALLOWED_ORG_USER_ROLES));
        }

        Practitioner practitioner = Practitioner.builder()
                .firstName(request.getFirstName().trim())
                .lastName(trimToNull(request.getLastName()))
                .contactPhone(trimToNull(request.getPhone()))
                .contactEmail(trimToNull(request.getEmail()))
                .localIdentifierSystem("http://com.lims/practitioner-id")
                .localIdentifierValue("PRAC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .build();
        Practitioner savedPractitioner = practitionerRepository.save(practitioner);

        User user = User.builder()
                .username(normalizedUsername)
                .password(passwordEncoder.encode(request.getPassword()))
                .roles(normalizedRoles)
                .practitioner(savedPractitioner)
                .organization(targetOrg)
                .isActive(true)
                .build();

        return toUserResponse(userRepository.save(user));
    }

    @Transactional
    public PlatformOrganizationSummaryDTO createSatelliteBranch(Integer parentOrgId, CreateSatelliteBranchRequest request) {
        Organization parent = organizationRepository.findById(parentOrgId)
                .orElseThrow(() -> new IllegalArgumentException("Parent organization not found: " + parentOrgId));

        String branchCode = request.getLocalIdentifierValue().trim();
        if (organizationRepository.findByLocalIdentifierValue(branchCode).isPresent()) {
            throw new IllegalArgumentException("Organization with code '" + branchCode + "' already exists.");
        }

        Organization branch = Organization.builder()
                .organizationName(request.getOrganizationName().trim())
                .orgType(request.getOrgType().trim())
                .localIdentifierSystem("http://com.lims/organization-id")
                .localIdentifierValue(branchCode)
                .contactPhone(trimToNull(request.getContactPhone()))
                .contactEmail(trimToNull(request.getContactEmail()))
                .city(trimToNull(request.getCity()))
                .state(trimToNull(request.getState()))
                .country(parent.getCountry() != null ? parent.getCountry() : "IND")
                .parentOrganization(parent)
                .isCollectionCentre(Boolean.TRUE.equals(request.getIsCollectionCentre()))
                .isActive(true)
                .build();

        Organization savedBranch = organizationRepository.save(branch);
        identifierGenerationService.initializeCountersForOrganization(savedBranch.getId());

        // Clone parent organization's test catalog so orders/billing work immediately on the branch
        List<OrganizationTest> parentTests = organizationTestRepository.findByOrganization_Id(parentOrgId);
        if (parentTests != null && !parentTests.isEmpty()) {
            List<OrganizationTest> branchTests = parentTests.stream()
                    .map(pt -> OrganizationTest.builder()
                            .organization(savedBranch)
                            .test(pt.getTest())
                            .isEnabled(pt.getIsEnabled())
                            .price(pt.getPrice() != null ? pt.getPrice() : BigDecimal.ZERO)
                            .build())
                    .collect(Collectors.toList());
            organizationTestRepository.saveAll(branchTests);
        }

        return toSummaryDTO(savedBranch, 0L);
    }

    private boolean isUserInOrgOrBranch(User user, Integer parentOrgId) {
        if (user.getOrganization() == null) return false;
        if (parentOrgId.equals(user.getOrganization().getId())) return true;
        return user.getOrganization().getParentOrganization() != null
                && parentOrgId.equals(user.getOrganization().getParentOrganization().getId());
    }

    private UserResponse toUserResponse(User user) {
        UserResponse response = new UserResponse();
        response.setId(user.getId());
        response.setUsername(user.getUsername());
        response.setRoles(user.getRoles());
        response.setIsActive(user.getIsActive());
        response.setOrganizationId(user.getOrganization() != null ? user.getOrganization().getId() : null);
        response.setOrganizationName(user.getOrganization() != null ? user.getOrganization().getOrganizationName() : null);
        if (user.getPractitioner() != null) {
            response.setPractitionerId(user.getPractitioner().getId());
            response.setPractitionerLocalIdentifierValue(user.getPractitioner().getLocalIdentifierValue());
            response.setPractitionerFirstName(user.getPractitioner().getFirstName());
            response.setPractitionerLastName(user.getPractitioner().getLastName());
            response.setPractitionerGender(user.getPractitioner().getGender());
        }
        response.setCreatedAt(user.getCreatedAt());
        response.setUpdatedAt(user.getUpdatedAt());
        return response;
    }
}
