package com.cheongyaklink.notice.runner;

import com.cheongyaklink.notice.service.LhNoticeSyncService;
import com.cheongyaklink.notice.service.LhNoticeSyncService.SyncResult;
import java.time.LocalDate;
import java.time.ZoneId;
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
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	private final LhNoticeSyncService syncService;
	private final String from;
	private final String to;

	LhNoticeSyncRunner(LhNoticeSyncService syncService,
			@Value("${cheongyak.lh.sync.from:}") String from, @Value("${cheongyak.lh.sync.to:}") String to) {
		this.syncService = syncService;
		this.from = from;
		this.to = to;
	}

	@Override
	public void run(ApplicationArguments arguments) {
		LocalDate publicationEnd = to.isBlank() ? LocalDate.now(SEOUL) : LocalDate.parse(to);
		LocalDate publicationStart = from.isBlank() ? publicationEnd.minusDays(6) : LocalDate.parse(from);
		log.info("Starting manual LH notice sync for publication dates {} to {}", publicationStart, publicationEnd);
		SyncResult result = syncService.sync(publicationStart, publicationEnd);
		log.info("Manual LH notice sync finished. Saved notices: {}, failed notices: {}, failed list pages: {}",
				result.savedNotices(), result.failedNotices(), result.failedPages());
		if (result.failedNotices() > 0 || result.failedPages() > 0) {
			throw new IllegalStateException("Manual LH notice sync completed with failures. See the summary above.");
		}
	}
}
