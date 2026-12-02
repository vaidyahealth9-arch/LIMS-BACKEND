package com.halo.lims.repository;

import com.halo.lims.model.BillLineItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BillLineItemRepository extends JpaRepository<BillLineItem, Integer> {
    List<BillLineItem> findByBillId(Integer billId);
    void deleteByBillId(Integer billId);
}
