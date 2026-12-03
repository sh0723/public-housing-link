package com.cheongyaklink.notice.domain;

import java.time.Instant;

public enum ApplicationStatus {
	UPCOMING,
	OPEN,
	CLOSED,
	NEEDS_CONFIRMATION;

	public static ApplicationStatus fromSchedule(Instant opensAt, Instant closesAt, Instant now) {
		if (opensAt == null || closesAt == null || !opensAt.isBefore(closesAt)) {
			return NEEDS_CONFIRMATION;
		}
		if (now.isBefore(opensAt)) {
			return UPCOMING;
		}
		return now.isBefore(closesAt) ? OPEN : CLOSED;
	}
}
