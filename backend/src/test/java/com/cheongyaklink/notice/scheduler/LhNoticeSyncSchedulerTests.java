package com.cheongyaklink.notice.scheduler;

import com.cheongyaklink.notice.service.LhNoticeSyncService;
import com.cheongyaklink.notice.service.LhNoticeSyncService.SyncResult;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LhNoticeSyncSchedulerTests {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(LhNoticeSyncScheduler.class)
			.withBean(LhNoticeSyncService.class, () -> mock(LhNoticeSyncService.class));

	@Test
	void keepsTheSchedulerDisabledByDefault() {
		contextRunner.run(context -> assertThat(context).doesNotHaveBean(LhNoticeSyncScheduler.class));
	}

	@Test
	void skipsScheduledExecutionInManualMode() {
		contextRunner.withPropertyValues("cheongyak.lh.sync.scheduled.enabled=true", "cheongyak.lh.sync.run=true")
				.run(context -> assertThat(context).doesNotHaveBean(LhNoticeSyncScheduler.class));
	}

	@Test
	void registersTheDailyCronWhenEnabled() {
		contextRunner.withPropertyValues("cheongyak.lh.sync.scheduled.enabled=true").run(context -> {
			assertThat(context.getBean(ScheduledTaskHolder.class).getScheduledTasks())
					.extracting(ScheduledTask::getTask)
					.singleElement().isInstanceOfSatisfying(CronTask.class,
							task -> assertThat(task.getExpression()).isEqualTo("0 0 6 * * *"));
		});
	}

	@Test
	void invokesTheSyncServiceAgainAfterReportedFailures() {
		LhNoticeSyncService syncService = mock(LhNoticeSyncService.class);
		CountDownLatch nextRun = new CountDownLatch(1);
		when(syncService.syncRecentNotices())
				.thenReturn(new SyncResult(1, 1, 0))
				.thenAnswer(invocation -> {
					nextRun.countDown();
					return new SyncResult(2, 0, 0);
				});

		new ApplicationContextRunner().withUserConfiguration(LhNoticeSyncScheduler.class)
				.withBean(LhNoticeSyncService.class, () -> syncService)
				.withPropertyValues("cheongyak.lh.sync.scheduled.enabled=true", "cheongyak.lh.sync.scheduled.cron=*/1 * * * * *")
				.run(context -> {
					assertThat(context).hasNotFailed();
					assertThat(nextRun.await(10, TimeUnit.SECONDS)).isTrue();
				});
	}
}
