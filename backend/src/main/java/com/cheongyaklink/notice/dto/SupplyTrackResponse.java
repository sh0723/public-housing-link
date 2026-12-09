package com.cheongyaklink.notice.dto;

import com.cheongyaklink.notice.enums.ApplicationAvailability;
import com.cheongyaklink.notice.enums.ApplicationStatus;
import java.time.Instant;
import java.time.LocalDate;

public record SupplyTrackResponse(
		Long id,
		String trackName,
		Instant opensAt,
		Instant closesAt,
		LocalDate opensOn,
		LocalDate closesOn,
		ApplicationStatus applicationStatus,
		ApplicationAvailability applicationAvailability,
		String applicationMethod,
		String applicationUrl,
		String applicationUrlType,
		boolean eligibilityRulesRegistered) {
}
