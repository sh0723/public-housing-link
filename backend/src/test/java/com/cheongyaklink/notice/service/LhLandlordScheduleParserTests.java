package com.cheongyaklink.notice.service;

import com.cheongyaklink.client.dto.LhNoticeDetailResponse;
import com.cheongyaklink.client.dto.LhNoticeDetailResponse.NoticeNotes;
import com.cheongyaklink.client.dto.LhNoticeDetailResponse.ReceptionOffice;
import com.cheongyaklink.client.dto.LhNoticeDetailResponse.Schedule;
import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.domain.SupplyTrack;
import com.cheongyaklink.notice.enums.ApplicationAvailability;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LhLandlordScheduleParserTests {

	private static final Schedule SCHEDULE = new Schedule(null, null,
			"2026.12.21 10:00 ~ 2026.12.22 16:10", "2026.12.16", "2026.12.22", null);
	private static final String CAUTION = "우선공급 접수 결과에 따라 일반공급 접수는 받지 아니합니다.";

	@Test
	void separatesTheVisitAndConditionalOnlineWindows() {
		List<SupplyTrack> tracks = parse("[우선공급] (현장접수 12.16~17)\n[일반공급] (온라인, 12.21~22)");

		assertThat(tracks).extracting(SupplyTrack::getTrackName).containsExactly("우선공급", "일반공급");
		SupplyTrack priority = tracks.getFirst();
		assertThat(priority.getApplicationMethod()).isEqualTo("VISIT");
		assertThat(priority.getOpensOn()).isEqualTo(LocalDate.of(2026, 12, 16));
		assertThat(priority.getClosesOn()).isEqualTo(LocalDate.of(2026, 12, 17));
		assertThat(priority.getOpensAt()).isNull();
		SupplyTrack general = tracks.getLast();
		assertThat(general.getApplicationMethod()).isEqualTo("ONLINE");
		assertThat(general.getOpensAt()).isEqualTo(Instant.parse("2026-12-21T01:00:00Z"));
		assertThat(general.getClosesAt()).isEqualTo(Instant.parse("2026-12-22T07:10:00Z"));
		assertThat(general.getApplicationAvailability()).isEqualTo(ApplicationAvailability.CONDITIONAL);
	}

	@Test
	void keepsOnlyTheTrackWithMatchingDatesAndRequiresAnExplicitSupplyLabel() {
		assertThat(parse("[우선공급] 현장접수 12.16~17 [일반공급] 온라인 12.21~23"))
				.extracting(SupplyTrack::getTrackName).containsExactly("우선공급");
		assertThat(parse("현장접수 12.16~17, 온라인 12.21~22")).isEmpty();
		assertThat(parse("[우선공급] 현장접수 12.16~18 [일반공급] 온라인 접수 12.21~22"))
				.extracting(SupplyTrack::getTrackName).containsExactly("일반공급");
	}

	private List<SupplyTrack> parse(String instructions) {
		return LhLandlordScheduleParser.collect(new Notice(), new LhNoticeDetailResponse(List.of(SCHEDULE),
				List.of(new ReceptionOffice("2026.12.16", "2026.12.17", instructions)),
				List.of(new NoticeNotes(CAUTION)))).orElseGet(List::of);
	}
}
