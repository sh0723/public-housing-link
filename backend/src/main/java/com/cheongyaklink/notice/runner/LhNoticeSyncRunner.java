package com.cheongyaklink.notice.runner;

import com.cheongyaklink.notice.service.LhNoticeStatusService;
import com.cheongyaklink.notice.service.LhNoticeStatusService.Result;
import com.cheongyaklink.notice.service.LhNoticeSyncService;
import com.cheongyaklink.notice.service.LhNoticeSyncService.SyncResult;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("local")
@ConditionalOnProperty(name = "cheongyak.lh.sync.run", havingValue = "true")
class LhNoticeSyncRunner implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(LhNoticeSyncRunner.class);

	private final LhNoticeSyncService syncService;
	private final LhNoticeStatusService statusService;
	private final String from;
	private final String to;
	private final String panId;
	private final String noticeAction;
	private final String replacementPanId;
	private final String evidenceUrl;

	LhNoticeSyncRunner(LhNoticeSyncService syncService, LhNoticeStatusService statusService,
			@Value("${cheongyak.lh.sync.from:}") String from, @Value("${cheongyak.lh.sync.to:}") String to,
			@Value("${cheongyak.lh.sync.pan-id:}") String panId,
			@Value("${cheongyak.lh.sync.notice-action:}") String noticeAction,
			@Value("${cheongyak.lh.sync.replacement-pan-id:}") String replacementPanId,
			@Value("${cheongyak.lh.sync.evidence-url:}") String evidenceUrl) {
		this.syncService = syncService;
		this.statusService = statusService;
		this.from = from;
		this.to = to;
		this.panId = panId;
		this.noticeAction = noticeAction.strip();
		this.replacementPanId = replacementPanId.strip();
		this.evidenceUrl = evidenceUrl.strip();
	}

	@Override
	public void run(ApplicationArguments arguments) {
		if (!noticeAction.isBlank() || !replacementPanId.isBlank() || !evidenceUrl.isBlank()) {
			applyNoticeStatus();
			return;
		}
		if (!panId.isBlank()) {
			String requestedPanId = panId.strip();
			syncService.refreshNotice(requestedPanId);
			log.info("Finished manual LH notice refresh for PAN_ID {}", requestedPanId);
			return;
		}
		LocalDate publicationStart = from.isBlank() ? null : LocalDate.parse(from);
		LocalDate publicationEnd = to.isBlank() ? null : LocalDate.parse(to);
		SyncResult result = syncService.sync(publicationStart, publicationEnd);
		log.info("Manual LH notice sync finished. Saved notices: {}, failed notices: {}, failed list pages: {}",
				result.savedNotices(), result.failedNotices(), result.failedPages());
		if (result.hasFailures()) {
			throw new IllegalStateException("Manual LH notice sync completed with failures. See the summary above.");
		}
	}

	private void applyNoticeStatus() {
		if (!from.isBlank() || !to.isBlank()) {
			throw new IllegalArgumentException("Notice status commands cannot be combined with a date range");
		}
		String target = panId.strip();
		try {
			Result result = switch (noticeAction) {
				case "cancel" -> {
					if (!replacementPanId.isBlank()) {
						throw new IllegalArgumentException("Cancellation does not take a replacement PAN_ID");
					}
					yield statusService.cancel(target, evidenceUrl);
				}
				case "replace" -> statusService.replace(target, replacementPanId, evidenceUrl);
				default -> throw new IllegalArgumentException("LH notice action must be cancel or replace");
			};
			log.info("LH notice action {} for PAN_ID {} finished with {}", noticeAction, target, result);
		} catch (IllegalArgumentException | IllegalStateException exception) {
			log.warn("LH notice action for PAN_ID {} rejected: {}", target, exception.getMessage());
			throw exception;
		}
	}
}
