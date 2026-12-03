package com.cheongyaklink.notice.domain;

import java.time.Instant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApplicationStatusTests {

	private final Instant opensAt = Instant.parse("2026-12-03T01:00:00Z");
	private final Instant closesAt = Instant.parse("2026-12-03T08:00:00Z");

	@Test
	void includesTheStartAndExcludesTheDeadline() {
		assertEquals(ApplicationStatus.UPCOMING, ApplicationStatus.fromSchedule(opensAt, closesAt, opensAt.minusNanos(1)));
		assertEquals(ApplicationStatus.OPEN, ApplicationStatus.fromSchedule(opensAt, closesAt, opensAt));
		assertEquals(ApplicationStatus.OPEN, ApplicationStatus.fromSchedule(opensAt, closesAt, closesAt.minusNanos(1)));
		assertEquals(ApplicationStatus.CLOSED, ApplicationStatus.fromSchedule(opensAt, closesAt, closesAt));
	}

	@Test
	void requiresConfirmationWhenTheScheduleIsMissingOrInvalid() {
		assertEquals(ApplicationStatus.NEEDS_CONFIRMATION, ApplicationStatus.fromSchedule(null, closesAt, opensAt));
		assertEquals(ApplicationStatus.NEEDS_CONFIRMATION, ApplicationStatus.fromSchedule(opensAt, null, opensAt));
		assertEquals(ApplicationStatus.NEEDS_CONFIRMATION, ApplicationStatus.fromSchedule(opensAt, opensAt, opensAt));
		assertEquals(ApplicationStatus.NEEDS_CONFIRMATION, ApplicationStatus.fromSchedule(closesAt, opensAt, opensAt));
	}
}
