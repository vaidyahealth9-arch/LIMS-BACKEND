package com.halo.lims.dto.platform;

import com.halo.lims.dto.user.UserResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GroupedOrganizationUsersDTO {
    private Integer organizationId;
    private String organizationName;
    private String localIdentifierValue;
    private List<UserResponse> parentUsers;
    private List<BranchUsersGroup> branches;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BranchUsersGroup {
        private Integer branchId;
        private String branchName;
        private String localIdentifierValue;
        private Boolean isCollectionCentre;
        private Boolean isActive;
        private List<UserResponse> users;
    }
}
