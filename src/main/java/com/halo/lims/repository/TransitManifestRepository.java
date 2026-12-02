package com.halo.lims.repository;

import com.halo.lims.model.TransitManifest;
import com.halo.lims.model.Organization;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TransitManifestRepository extends JpaRepository<TransitManifest, Long> {
    List<TransitManifest> findByOriginBranch(Organization originBranch);
    List<TransitManifest> findByDestinationHub(Organization destinationHub);
    Optional<TransitManifest> findByManifestNumber(String manifestNumber);
}
