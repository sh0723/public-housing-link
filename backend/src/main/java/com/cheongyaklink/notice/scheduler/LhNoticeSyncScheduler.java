package com.cheongyaklink.notice.scheduler;

import com.cheongyaklink.notice.service.LhNoticeSyncService;
import com.cheongyaklink.notice.service.LhNoticeSyncService.SyncResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "cheongyak.lh.sync.scheduled.enabled", havingValue = "true")
@ConditionalOnProperty(name = "cheongyak.lh.sync.run", havingValue = "false", matchIfMissing = true)
class LhNoticeSyncScheduler {

	private static final Logger log = LoggerFactory.getLogger(LhNoticeSyncScheduler.class);

	private final LhNoticeSyncService syncService;

	LhNoticeSyncScheduler(LhNoticeSyncService syncService) {
		this.syncService = syncService;
	}

	@Scheduled(cron = "${cheongyak.lh.sync.scheduled.cron:0 0 6 * * *}", zone = LhNoticeSyncService.TIME_ZONE)
	void syncNotices() {
		log.info("Starting scheduled LH notice sync");
		SyncResult result = syncService.syncRecentNotices();
		log.atLevel(result.hasFailures() ? Level.WARN : Level.INFO)
				.log("Scheduled LH notice sync finished. Saved notices: {}, failed notices: {}, failed list pages: {}",
						result.savedNotices(), result.failedNotices(), result.failedPages());
	}
}
