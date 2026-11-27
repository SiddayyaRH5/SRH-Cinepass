package com.srh.cinepass.dto;

import java.util.List;

public record ReferralView(
        String code,
        int rewardPoints,
        int totalReferrals,
        int qualifiedReferrals,
        List<ReferralEntryView> referrals) {
}
