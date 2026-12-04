package com.halo.lims.service;

import com.halo.lims.exception.ResourceNotFoundException;
import com.halo.lims.model.ManifestItem;
import com.halo.lims.model.Organization;
import com.halo.lims.model.TransitManifest;
import com.halo.lims.repository.OrganizationRepository;
import com.halo.lims.repository.TransitManifestRepository;
import com.halo.lims.security.SecurityService;
import com.halo.lims.util.CodeGeneratorUtil;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class TransitManifestService {

    private final TransitManifestRepository manifestRepository;
    private final OrganizationRepository organizationRepository;
    private final SecurityService securityService;

    public TransitManifestService(
            TransitManifestRepository manifestRepository,
            OrganizationRepository organizationRepository,
            SecurityService securityService
    ) {
        this.manifestRepository = manifestRepository;
        this.organizationRepository = organizationRepository;
        this.securityService = securityService;
    }

    @Transactional(readOnly = true)
    public List<TransitManifest> getManifests(Integer branchId, String direction) {
        Organization org = organizationRepository.findById(branchId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found: " + branchId));

        if ("outgoing".equalsIgnoreCase(direction)) {
            return manifestRepository.findByOriginBranch(org);
        }
        if ("incoming".equalsIgnoreCase(direction)) {
            return manifestRepository.findByDestinationHub(org);
        }
        List<TransitManifest> all = new ArrayList<>(manifestRepository.findByOriginBranch(org));
        for (TransitManifest m : manifestRepository.findByDestinationHub(org)) {
            if (!all.contains(m)) {
                all.add(m);
            }
        }
        return all;
    }

    @Transactional(readOnly = true)
    public TransitManifest getManifestById(Long id) {
        TransitManifest manifest = manifestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Manifest not found: " + id));
        verifyManifestAccess(manifest);
        return manifest;
    }

    @Transactional
    public TransitManifest createManifest(Map<String, Object> body) {
        Integer originId = (Integer) body.get("originBranchId");
        Integer destId = (Integer) body.get("destinationHubId");

        Organization origin = organizationRepository.findById(originId)
                .orElseThrow(() -> new ResourceNotFoundException("Origin branch not found: " + originId));
        Organization dest = organizationRepository.findById(destId)
                .orElseThrow(() -> new ResourceNotFoundException("Destination hub not found: " + destId));

        if (!securityService.isUserInOrganization(origin.getId()) && !securityService.isSuperAdmin()) {
            throw new AccessDeniedException("Access denied for origin branch: " + originId);
        }

        String requestedNo = (String) body.get("manifestNumber");
        String manifestNo = (requestedNo != null && !requestedNo.isBlank())
                ? requestedNo
                : CodeGeneratorUtil.shortCode("MAN-");

        TransitManifest manifest = TransitManifest.builder()
                .manifestNumber(manifestNo)
                .originBranch(origin)
                .destinationHub(dest)
                .courierName((String) body.get("courierName"))
                .trackingPhone((String) body.get("trackingPhone"))
                .notes((String) body.get("notes"))
                .status("DISPATCHED")
                .dispatchedAt(OffsetDateTime.now())
                .build();

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> itemsData = (List<Map<String, Object>>) body.get("items");
        List<ManifestItem> items = new ArrayList<>();
        if (itemsData != null) {
            for (Map<String, Object> it : itemsData) {
                items.add(ManifestItem.builder()
                        .manifest(manifest)
                        .barcode((String) it.get("barcode"))
                        .tubeType((String) it.get("tubeType"))
                        .status("IN_TRANSIT")
                        .build());
            }
        }
        manifest.setTotalTubes(items.size());
        manifest.setItems(items);

        return manifestRepository.save(manifest);
    }

    @Transactional
    public TransitManifest receiveManifest(Long id) {
        TransitManifest manifest = manifestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Manifest not found: " + id));
        verifyManifestAccess(manifest);

        manifest.setStatus("RECEIVED");
        manifest.setReceivedAt(OffsetDateTime.now());

        if (manifest.getItems() != null) {
            for (ManifestItem item : manifest.getItems()) {
                item.setStatus("ACCEPTED");
                item.setVerifiedAt(OffsetDateTime.now());
            }
        }

        return manifestRepository.save(manifest);
    }

    private void verifyManifestAccess(TransitManifest manifest) {
        if (securityService.isSuperAdmin()) {
            return;
        }
        Integer originId = manifest.getOriginBranch() != null ? manifest.getOriginBranch().getId() : null;
        Integer destId = manifest.getDestinationHub() != null ? manifest.getDestinationHub().getId() : null;
        if (!securityService.isUserInOrganization(originId) && !securityService.isUserInOrganization(destId)) {
            throw new AccessDeniedException("Access denied for manifest: " + manifest.getId());
        }
    }
}
