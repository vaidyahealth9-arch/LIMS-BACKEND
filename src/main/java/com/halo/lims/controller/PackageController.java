package com.halo.lims.controller;

import com.halo.lims.dto.pack.PackageCreateRequest;
import com.halo.lims.dto.pack.PackageResponse;
import com.halo.lims.dto.pack.PackageUpdateRequest;
import com.halo.lims.service.PackageService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/packages")
public class PackageController {

    private final PackageService packageService;

    public PackageController(PackageService packageService) {
        this.packageService = packageService;
    }

    @GetMapping
    public ResponseEntity<List<PackageResponse>> getPackages(@RequestParam Integer organizationId) {
        List<PackageResponse> packages = packageService.getPackages(organizationId);
        return ResponseEntity.ok(packages);
    }

    @GetMapping("/{id}")
    public ResponseEntity<PackageResponse> getPackageById(@PathVariable Long id) {
        PackageResponse response = packageService.getPackageById(id);
        return ResponseEntity.ok(response);
    }

    @PostMapping
    public ResponseEntity<PackageResponse> createPackage(@RequestParam Integer organizationId,
                                                         @RequestBody PackageCreateRequest request) {
        PackageResponse response = packageService.createPackage(organizationId, request);
        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    public ResponseEntity<PackageResponse> updatePackage(@PathVariable Long id,
                                                         @RequestBody PackageUpdateRequest request) {
        PackageResponse response = packageService.updatePackage(id, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletePackage(@PathVariable Long id) {
        packageService.deletePackage(id);
        return ResponseEntity.noContent().build();
    }
}
