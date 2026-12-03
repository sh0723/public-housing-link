package com.cheongyaklink.notice.dto;

import com.cheongyaklink.notice.domain.ApplicationStatus;
import java.time.Instant;

public record SupplyTrackResponse(
		Long id,
		String trackName,
		Instant opensAt,
		Instant closesAt,
		ApplicationStatus applicationStatus,
		String applicationMethod,
		String applicationUrl,
		String applicationUrlType,
		boolean eligibilityRulesRegistered) {
}
