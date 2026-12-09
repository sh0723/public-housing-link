package com.cheongyaklink.notice.service;

import com.cheongyaklink.client.LhNoticeClient;
import com.cheongyaklink.client.LhNoticeClientException;
import com.cheongyaklink.client.dto.LhNoticeDetailResponse;
import com.cheongyaklink.client.dto.LhNoticeDetailResponse.Schedule;
import com.cheongyaklink.client.dto.LhNoticeListResponse;
import com.cheongyaklink.client.dto.LhNoticeListResponse.Item;
import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.domain.SupplyTrack;
import com.cheongyaklink.notice.enums.NoticeStatus;
import com.cheongyaklink.notice.repository.NoticeRepository;
import com.cheongyaklink.notice.repository.SupplyTrackRepository;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedNotice;
import com.cheongyaklink.notice.service.LhNoticeCollector.ApplicationPeriod;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedSchedules;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class LhNoticeSyncServiceTests {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final DateTimeFormatter LH_TIME = DateTimeFormatter.ofPattern("uuuu.MM.dd HH:mm").withZone(SEOUL);
	private static final Map<String, String> DETAIL_CODES = Map.of(
			"UPP_AIS_TP_CD", "05", "AIS_TP_CD", "05", "SPL_INF_TP_CD", "050", "CCR_CNNT_SYS_DS_CD", "02");

	@MockitoBean
	private LhNoticeClient client;
	@Autowired
	private LhNoticeSyncService syncService;
	@Autowired
	private NoticeSaveService saveService;
	@Autowired
	private NoticeRepository noticeRepository;
	@Autowired
	private SupplyTrackRepository supplyTrackRepository;

	@Test
	void mergesListAndDatabaseCandidatesAndSupportsRefreshingAnOlderNoticeById() {
		Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
		LocalDate today = now.atZone(SEOUL).toLocalDate();
		LocalDate from = today.minusDays(2);
		LocalDate olderDate = today.minusDays(30);
		store("0001", olderDate, now.minus(1, ChronoUnit.DAYS), now.plus(1, ChronoUnit.DAYS));
		Instant recentClose = now.minus(47, ChronoUnit.HOURS);
		store("0002", olderDate, now.minus(12, ChronoUnit.DAYS), recentClose);
		store("0003", olderDate, now.minus(20, ChronoUnit.DAYS), now.minus(49, ChronoUnit.HOURS));
		store("0004", today, null, null);
		store("0006", olderDate, null, null);
		store("0007", olderDate, now.plus(1, ChronoUnit.DAYS), now.plus(2, ChronoUnit.DAYS));
		Notice commonNotice = new Notice("LH", "0008", DETAIL_CODES, "LH", "YOUTH_PURCHASE_RENTAL", "공통 일정 공고",
				olderDate, "https://apply.lh.or.kr/", NoticeStatus.PUBLISHED, Instant.EPOCH);
		saveService.save(new CollectedNotice(commonNotice, new CollectedSchedules(List.of(),
				new ApplicationPeriod(now.minus(1, ChronoUnit.DAYS), now.plus(1, ChronoUnit.DAYS)))));
		SupplyTrack openTrack = track("0001");

		Item listedOpen = listed("0001", today, "03");
		when(client.fetchPage("05", 1, 50, from, today))
				.thenReturn(new LhNoticeListResponse(List.of(listedOpen, listed("0003", today, "02"),
						listedOpen, listed("0005", today, "02")), 4));
		LhNoticeListResponse empty = new LhNoticeListResponse(List.of(), 0);
		when(client.fetchPage("06", 1, 50, from, today)).thenReturn(empty);
		when(client.fetchPage("13", 1, 50, from, today)).thenReturn(empty);

		Instant extendedClose = now.plus(3, ChronoUnit.DAYS);
		LhNoticeDetailResponse extended = detail(now.minus(1, ChronoUnit.DAYS), extendedClose);
		when(client.fetchDetail("0001", listedOpen.detailCodes())).thenReturn(extended);
		when(client.fetchDetail("0002", DETAIL_CODES)).thenThrow(new LhNoticeClientException("temporarily unavailable"));
		when(client.fetchDetail("0004", DETAIL_CODES)).thenReturn(extended);
		when(client.fetchDetail("0005", DETAIL_CODES)).thenReturn(extended);
		when(client.fetchDetail("0007", DETAIL_CODES)).thenReturn(detail(now.plus(1, ChronoUnit.DAYS), extendedClose));
		String commonPeriod = LH_TIME.format(now.minus(1, ChronoUnit.DAYS)) + " ~ " + LH_TIME.format(extendedClose);
		when(client.fetchDetail("0008", DETAIL_CODES))
				.thenReturn(new LhNoticeDetailResponse(List.of(new Schedule(null, null, commonPeriod, null, null, null))));

		assertThat(syncService.sync(from, today)).isEqualTo(new LhNoticeSyncService.SyncResult(5, 1, 0));
		verify(client).fetchDetail("0001", listedOpen.detailCodes());
		verify(client, never()).fetchDetail(eq("0003"), anyMap());
		verify(client, never()).fetchDetail(eq("0006"), anyMap());
		assertThat(track("0001").getId()).isEqualTo(openTrack.getId());
		assertThat(track("0001").getClosesAt()).isEqualTo(extendedClose);
		assertThat(track("0002").getClosesAt()).isEqualTo(recentClose);
		assertThat(track("0007").getClosesAt()).isEqualTo(extendedClose);
		assertThat(noticeRepository.findBySourceAndExternalNoticeId("LH", "0008").orElseThrow().getApplicationClosesAt())
				.isEqualTo(extendedClose);

		when(client.fetchDetail("0003", DETAIL_CODES)).thenReturn(extended);
		syncService.refreshNotice("0003");
		assertThat(track("0003").getClosesAt()).isEqualTo(extendedClose);
		assertThat(noticeRepository.findBySourceAndExternalNoticeId("LH", "0003").orElseThrow().getPublishedOn())
				.isEqualTo(olderDate);
	}

	@Test
	void rejectsSingleRefreshForAnUnknownPanIdWithoutCallingLh() {
		assertThatThrownBy(() -> syncService.refreshNotice("0000000000"))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("0000000000");
		verifyNoInteractions(client);
	}

	@Test
	@Transactional
	void selectsDateOnlyNoticesThroughTheKoreanCutoffDay() {
		Instant cutoff = Instant.parse("2026-12-07T15:00:00Z");
		LocalDate cutoffOn = cutoff.atZone(SEOUL).toLocalDate();
		LocalDate from = cutoffOn.minusDays(1);
		storeDateOnly("date-common-current", from.minusDays(30), cutoffOn, false);
		storeDateOnly("date-track-current", from.minusDays(30), cutoffOn, true);
		storeDateOnly("date-common-expired", from, cutoffOn.minusDays(1), false);
		storeDateOnly("date-track-expired", from, cutoffOn.minusDays(1), true);

		assertThat(noticeRepository.findSyncCandidates("LH", cutoff, cutoffOn, from, cutoffOn))
				.extracting(Notice::getExternalNoticeId)
				.contains("date-common-current", "date-track-current")
				.doesNotContain("date-common-expired", "date-track-expired");
	}

	private void storeDateOnly(String id, LocalDate publishedOn, LocalDate closesOn, boolean trackOnly) {
		Notice notice = new Notice("LH", id, DETAIL_CODES, "LH", "HAPPY_HOUSING", id, publishedOn,
				"https://apply.lh.or.kr/", NoticeStatus.PUBLISHED, Instant.EPOCH);
		ApplicationPeriod period = new ApplicationPeriod(null, null, closesOn, closesOn);
		SupplyTrack track = new SupplyTrack(notice, "general", "일반공급");
		track.updateApplicationDates(closesOn, closesOn);
		saveService.save(new CollectedNotice(notice, trackOnly
				? new CollectedSchedules(List.of(track), ApplicationPeriod.UNKNOWN)
				: new CollectedSchedules(List.of(), period)));
	}

	private void store(String id, LocalDate publishedOn, Instant opensAt, Instant closesAt) {
		Notice notice = new Notice("LH", id, DETAIL_CODES, "LH", "PUBLIC_SALE", "공공분양 모집공고",
				publishedOn, "https://apply.lh.or.kr/", NoticeStatus.PUBLISHED, Instant.EPOCH);
		SupplyTrack track = new SupplyTrack(notice, "LH:일반공급:", "일반공급", opensAt, closesAt, "ONLINE", "LH_DETAIL_API");
		saveService.save(new CollectedNotice(notice, new CollectedSchedules(List.of(track), ApplicationPeriod.UNKNOWN)));
	}

	private SupplyTrack track(String panId) {
		Long noticeId = noticeRepository.findBySourceAndExternalNoticeId("LH", panId).orElseThrow().getId();
		return supplyTrackRepository.findByNotice_IdInOrderByIdAsc(List.of(noticeId)).getFirst();
	}

	private Item listed(String panId, LocalDate publishedOn, String connectionCode) {
		return new Item(panId, "05", "05", "공공분양", "050", connectionCode, "공공분양 모집공고",
				DateTimeFormatter.BASIC_ISO_DATE.format(publishedOn), "https://apply.lh.or.kr/", "공고중", 4);
	}

	private LhNoticeDetailResponse detail(Instant opensAt, Instant closesAt) {
		String period = LH_TIME.format(opensAt) + " ~ " + LH_TIME.format(closesAt);
		return new LhNoticeDetailResponse(List.of(new Schedule("일반공급", null, period, null, null, "인터넷접수")));
	}
}
