package com.halo.lims.service;

import com.halo.lims.dto.audit.AuditEventRequest;
import com.halo.lims.dto.user.LoginRequest;
import com.halo.lims.dto.user.LoginResponse;
import com.halo.lims.model.Organization;
import com.halo.lims.model.User;
import com.halo.lims.repository.UserRepository;
import com.halo.lims.security.CustomUserDetailsService;
import com.halo.lims.security.JwtUtil;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;
    private final CustomUserDetailsService userDetailsService;
    private final ActivityAuditService activityAuditService;

    public AuthService(
            AuthenticationManager authenticationManager,
            JwtUtil jwtUtil,
            UserRepository userRepository,
            CustomUserDetailsService userDetailsService,
            ActivityAuditService activityAuditService
    ) {
        this.authenticationManager = authenticationManager;
        this.jwtUtil = jwtUtil;
        this.userRepository = userRepository;
        this.userDetailsService = userDetailsService;
        this.activityAuditService = activityAuditService;
    }

    public LoginResponse authenticate(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword())
        );

        SecurityContextHolder.getContext().setAuthentication(authentication);
        UserDetails userDetails = (UserDetails) authentication.getPrincipal();
        LoginResponse response = buildLoginResponse(userDetails);
        String primaryRole = response.getRoles() != null && !response.getRoles().isEmpty()
                ? response.getRoles().iterator().next()
                : null;
        activityAuditService.log(AuditEventRequest.builder()
                .organizationId(response.getOrganizationId())
                .actorUserId(response.getUserId())
                .actorUsername(response.getUsername())
                .actorRole(primaryRole)
                .module("AUTH")
                .actionCode("USER_LOGIN_SUCCESS")
                .summary("User " + response.getUsername() + " signed in")
                .severity("SENSITIVE")
                .entityType("User")
                .entityId(String.valueOf(response.getUserId()))
                .entityDisplay(response.getUsername())
                .build());
        return response;
    }

    public LoginResponse refreshToken(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            throw new IllegalArgumentException("Missing or invalid Authorization header");
        }

        String jwtToken = authorizationHeader.substring(7);
        String username;
        try {
            username = jwtUtil.getUsernameFromToken(jwtToken);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid or expired token");
        }

        if (username == null) {
            throw new IllegalArgumentException("Invalid Token");
        }

        UserDetails userDetails = userDetailsService.loadUserByUsername(username);
        return buildLoginResponse(userDetails);
    }

    private LoginResponse buildLoginResponse(UserDetails userDetails) {
        String token = jwtUtil.generateToken(userDetails);
        User user = userRepository.findByUsername(userDetails.getUsername())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        if (isOrganizationSuspendedForUser(user)) {
            throw new AccessDeniedException("Organization account is suspended. Please contact support.");
        }

        return new LoginResponse(
                token,
                user.getId(),
                user.getUsername(),
                user.getRoles(),
                user.getOrganization().getId(),
                user.getOrganization().getOrganizationName(),
                user.getPractitioner() != null ? user.getPractitioner().getId() : null
        );
    }

    private boolean isOrganizationSuspendedForUser(User user) {
        if (user == null || user.getOrganization() == null) {
            return false;
        }
        boolean isSuperAdmin = user.getRoles() != null && user.getRoles().stream()
                .anyMatch(r -> "SUPER_ADMIN".equalsIgnoreCase(r));
        if (isSuperAdmin) {
            return false;
        }
        Organization org = user.getOrganization();
        if (Boolean.FALSE.equals(org.getIsActive())) {
            return true;
        }
        return org.getParentOrganization() != null
                && Boolean.FALSE.equals(org.getParentOrganization().getIsActive());
    }
}
