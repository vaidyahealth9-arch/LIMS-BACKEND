package com.halo.lims.dto.referral;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReferralLedgerResponse {
    private ReferringDoctorSummaryResponse doctor;
    private List<ReferralBillItemResponse> invoices;
    private List<ReferralPayoutResponse> payouts;
}
