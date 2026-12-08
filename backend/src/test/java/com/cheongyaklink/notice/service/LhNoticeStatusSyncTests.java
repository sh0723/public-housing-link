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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
		properties = "spring.datasource.generate-unique-name=true")
class LhNoticeStatusSyncTests {

	private static final String CANCELLED_ID = "2015122300019976";
	private static final String CANCELLATION_ID = "2015122300020011";
	private static final String ORIGINAL_ID = "2015122300020910";
	private static final String REPLACEMENT_ID = "2015122300020920";
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final DateTimeFormatter LH_TIME = DateTimeFormatter.ofPattern("uuuu.MM.dd HH:mm").withZone(SEOUL);

	@MockitoBean
	private LhNoticeClient client;
	@Autowired
	private LhNoticeSyncService syncService;
	@Autowired
	private LhNoticeStatusService statusService;
	@Autowired
	private NoticeRepository notices;
	@Autowired
	private SupplyTrackRepository tracks;
	@Autowired
	private TransactionTemplate transactions;

	@Test
	void preservesConfirmedLhStatusesWhenOriginalsReappearAndReplacementDetailFails() {
		Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
		LocalDate today = now.atZone(SEOUL).toLocalDate();
		Instant closesAt = now.plus(1, ChronoUnit.DAYS);
		String period = LH_TIME.format(now.minus(1, ChronoUnit.DAYS)) + " ~ " + LH_TIME.format(closesAt);
		LhNoticeDetailResponse detail = new LhNoticeDetailResponse(
				List.of(new Schedule("일반공급", null, period, null, null, "현장접수")));
		Item cancelled = listed(CANCELLED_ID, "청주지북A4 행복주택 입주자 추가모집", today);
		Item cancellation = listed(CANCELLATION_ID, "[취소공고]청주지북A4 행복주택 입주자 추가모집", today);
		Item original = listed(ORIGINAL_ID, "의령동동 행복주택 예비입주자 모집", today);
		Item replacement = listed(REPLACEMENT_ID, "[정정공고] 의령동동 행복주택 예비입주자 모집", today);
		LhNoticeListResponse all = new LhNoticeListResponse(List.of(cancelled, cancellation, original, replacement), 4);
		LhNoticeListResponse empty = new LhNoticeListResponse(List.of(), 0);
		when(client.fetchPage("05", 1, 50, today, today)).thenReturn(empty);
		when(client.fetchPage("13", 1, 50, today, today)).thenReturn(empty);
		when(client.fetchPage("06", 1, 50, today, today)).thenReturn(all, empty, all);
		when(client.fetchDetail(CANCELLED_ID, cancelled.detailCodes())).thenReturn(detail);
		when(client.fetchDetail(ORIGINAL_ID, original.detailCodes())).thenReturn(detail);
		when(client.fetchDetail(REPLACEMENT_ID, replacement.detailCodes())).thenReturn(detail)
				.thenThrow(new LhNoticeClientException("LH detail unavailable"))
				.thenReturn(detail);

		assertThat(syncService.sync(today, today)).isEqualTo(new LhNoticeSyncService.SyncResult(3, 0, 0));
		assertThat(statusService.cancel(CANCELLED_ID, url(CANCELLATION_ID)))
				.isEqualTo(LhNoticeStatusService.Result.APPLIED);
		assertThat(statusService.replace(ORIGINAL_ID, REPLACEMENT_ID, url(REPLACEMENT_ID)))
				.isEqualTo(LhNoticeStatusService.Result.APPLIED);
		Notice confirmedCancellation = stored(CANCELLED_ID);
		Notice confirmedReplacement = stored(ORIGINAL_ID);
		Notice replacementBeforeFailure = stored(REPLACEMENT_ID);

		assertThat(syncService.sync(today, today)).isEqualTo(new LhNoticeSyncService.SyncResult(0, 1, 0));
		assertThat(stored(REPLACEMENT_ID).getLastSyncedAt()).isEqualTo(replacementBeforeFailure.getLastSyncedAt());
		assertThat(replacementTrack(replacementBeforeFailure).getClosesAt()).isEqualTo(closesAt);
		assertConfirmedStatuses(confirmedCancellation, confirmedReplacement);

		assertThat(syncService.sync(today, today)).isEqualTo(new LhNoticeSyncService.SyncResult(1, 0, 0));
		assertConfirmedStatuses(confirmedCancellation, confirmedReplacement);
		assertThat(replacementTrack(stored(REPLACEMENT_ID)).getClosesAt()).isEqualTo(closesAt);
		assertThat(notices.findBySourceAndExternalNoticeId("LH", CANCELLATION_ID)).isEmpty();
		verify(client, times(1)).fetchDetail(eq(CANCELLED_ID), anyMap());
		verify(client, times(1)).fetchDetail(eq(ORIGINAL_ID), anyMap());
		verify(client, never()).fetchDetail(eq(CANCELLATION_ID), anyMap());
	}

	private void assertConfirmedStatuses(Notice cancellation, Notice original) {
		assertThat(stored(CANCELLED_ID))
				.extracting(Notice::getStatus, Notice::getStatusEvidenceUrl, Notice::getStatusConfirmedAt,
						Notice::getOfficialNoticeUrl)
				.containsExactly(NoticeStatus.CANCELLED, url(CANCELLATION_ID), cancellation.getStatusConfirmedAt(),
						url(CANCELLED_ID));
		assertThat(stored(ORIGINAL_ID))
				.extracting(Notice::getStatus, Notice::getStatusEvidenceUrl, Notice::getStatusConfirmedAt,
						Notice::getOfficialNoticeUrl)
				.containsExactly(NoticeStatus.SUPERSEDED, url(REPLACEMENT_ID), original.getStatusConfirmedAt(),
						url(ORIGINAL_ID));
		Notice replacement = stored(REPLACEMENT_ID);
		assertThat(replacement.getStatus()).isEqualTo(NoticeStatus.PUBLISHED);
		transactions.executeWithoutResult(transaction ->
				assertThat(stored(REPLACEMENT_ID).getSupersedesNotice().getId()).isEqualTo(original.getId()));
	}

	private Notice stored(String panId) {
		return notices.findBySourceAndExternalNoticeId("LH", panId).orElseThrow();
	}

	private SupplyTrack replacementTrack(Notice replacement) {
		return tracks.findByNotice_IdInOrderByIdAsc(List.of(replacement.getId())).getFirst();
	}

	private Item listed(String panId, String title, LocalDate date) {
		return new Item(panId, "06", "10", "행복주택", "063", "03", title,
				DateTimeFormatter.BASIC_ISO_DATE.format(date), url(panId), "접수마감", 4);
	}

	private static String url(String panId) {
		return "https://apply.lh.or.kr/lhapply/apply/wt/wrtanc/selectWrtancInfo.do?panId=" + panId
				+ "&ccrCnntSysDsCd=03&uppAisTpCd=06&aisTpCd=10&mi=1026";
	}
}
