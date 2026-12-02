package com.halo.lims.repository;

import com.halo.lims.model.ManifestItem;
import com.halo.lims.model.TransitManifest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ManifestItemRepository extends JpaRepository<ManifestItem, Long> {
    List<ManifestItem> findByManifest(TransitManifest manifest);
    Optional<ManifestItem> findByBarcode(String barcode);
}
