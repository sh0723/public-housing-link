package com.cheongyaklink.notice.service;

import com.cheongyaklink.client.LhNoticeClientException;
import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.enums.NoticeStatus;
import com.cheongyaklink.notice.repository.NoticeRepository;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedNotice;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedSchedules;
import com.cheongyaklink.notice.service.LhNoticeCollector.NoticePage;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

@Service
public class LhNoticeSyncService {

	public static final String TIME_ZONE = "Asia/Seoul";

	private static final Logger log = LoggerFactory.getLogger(LhNoticeSyncService.class);
	private static final ZoneId SEOUL = ZoneId.of(TIME_ZONE);
	private static final String SOURCE = "LH";
	private static final List<String> CATEGORIES = List.of("05", "06", "13");
	private static final int PAGE_SIZE = 50;

	private final LhNoticeCollector collector;
	private final NoticeSaveService saveService;
	private final NoticeRepository noticeRepository;
	private final Duration refreshGracePeriod;

	public LhNoticeSyncService(LhNoticeCollector collector, NoticeSaveService saveService,
			NoticeRepository noticeRepository, @Value("${cheongyak.lh.sync.refresh-grace-days:2}") int graceDays) {
		if (graceDays < 0) {
			throw new IllegalArgumentException("LH refresh grace days must not be negative");
		}
		this.collector = collector;
		this.saveService = saveService;
		this.noticeRepository = noticeRepository;
		this.refreshGracePeriod = Duration.ofDays(graceDays);
	}

	public SyncResult sync(LocalDate from, LocalDate to) {
		LocalDate publicationEnd = to == null ? LocalDate.now(SEOUL) : to;
		LocalDate publicationStart = from == null ? publicationEnd.minusDays(2) : from;
		if (publicationStart.isAfter(publicationEnd)) {
			throw new IllegalArgumentException("LH publication date range starts after it ends");
		}
		log.info("Collecting LH notices for publication dates {} to {}", publicationStart, publicationEnd);
		Map<String, RefreshTarget> targets = new LinkedHashMap<>();
		Instant cutoff = Instant.now().minus(refreshGracePeriod);
		LocalDate cutoffOn = cutoff.atZone(SEOUL).toLocalDate();
		for (Notice notice : noticeRepository.findSyncCandidates(SOURCE, cutoff, cutoffOn, publicationStart, publicationEnd)) {
			targets.put(notice.getExternalNoticeId(), new RefreshTarget(notice, false));
		}

		int failedPages = 0;
		for (String category : CATEGORIES) {
			for (int page = 1; ; page++) {
				NoticePage result;
				try {
					result = collector.fetchPage(category, page, PAGE_SIZE, publicationStart, publicationEnd);
				} catch (LhNoticeClientException exception) {
					failedPages++;
					log.warn("LH list request failed for category {} and page {}: {}", category, page, exception.getMessage());
					break;
				}
				addListTargets(targets, result.notices());
				if (result.sourceRowCount() == 0 || page * PAGE_SIZE >= result.upstreamTotalCount()) {
					break;
				}
			}
		}

		int savedNotices = 0;
		int failedNotices = 0;
		for (RefreshTarget target : targets.values()) {
			try {
				refresh(target);
				savedNotices++;
			} catch (LhNoticeClientException exception) {
				failedNotices++;
				log.warn("LH notice detail could not be collected for PAN_ID {}: {}",
						target.notice().getExternalNoticeId(), exception.getMessage());
			} catch (DataAccessException | TransactionException exception) {
				failedNotices++;
				log.warn("LH notice could not be saved for PAN_ID {}: {}",
						target.notice().getExternalNoticeId(), exception.getClass().getSimpleName());
			}
		}
		return new SyncResult(savedNotices, failedNotices, failedPages);
	}

	public SyncResult syncRecentNotices() {
		return sync(null, null);
	}

	public void refreshNotice(String panId) {
		Notice notice = noticeRepository.findBySourceAndExternalNoticeId(SOURCE, panId)
				.orElseThrow(() -> new IllegalArgumentException("No stored LH notice for PAN_ID " + panId));
		if (notice.getStatus() != NoticeStatus.PUBLISHED) {
			throw new IllegalArgumentException("LH notice is no longer published for PAN_ID " + panId);
		}
		refresh(new RefreshTarget(notice, false));
	}

	private void addListTargets(Map<String, RefreshTarget> targets, List<Notice> listedNotices) {
		if (listedNotices.isEmpty()) {
			return;
		}
		List<String> listedIds = listedNotices.stream().map(Notice::getExternalNoticeId).distinct().toList();
		Set<String> storedIds = noticeRepository.findBySourceAndExternalNoticeIdIn(SOURCE, listedIds)
				.stream().map(Notice::getExternalNoticeId).collect(Collectors.toSet());
		for (Notice notice : listedNotices) {
			String panId = notice.getExternalNoticeId();
			if (targets.containsKey(panId) || !storedIds.contains(panId)) {
				targets.put(panId, new RefreshTarget(notice, true));
			}
		}
	}

	private void refresh(RefreshTarget target) {
		Notice notice = target.notice();
		Instant fetchedAt = Instant.now();
		CollectedSchedules schedules = collector.fetchSchedules(notice);
		if (target.fromList()) {
			saveService.save(new CollectedNotice(notice, schedules));
		} else {
			saveService.refreshSchedules(notice, schedules, fetchedAt);
		}
	}

	private record RefreshTarget(Notice notice, boolean fromList) {
	}

	public record SyncResult(int savedNotices, int failedNotices, int failedPages) {
		public boolean hasFailures() {
			return failedNotices > 0 || failedPages > 0;
		}
	}
}
