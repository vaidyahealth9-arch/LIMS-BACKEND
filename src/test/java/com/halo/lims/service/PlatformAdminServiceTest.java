package com.halo.lims.service;

import com.halo.lims.dto.platform.CreatePlatformUserRequest;
import com.halo.lims.dto.platform.CreateSatelliteBranchRequest;
import com.halo.lims.dto.platform.GroupedOrganizationUsersDTO;
import com.halo.lims.dto.platform.ManualSubscriptionRequest;
import com.halo.lims.dto.platform.OnboardOrganizationRequest;
import com.halo.lims.dto.platform.OnboardOrganizationResponse;
import com.halo.lims.dto.platform.PlatformOrganizationSummaryDTO;
import com.halo.lims.model.*;
import com.halo.lims.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlatformAdminServiceTest {

    @Mock private OrganizationRepository organizationRepository;
    @Mock private UserRepository userRepository;
    @Mock private PractitionerRepository practitionerRepository;
    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private SubscriptionPlanRepository subscriptionPlanRepository;
    @Mock private SubscriptionPaymentRepository subscriptionPaymentRepository;
    @Mock private SubscriptionService subscriptionService;
    @Mock private TestRepository testRepository;
    @Mock private OrganizationTestRepository organizationTestRepository;
    @Mock private IdentifierGenerationService identifierGenerationService;
    @Mock private PasswordEncoder passwordEncoder;

    private PlatformAdminService service;

    @BeforeEach
    void setUp() {
        service = new PlatformAdminService(
                organizationRepository,
                userRepository,
                practitionerRepository,
                subscriptionRepository,
                subscriptionPlanRepository,
                subscriptionPaymentRepository,
                subscriptionService,
                testRepository,
                organizationTestRepository,
                identifierGenerationService,
                passwordEncoder
        );
    }

    @Test
    void onboardOrganization_createsOrgPractitionerAdminAndInitialSubscription() {
        OnboardOrganizationRequest req = new OnboardOrganizationRequest();
        req.setOrganizationName("Alpha Diagnostics");
        req.setOrgType("laboratory");
        req.setLocalIdentifierValue("ALPHA-01");
        req.setAdminUsername("alpha_admin");
        req.setAdminPassword("Secret123!");
        req.setAdminFirstName("Ravi");
        req.setAssignSubscription(true);
        req.setPlanId(10);
        req.setSubscriptionStatus("TRIAL");
        req.setStartDate(LocalDate.of(2026, 12, 1));
        req.setEndDate(LocalDate.of(2026, 12, 15));
        req.setPaymentMethod("COMPLIMENTARY");

        Organization savedOrg = Organization.builder()
                .id(1)
                .organizationName("Alpha Diagnostics")
                .orgType("laboratory")
                .localIdentifierValue("ALPHA-01")
                .isActive(true)
                .build();

        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id(10)
                .planName("Starter")
                .price(BigDecimal.valueOf(1999))
                .discountedPrice(BigDecimal.valueOf(999))
                .build();

        when(organizationRepository.findByLocalIdentifierValue("ALPHA-01")).thenReturn(Optional.empty());
        when(userRepository.existsByUsernameIgnoreCase("alpha_admin")).thenReturn(false);
        when(organizationRepository.save(any(Organization.class))).thenReturn(savedOrg);
        when(organizationRepository.findById(1)).thenReturn(Optional.of(savedOrg));
        when(practitionerRepository.save(any(Practitioner.class))).thenAnswer(inv -> inv.getArgument(0));
        when(passwordEncoder.encode("Secret123!")).thenReturn("hashed-pw");
        when(subscriptionPlanRepository.findById(10)).thenReturn(Optional.of(plan));
        when(subscriptionRepository.findByOrganizationId(1)).thenReturn(Optional.empty());
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> {
            Subscription s = inv.getArgument(0);
            s.setId(55);
            return s;
        });

        OnboardOrganizationResponse res = service.onboardOrganization(req);

        assertNotNull(res);
        assertEquals("Alpha Diagnostics", res.getOrganization().getOrganizationName());

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertTrue(userCaptor.getValue().getRoles().contains("ADMIN"));
        assertEquals("hashed-pw", userCaptor.getValue().getPassword());

        verify(subscriptionPaymentRepository).save(any(SubscriptionPayment.class));
    }

    @Test
    void assignOrExtendManualSubscription_rejectsEndDateBeforeStartDate() {
        ManualSubscriptionRequest req = new ManualSubscriptionRequest();
        req.setPlanId(1);
        req.setStatus("ACTIVE");
        req.setStartDate(LocalDate.of(2026, 12, 10));
        req.setEndDate(LocalDate.of(2026, 12, 1));
        req.setPaymentMethod("UPI");

        assertThrows(IllegalArgumentException.class,
                () -> service.assignOrExtendManualSubscription(1, req));
    }

    @Test
    void listParentOrganizations_groupsBranchCountAndExcludesChildren() {
        Organization parent = Organization.builder()
                .id(1)
                .organizationName("Main Lab")
                .orgType("laboratory")
                .localIdentifierValue("MAIN-01")
                .isActive(true)
                .build();
        Organization child = Organization.builder()
                .id(2)
                .organizationName("Branch 1")
                .orgType("laboratory")
                .localIdentifierValue("BR-01")
                .parentOrganization(parent)
                .isCollectionCentre(true)
                .isActive(true)
                .build();

        when(organizationRepository.findAll()).thenReturn(List.of(parent, child));
        when(userRepository.findByOrganizationId(1)).thenReturn(List.of());
        when(subscriptionRepository.findByOrganizationId(1)).thenReturn(Optional.empty());

        List<PlatformOrganizationSummaryDTO> result = service.listParentOrganizations(null, "ALL");

        assertEquals(1, result.size());
        assertEquals(1, result.get(0).getId());
        assertEquals(1L, result.get(0).getBranchCount());
        assertEquals("NONE", result.get(0).getSubscriptionStatus());
    }

    @Test
    void getGroupedOrganizationUsers_groupsParentAndBranchUsers() {
        Organization parent = Organization.builder().id(1).organizationName("Parent Lab").localIdentifierValue("P-1").isActive(true).build();
        Organization branch = Organization.builder().id(2).organizationName("Branch A").localIdentifierValue("B-1").parentOrganization(parent).isCollectionCentre(true).isActive(true).build();
        User parentAdmin = User.builder().id(10).username("p_admin").roles(java.util.Set.of("ADMIN")).organization(parent).isActive(true).build();
        User branchTech = User.builder().id(11).username("b_tech").roles(java.util.Set.of("TECHNICIAN")).organization(branch).isActive(true).build();

        when(organizationRepository.findById(1)).thenReturn(Optional.of(parent));
        when(userRepository.findByOrganizationId(1)).thenReturn(List.of(parentAdmin));
        when(organizationRepository.findByParentOrganization(parent)).thenReturn(List.of(branch));
        when(userRepository.findByOrganizationId(2)).thenReturn(List.of(branchTech));

        GroupedOrganizationUsersDTO grouped = service.getGroupedOrganizationUsers(1);

        assertEquals(1, grouped.getParentUsers().size());
        assertEquals("p_admin", grouped.getParentUsers().get(0).getUsername());
        assertEquals(1, grouped.getBranches().size());
        assertEquals("Branch A", grouped.getBranches().get(0).getBranchName());
        assertEquals(1, grouped.getBranches().get(0).getUsers().size());
        assertEquals("b_tech", grouped.getBranches().get(0).getUsers().get(0).getUsername());
    }

    @Test
    void createSatelliteBranch_linksParentOrganization() {
        Organization parent = Organization.builder().id(1).organizationName("Parent Lab").country("IND").isActive(true).build();
        CreateSatelliteBranchRequest req = new CreateSatelliteBranchRequest();
        req.setOrganizationName("South Collection");
        req.setOrgType("laboratory");
        req.setLocalIdentifierValue("SOUTH-01");
        req.setIsCollectionCentre(true);

        when(organizationRepository.findById(1)).thenReturn(Optional.of(parent));
        when(organizationRepository.findByLocalIdentifierValue("SOUTH-01")).thenReturn(Optional.empty());
        when(organizationRepository.save(any(Organization.class))).thenAnswer(inv -> {
            Organization b = inv.getArgument(0);
            b.setId(99);
            return b;
        });

        PlatformOrganizationSummaryDTO branchDto = service.createSatelliteBranch(1, req);
        assertEquals(99, branchDto.getId());
        assertEquals(1, branchDto.getParentOrganizationId());
        assertTrue(branchDto.getIsCollectionCentre());
    }
}
