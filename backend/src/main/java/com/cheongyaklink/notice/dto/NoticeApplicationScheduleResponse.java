package com.cheongyaklink.notice.dto;

import com.cheongyaklink.notice.enums.ApplicationStatus;
import java.time.Instant;

public record NoticeApplicationScheduleResponse(
		Instant opensAt,
		Instant closesAt,
		ApplicationStatus applicationStatus) {
}
