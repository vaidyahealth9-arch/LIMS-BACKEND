package com.halo.lims.repository;

import com.halo.lims.model.BillPayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface BillPaymentRepository extends JpaRepository<BillPayment, Integer> {
    List<BillPayment> findByBillIdOrderByPaymentDateAscIdAsc(Integer billId);
    long countByBillId(Integer billId);
}
