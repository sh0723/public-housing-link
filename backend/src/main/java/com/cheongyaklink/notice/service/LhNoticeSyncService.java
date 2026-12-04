package com.cheongyaklink.notice.service;

import com.cheongyaklink.client.LhNoticeClientException;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedNotice;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedPage;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

@Service
public class LhNoticeSyncService {

	private static final Logger log = LoggerFactory.getLogger(LhNoticeSyncService.class);
	private static final List<String> CATEGORIES = List.of("05", "06", "13");
	private static final int PAGE_SIZE = 50;

	private final LhNoticeCollector collector;
	private final NoticeSaveService saveService;

	public LhNoticeSyncService(LhNoticeCollector collector, NoticeSaveService saveService) {
		this.collector = collector;
		this.saveService = saveService;
	}

	public SyncResult sync(LocalDate from, LocalDate to) {
		if (from.isAfter(to)) {
			throw new IllegalArgumentException("LH publication date range starts after it ends");
		}
		int savedNotices = 0;
		int failedNotices = 0;
		int failedPages = 0;
		for (String category : CATEGORIES) {
			for (int page = 1; ; page++) {
				CollectedPage collected;
				try {
					collected = collector.collectPage(category, page, PAGE_SIZE, from, to);
				} catch (LhNoticeClientException exception) {
					failedPages++;
					log.warn("LH list request failed for category {} and page {}: {}", category, page, exception.getMessage());
					break;
				}
				failedNotices += collected.failedDetails();
				for (CollectedNotice notice : collected.notices()) {
					try {
						saveService.save(notice);
						savedNotices++;
					} catch (DataAccessException | TransactionException exception) {
						failedNotices++;
						log.warn("LH notice could not be saved for PAN_ID {}: {}",
								notice.notice().getExternalNoticeId(), exception.getClass().getSimpleName());
					}
				}
				if (collected.sourceRowCount() == 0 || page * PAGE_SIZE >= collected.upstreamTotalCount()) {
					break;
				}
			}
		}
		return new SyncResult(savedNotices, failedNotices, failedPages);
	}

	public record SyncResult(int savedNotices, int failedNotices, int failedPages) {
	}
}
