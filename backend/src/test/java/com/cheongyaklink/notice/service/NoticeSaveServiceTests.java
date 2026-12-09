package com.cheongyaklink.notice.service;

import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.domain.SupplyTrack;
import com.cheongyaklink.notice.enums.ApplicationAvailability;
import com.cheongyaklink.notice.enums.NoticeStatus;
import com.cheongyaklink.notice.repository.NoticeRepository;
import com.cheongyaklink.notice.repository.SupplyTrackRepository;
import com.cheongyaklink.notice.service.LhNoticeCollector.ApplicationPeriod;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedNotice;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedSchedules;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class NoticeSaveServiceTests {

	private static final Instant SYNCED_AT = Instant.parse("2026-12-04T00:00:00Z");
	private static final Instant OPENS_AT = Instant.parse("2026-12-07T01:00:00Z");
	private static final Instant CLOSES_AT = Instant.parse("2026-12-08T08:00:00Z");
	private static final String APPLICATION_URL = "https://apply.lh.or.kr/lhapply/apply/main.do";

	@Autowired
	private NoticeSaveService saveService;
	@Autowired
	private NoticeRepository noticeRepository;
	@Autowired
	private SupplyTrackRepository supplyTrackRepository;
	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void refreshesSplitTracksInPlaceAndKeepsTheConditionalState() {
		Notice snapshot = notice("split-period", "Split period", SYNCED_AT);
		saveService.save(new CollectedNotice(snapshot,
				new CollectedSchedules(List.of(), new ApplicationPeriod(OPENS_AT, CLOSES_AT))));
		long existingNoticeId = noticeId("split-period");
		SupplyTrack priority = new SupplyTrack(snapshot, "LH:우선공급:", "우선공급", null, null, "VISIT",
				"LH_DETAIL_API_RECEPTION_GUIDE");
		priority.updateApplicationDates(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 6));
		SupplyTrack conditional = new SupplyTrack(snapshot, "LH:일반공급:", "일반공급", OPENS_AT, CLOSES_AT, "ONLINE",
				"LH_DETAIL_API_RECEPTION_GUIDE");
		conditional.requireApplicationConfirmation();
		saveService.refreshSchedules(snapshot,
				new CollectedSchedules(List.of(priority, conditional), ApplicationPeriod.UNKNOWN, true),
				SYNCED_AT.plusSeconds(60));
		List<SupplyTrack> initial = supplyTrackRepository.findByNotice_IdInOrderByIdAsc(List.of(existingNoticeId));
		assertThat(initial).hasSize(2);

		Instant newClose = CLOSES_AT.plusSeconds(3600);
		SupplyTrack updated = new SupplyTrack(snapshot, "LH:일반공급:", "일반공급", OPENS_AT, newClose, "ONLINE",
				"LH_DETAIL_API_RECEPTION_GUIDE");
		saveService.refreshSchedules(snapshot,
				new CollectedSchedules(List.of(priority, updated), ApplicationPeriod.UNKNOWN, true),
				SYNCED_AT.plusSeconds(120));
		List<SupplyTrack> stored = supplyTrackRepository.findByNotice_IdInOrderByIdAsc(List.of(existingNoticeId));
		assertThat(stored).extracting(SupplyTrack::getId).containsExactlyElementsOf(
				initial.stream().map(SupplyTrack::getId).toList());
		assertThat(stored.getLast().getClosesAt()).isEqualTo(newClose);
		assertThat(stored.getLast().getApplicationAvailability()).isEqualTo(ApplicationAvailability.CONDITIONAL);
		assertThat(noticeRepository.findById(existingNoticeId).orElseThrow().getApplicationOpensAt()).isNull();

		saveService.refreshSchedules(snapshot,
				new CollectedSchedules(List.of(priority), ApplicationPeriod.UNKNOWN, true), SYNCED_AT.plusSeconds(180));
		SupplyTrack unverified = supplyTrackRepository.findById(stored.getLast().getId()).orElseThrow();
		assertThat(unverified.getOpensAt()).isNull();
		assertThat(unverified.getApplicationAvailability()).isEqualTo(ApplicationAvailability.CONDITIONAL);
	}

	@Test
	void updatesTheSameNoticeAndTrackWithoutClearingConfirmedFields() {
		String externalId = "update-sample";
		saveService.save(snapshot(externalId, "First title", SYNCED_AT, CLOSES_AT));
		long noticeId = noticeId(externalId);
		long trackId = trackId(noticeId);
		jdbc.update("update supply_tracks set application_url = ? where id = ?", APPLICATION_URL, trackId);

		saveService.save(snapshot(externalId, "Updated title", SYNCED_AT.plusSeconds(60), null));
		assertThat(closeTime(trackId)).isEqualTo(CLOSES_AT);

		Instant extendedDeadline = CLOSES_AT.plusSeconds(3600);
		saveService.save(snapshot(externalId, "Extended notice", SYNCED_AT.plusSeconds(120), extendedDeadline));
		saveService.save(snapshot(externalId, "Stale notice", SYNCED_AT.plusSeconds(30), CLOSES_AT));
		assertThat(noticeId(externalId)).isEqualTo(noticeId);
		assertThat(trackId(noticeId)).isEqualTo(trackId);
		assertThat(closeTime(trackId)).isEqualTo(extendedDeadline);
		assertThat(jdbc.queryForObject("select title from notices where id = ?", String.class, noticeId))
				.isEqualTo("Extended notice");
		assertThat(jdbc.queryForObject("select application_url from supply_tracks where id = ?", String.class, trackId))
				.isEqualTo(APPLICATION_URL);
	}

	@Test
	void rollsBackTheNoticeWhenItsTrackCannotBeSaved() {
		String externalId = "rollback-sample";
		Notice notice = notice(externalId, "Should roll back", SYNCED_AT);
		SupplyTrack invalidTrack = new SupplyTrack(notice, "invalid", null);

		assertThatThrownBy(() -> saveService.save(new CollectedNotice(notice,
				new CollectedSchedules(List.of(invalidTrack), ApplicationPeriod.UNKNOWN))))
				.isInstanceOf(DataAccessException.class);
		assertThat(jdbc.queryForObject("select count(*) from notices where source = 'LH' and external_notice_id = ?",
				Long.class, externalId)).isZero();
	}

	@Test
	void insertsAndRefreshesACommonPeriodWithoutOverwritingItWithAnUnknownPeriod() {
		Notice snapshot = notice("common-period", "Common period", SYNCED_AT);
		saveService.save(new CollectedNotice(snapshot,
				new CollectedSchedules(List.of(), new ApplicationPeriod(OPENS_AT, CLOSES_AT))));
		Instant extendedClose = CLOSES_AT.plusSeconds(3600);
		saveService.refreshSchedules(snapshot, new CollectedSchedules(List.of(), new ApplicationPeriod(OPENS_AT, extendedClose)),
				SYNCED_AT.plusSeconds(60));
		saveService.refreshSchedules(snapshot, new CollectedSchedules(List.of(), ApplicationPeriod.UNKNOWN),
				SYNCED_AT.plusSeconds(120));

		Notice stored = noticeRepository.findBySourceAndExternalNoticeId("LH", "common-period").orElseThrow();
		assertThat(stored.getApplicationOpensAt()).isEqualTo(OPENS_AT);
		assertThat(stored.getApplicationClosesAt()).isEqualTo(extendedClose);
	}

	@Test
	void mergesDateOnlySchedulesWithoutUsingStaleTimes() {
		String id = "date-only-period";
		Notice snapshot = notice(id, "Date-only period", SYNCED_AT);
		LocalDate start = LocalDate.of(2026, 12, 7);
		LocalDate end = start.plusDays(1);
		CollectedSchedules dates = dateOnlySchedules(snapshot, start, end);
		saveService.save(new CollectedNotice(snapshot, dates));
		assertThat(noticeRepository.findById(snapshot.getId()).orElseThrow().getApplicationClosesOn()).isEqualTo(end);
		assertThat(supplyTrackRepository.findByNotice_IdInOrderByIdAsc(List.of(snapshot.getId())).getFirst().getClosesOn())
				.isEqualTo(end);

		SupplyTrack timed = new SupplyTrack(snapshot, "general", "일반공급", OPENS_AT, CLOSES_AT, "ONLINE", "LH_DETAIL_API");
		saveService.refreshSchedules(snapshot, new CollectedSchedules(List.of(timed), new ApplicationPeriod(OPENS_AT, CLOSES_AT)),
				SYNCED_AT.plusSeconds(60));
		saveService.refreshSchedules(snapshot, dates, SYNCED_AT.plusSeconds(120));
		assertThat(noticeRepository.findById(snapshot.getId()).orElseThrow().getApplicationClosesAt()).isEqualTo(CLOSES_AT);
		assertThat(closeTime(trackId(snapshot.getId()))).isEqualTo(CLOSES_AT);

		LocalDate newEnd = end.plusDays(1);
		saveService.refreshSchedules(snapshot, dateOnlySchedules(snapshot, start, newEnd), SYNCED_AT.plusSeconds(180));
		Notice updated = noticeRepository.findById(snapshot.getId()).orElseThrow();
		SupplyTrack updatedTrack = supplyTrackRepository.findByNotice_IdInOrderByIdAsc(List.of(snapshot.getId())).getFirst();
		assertThat(updated.getApplicationClosesOn()).isEqualTo(newEnd);
		assertThat(updated.getApplicationClosesAt()).isNull();
		assertThat(updatedTrack.getClosesOn()).isEqualTo(newEnd);
		assertThat(updatedTrack.getClosesAt()).isNull();
	}

	private CollectedSchedules dateOnlySchedules(Notice notice, LocalDate start, LocalDate end) {
		SupplyTrack track = new SupplyTrack(notice, "general", "일반공급");
		track.updateApplicationDates(start, end);
		return new CollectedSchedules(List.of(track), new ApplicationPeriod(null, null, start, end));
	}

	private long noticeId(String externalId) {
		return jdbc.queryForObject("select id from notices where source = 'LH' and external_notice_id = ?",
				Long.class, externalId);
	}

	private long trackId(long noticeId) {
		return jdbc.queryForObject("select id from supply_tracks where notice_id = ?", Long.class, noticeId);
	}

	private Instant closeTime(long trackId) {
		return jdbc.queryForObject("select closes_at from supply_tracks where id = ?",
				(row, rowNum) -> row.getObject("closes_at", java.time.OffsetDateTime.class).toInstant(), trackId);
	}

	private CollectedNotice snapshot(String externalId, String title, Instant syncedAt, Instant closesAt) {
		Notice notice = notice(externalId, title, syncedAt);
		SupplyTrack track = new SupplyTrack(notice, "general", "일반공급", closesAt == null ? null : OPENS_AT,
				closesAt, "ONLINE", "LH_DETAIL_API");
		return new CollectedNotice(notice, new CollectedSchedules(List.of(track), ApplicationPeriod.UNKNOWN));
	}

	private Notice notice(String externalId, String title, Instant syncedAt) {
		return new Notice("LH", externalId, Map.of("SPL_INF_TP_CD", "050"), "LH", "PUBLIC_SALE", title,
				LocalDate.of(2026, 12, 3), "https://apply.lh.or.kr/", NoticeStatus.PUBLISHED, syncedAt);
	}
}
