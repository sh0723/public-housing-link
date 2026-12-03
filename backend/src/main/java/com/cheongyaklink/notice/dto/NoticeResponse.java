package com.cheongyaklink.notice.dto;

import com.cheongyaklink.notice.domain.NoticeStatus;
import java.time.LocalDate;
import java.util.List;

public record NoticeResponse(
		Long id,
		String title,
		String issuer,
		String housingProgram,
		LocalDate publishedOn,
		NoticeStatus status,
		String officialNoticeUrl,
		List<SupplyTrackResponse> supplyTracks) {
}
