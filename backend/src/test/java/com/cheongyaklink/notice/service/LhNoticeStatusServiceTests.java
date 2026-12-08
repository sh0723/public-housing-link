package com.cheongyaklink.notice.service;

import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.enums.NoticeStatus;
import com.cheongyaklink.notice.repository.NoticeRepository;
import com.cheongyaklink.notice.service.LhNoticeCollector.ApplicationPeriod;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedSchedules;
import com.cheongyaklink.notice.service.LhNoticeStatusService.Result;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class LhNoticeStatusServiceTests {

	private static final String EVIDENCE = "https://apply.lh.or.kr/correction";
	private static final Instant SYNCED_AT = Instant.parse("2026-12-07T00:00:00Z");

	@Autowired
	private LhNoticeStatusService statuses;

	@Autowired
	private NoticeSaveService saveService;

	@Autowired
	private NoticeRepository notices;

	@Autowired
	private TransactionTemplate transactions;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void recordsCancellationOnceAndIgnoresLaterScheduleRefresh() {
		Notice original = saveNotice("cancel-test");
		try {
			assertThat(statuses.cancel("cancel-test", EVIDENCE)).isEqualTo(Result.APPLIED);
			Notice cancelled = reload("cancel-test");
			assertThat(statuses.cancel("cancel-test", "https://www.lh.or.kr/another")).isEqualTo(Result.ALREADY_APPLIED);

			saveService.refreshSchedules(original, new CollectedSchedules(List.of(),
					new ApplicationPeriod(SYNCED_AT, SYNCED_AT.plusSeconds(120))), Instant.now());

			Notice stored = reload("cancel-test");
			assertThat(stored.getStatus()).isEqualTo(NoticeStatus.CANCELLED);
			assertThat(stored.getStatusEvidenceUrl()).isEqualTo(EVIDENCE);
			assertThat(stored.getStatusConfirmedAt()).isNotNull().isEqualTo(cancelled.getStatusConfirmedAt());
			assertThat(stored.getLastSyncedAt()).isEqualTo(SYNCED_AT);
			assertThat(stored.getApplicationOpensAt()).isNull();
		} finally {
			deleteFixtures("cancel-test");
		}
	}

	@Test
	void preservesDirectReplacementChainAndRejectsConflicts() {
		saveNotice("chain-1");
		saveNotice("chain-2");
		saveNotice("chain-3");
		saveNotice("chain-unrelated");
		try {
			assertThat(statuses.replace("chain-1", "chain-2", EVIDENCE)).isEqualTo(Result.APPLIED);
			assertThat(statuses.replace("chain-2", "chain-3", EVIDENCE)).isEqualTo(Result.APPLIED);
			assertThat(statuses.replace("chain-1", "chain-2", EVIDENCE)).isEqualTo(Result.ALREADY_APPLIED);
			assertThatThrownBy(() -> statuses.replace("chain-3", "chain-1", EVIDENCE))
					.isInstanceOf(IllegalStateException.class);
			assertThatThrownBy(() -> statuses.replace("chain-unrelated", "chain-3", EVIDENCE))
					.isInstanceOf(IllegalStateException.class);
			assertThatThrownBy(() -> statuses.cancel("chain-1", EVIDENCE)).isInstanceOf(IllegalStateException.class);
			assertThat(reload("chain-unrelated").getStatus()).isEqualTo(NoticeStatus.PUBLISHED);
			transactions.executeWithoutResult(transaction -> {
				assertThat(reload("chain-1").getStatus()).isEqualTo(NoticeStatus.SUPERSEDED);
				assertThat(reload("chain-2").getSupersedesNotice().getExternalNoticeId()).isEqualTo("chain-1");
				assertThat(reload("chain-3").getSupersedesNotice().getExternalNoticeId()).isEqualTo("chain-2");
				assertThat(reload("chain-3").getStatus()).isEqualTo(NoticeStatus.PUBLISHED);
			});
		} finally {
			deleteFixtures("chain-1", "chain-2", "chain-3", "chain-unrelated");
		}
	}

	@Test
	void rejectsInvalidEvidenceAndRollsBackBothRowsOnFailure() {
		saveNotice("rollback-1");
		saveNotice("rollback-2");
		try {
			assertThatThrownBy(() -> statuses.cancel("rollback-1", "https://lh.or.kr.example.org/evidence"))
					.isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> statuses.replace("rollback-1", "rollback-1", EVIDENCE))
					.isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> statuses.replace("rollback-1", "missing", EVIDENCE))
					.isInstanceOf(IllegalArgumentException.class);
			transactions.executeWithoutResult(transaction -> {
				statuses.replace("rollback-1", "rollback-2", EVIDENCE);
				notices.flush();
				transaction.setRollbackOnly();
			});
			assertThat(reload("rollback-1").getStatus()).isEqualTo(NoticeStatus.PUBLISHED);
			assertThat(reload("rollback-1").getStatusEvidenceUrl()).isNull();
			assertThat(reload("rollback-2").getSupersedesNotice()).isNull();
		} finally {
			deleteFixtures("rollback-1", "rollback-2");
		}
	}

	@Test
	void concurrentReplacementCommandsCanApplyOnlyOneDirectSuccessor() throws Exception {
		saveNotice("race-original");
		saveNotice("race-1");
		saveNotice("race-2");
		CountDownLatch start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> replaceAfter(start, "race-1"));
			var second = executor.submit(() -> replaceAfter(start, "race-2"));
			start.countDown();
			assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(true, false);
			assertThat(reload("race-original").getStatus()).isEqualTo(NoticeStatus.SUPERSEDED);
			assertThat(reload("race-1").getSupersedesNotice() != null)
					.isNotEqualTo(reload("race-2").getSupersedesNotice() != null);
		} finally {
			deleteFixtures("race-original", "race-1", "race-2");
		}
	}

	private boolean replaceAfter(CountDownLatch start, String replacement) throws InterruptedException {
		assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
		try {
			return statuses.replace("race-original", replacement, EVIDENCE) == Result.APPLIED;
		} catch (IllegalStateException exception) {
			assertThat(exception).hasMessageContaining("Conflicting status for PAN_ID race-original");
			return false;
		}
	}

	private Notice saveNotice(String panId) {
		return notices.save(new Notice("LH", panId, Map.of(), "LH", "HAPPY_HOUSING", panId,
				LocalDate.of(2026, 12, 7), "https://apply.lh.or.kr/" + panId, NoticeStatus.PUBLISHED, SYNCED_AT));
	}

	private Notice reload(String panId) {
		return notices.findBySourceAndExternalNoticeId("LH", panId).orElseThrow();
	}

	private void deleteFixtures(String... panIds) {
		transactions.executeWithoutResult(transaction -> {
			for (String panId : panIds) {
				jdbc.update("update notices set supersedes_notice_id = null where source = 'LH' and external_notice_id = ?",
						panId);
			}
			for (String panId : panIds) {
				jdbc.update("delete from notices where source = 'LH' and external_notice_id = ?", panId);
			}
		});
	}
}
