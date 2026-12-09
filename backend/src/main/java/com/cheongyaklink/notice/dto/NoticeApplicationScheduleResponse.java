package com.cheongyaklink.notice.dto;

import com.cheongyaklink.notice.enums.ApplicationStatus;
import java.time.Instant;
import java.time.LocalDate;

public record NoticeApplicationScheduleResponse(
		Instant opensAt,
		Instant closesAt,
		LocalDate opensOn,
		LocalDate closesOn,
		ApplicationStatus applicationStatus) {
}
