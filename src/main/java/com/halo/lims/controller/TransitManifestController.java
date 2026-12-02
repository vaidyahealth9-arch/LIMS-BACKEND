package com.halo.lims.controller;

import com.halo.lims.model.ManifestItem;
import com.halo.lims.model.Organization;
import com.halo.lims.model.TransitManifest;
import com.halo.lims.repository.ManifestItemRepository;
import com.halo.lims.repository.OrganizationRepository;
import com.halo.lims.repository.TransitManifestRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/transit-manifests")
public class TransitManifestController {

    private final TransitManifestRepository manifestRepository;
    private final ManifestItemRepository itemRepository;
    private final OrganizationRepository organizationRepository;

    public TransitManifestController(TransitManifestRepository manifestRepository,
                                     ManifestItemRepository itemRepository,
                                     OrganizationRepository organizationRepository) {
        this.manifestRepository = manifestRepository;
        this.itemRepository = itemRepository;
        this.organizationRepository = organizationRepository;
    }

    @GetMapping
    public ResponseEntity<List<TransitManifest>> getManifests(
            @RequestParam Integer branchId,
            @RequestParam(defaultValue = "all") String direction) {
        Organization org = organizationRepository.findById(branchId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + branchId));

        if ("outgoing".equalsIgnoreCase(direction)) {
            return ResponseEntity.ok(manifestRepository.findByOriginBranch(org));
        } else if ("incoming".equalsIgnoreCase(direction)) {
            return ResponseEntity.ok(manifestRepository.findByDestinationHub(org));
        } else {
            List<TransitManifest> all = new ArrayList<>();
            all.addAll(manifestRepository.findByOriginBranch(org));
            for (TransitManifest m : manifestRepository.findByDestinationHub(org)) {
                if (!all.contains(m)) all.add(m);
            }
            return ResponseEntity.ok(all);
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<TransitManifest> getManifestById(@PathVariable Long id) {
        TransitManifest manifest = manifestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Manifest not found: " + id));
        return ResponseEntity.ok(manifest);
    }

    @PostMapping
    public ResponseEntity<TransitManifest> createManifest(@RequestBody Map<String, Object> body) {
        Integer originId = (Integer) body.get("originBranchId");
        Integer destId = (Integer) body.get("destinationHubId");

        Organization origin = organizationRepository.findById(originId)
                .orElseThrow(() -> new IllegalArgumentException("Origin branch not found: " + originId));
        Organization dest = organizationRepository.findById(destId)
                .orElseThrow(() -> new IllegalArgumentException("Destination hub not found: " + destId));

        String manifestNo = "MAN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        if (body.get("manifestNumber") != null && !((String) body.get("manifestNumber")).isBlank()) {
            manifestNo = (String) body.get("manifestNumber");
        }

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

        List<Map<String, Object>> itemsData = (List<Map<String, Object>>) body.get("items");
        List<ManifestItem> items = new ArrayList<>();
        if (itemsData != null) {
            for (Map<String, Object> it : itemsData) {
                ManifestItem item = ManifestItem.builder()
                        .manifest(manifest)
                        .barcode((String) it.get("barcode"))
                        .tubeType((String) it.get("tubeType"))
                        .status("IN_TRANSIT")
                        .build();
                items.add(item);
            }
        }
        manifest.setTotalTubes(items.size());
        manifest.setItems(items);

        TransitManifest saved = manifestRepository.save(manifest);
        return new ResponseEntity<>(saved, HttpStatus.CREATED);
    }

    @PostMapping("/{id}/receive")
    public ResponseEntity<TransitManifest> receiveManifest(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        TransitManifest manifest = manifestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Manifest not found: " + id));

        manifest.setStatus("RECEIVED");
        manifest.setReceivedAt(OffsetDateTime.now());

        if (manifest.getItems() != null) {
            for (ManifestItem item : manifest.getItems()) {
                item.setStatus("ACCEPTED");
                item.setVerifiedAt(OffsetDateTime.now());
            }
        }

        TransitManifest saved = manifestRepository.save(manifest);
        return ResponseEntity.ok(saved);
    }
}
