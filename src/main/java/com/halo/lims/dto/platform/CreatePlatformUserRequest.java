package com.halo.lims.dto.platform;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Set;

@Data
public class CreatePlatformUserRequest {
    // Optional: defaults to the parent organization; if provided, must be the parent or one of its satellite branches
    private Integer targetOrganizationId;

    @NotBlank(message = "Username is required")
    @Size(min = 3, max = 100)
    private String username;

    @NotBlank(message = "Password is required")
    @Size(min = 6, max = 100)
    private String password;

    @NotEmpty(message = "At least one role is required")
    private Set<String> roles; // ADMIN, RECEPTIONIST, TECHNICIAN, DOCTOR, PATHOLOGIST

    @NotBlank(message = "First name is required")
    @Size(max = 100)
    private String firstName;

    @Size(max = 100)
    private String lastName;

    @Size(max = 50)
    private String phone;

    @Email(message = "Invalid email")
    @Size(max = 100)
    private String email;
}
