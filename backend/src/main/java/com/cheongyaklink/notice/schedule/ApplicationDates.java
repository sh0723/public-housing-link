package com.cheongyaklink.notice.schedule;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

public record ApplicationDates(LocalDate opensOn, LocalDate closesOn) {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	public boolean isKnown() {
		return opensOn != null && closesOn != null && !opensOn.isAfter(closesOn);
	}

	public boolean matches(Instant opensAt, Instant closesAt) {
		return opensAt != null && closesAt != null && opensAt.isBefore(closesAt)
				&& opensAt.atZone(SEOUL).toLocalDate().equals(opensOn)
				&& closesAt.atZone(SEOUL).toLocalDate().equals(closesOn);
	}
}
