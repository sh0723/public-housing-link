package com.cheongyaklink.notice;

import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.enums.NoticeStatus;
import com.cheongyaklink.notice.repository.NoticeRepository;
import com.cheongyaklink.notice.service.LhNoticeStatusService;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class NoticeListTests {

	private static final String YOUTH_RENTAL = "YOUTH_PURCHASE_RENTAL";
	private static final LocalDate PUBLISHED_ON = LocalDate.of(2026, 12, 1);
	private static final String OFFICIAL_URL = "https://example.org/notice";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private NoticeRepository notices;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private LhNoticeStatusService noticeStatus;

	@Test
	void paginatesOpenNoticesAndKeepsAllTheirTracks() throws Exception {
		Instant now = Instant.now();
		Instant yesterday = now.minus(1, ChronoUnit.DAYS);
		Instant tomorrow = now.plus(1, ChronoUnit.DAYS);
		Instant nextWeek = now.plus(7, ChronoUnit.DAYS);

		Notice earlierId = saveNotice("earlier-id", YOUTH_RENTAL, NoticeStatus.PUBLISHED, PUBLISHED_ON, now);
		Notice first = saveNotice("first", YOUTH_RENTAL, NoticeStatus.PUBLISHED, PUBLISHED_ON, now);
		Notice laterIdButOlderDate = saveNotice("older-date", YOUTH_RENTAL, NoticeStatus.PUBLISHED,
				PUBLISHED_ON.minusDays(1), now);
		Notice cancelled = saveNotice("cancelled", YOUTH_RENTAL, NoticeStatus.CANCELLED, PUBLISHED_ON, now);
		Notice superseded = saveNotice("superseded", YOUTH_RENTAL, NoticeStatus.SUPERSEDED, PUBLISHED_ON, now);
		Notice otherProgram = saveNotice("other-program", "HAPPY_HOUSING", NoticeStatus.PUBLISHED, PUBLISHED_ON, now);
		Notice upcoming = saveNotice("upcoming", YOUTH_RENTAL, NoticeStatus.PUBLISHED, PUBLISHED_ON, now);
		saveTrack(laterIdButOlderDate, "open", yesterday, tomorrow);
		saveTrack(earlierId, "open", yesterday, tomorrow);
		saveTrack(first, "open", yesterday, tomorrow);
		saveTrack(first, "upcoming", tomorrow, nextWeek);
		saveTrack(cancelled, "cancelled", yesterday, tomorrow);
		saveTrack(superseded, "superseded", yesterday, tomorrow);
		saveTrack(otherProgram, "open", yesterday, tomorrow);
		saveTrack(upcoming, "upcoming", tomorrow, nextWeek);

		mvc.perform(get("/api/notices").param("housingProgram", YOUTH_RENTAL)
				.param("openOnly", "true").param("size", "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.totalPages").value(3))
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].title").value("first"))
				.andExpect(jsonPath("$.items[0].officialNoticeUrl").value(OFFICIAL_URL))
				.andExpect(jsonPath("$.items[0].supplyTracks.length()").value(2))
				.andExpect(jsonPath("$.items[0].supplyTracks[0].applicationStatus").value("OPEN"))
				.andExpect(jsonPath("$.items[0].supplyTracks[1].applicationStatus").value("UPCOMING"));

		mvc.perform(get("/api/notices").param("housingProgram", YOUTH_RENTAL)
				.param("openOnly", "true").param("page", "1").param("size", "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].title").value("earlier-id"));
	}

	@Test
	void filtersByCommonPeriodOnlyWhenThereIsNoConfirmedTrackPeriod() throws Exception {
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		Instant yesterday = now.minus(1, ChronoUnit.DAYS);
		Instant tomorrow = now.plus(1, ChronoUnit.DAYS);
		Notice commonOnly = saveNotice("common-only", YOUTH_RENTAL, NoticeStatus.PUBLISHED, PUBLISHED_ON, now);
		commonOnly.updateApplicationSchedule(yesterday, tomorrow);
		Notice unconfirmedTrack = saveNotice("unconfirmed-track", YOUTH_RENTAL, NoticeStatus.PUBLISHED, PUBLISHED_ON, now);
		unconfirmedTrack.updateApplicationSchedule(yesterday, tomorrow);
		saveTrack(unconfirmedTrack, "unknown", null, null);
		Notice closedTrack = saveNotice("closed-track", YOUTH_RENTAL, NoticeStatus.PUBLISHED, PUBLISHED_ON, now);
		closedTrack.updateApplicationSchedule(yesterday, tomorrow);
		saveTrack(closedTrack, "closed", yesterday.minus(1, ChronoUnit.DAYS), yesterday);
		Notice cancelled = saveNotice("cancelled-common", YOUTH_RENTAL, NoticeStatus.CANCELLED, PUBLISHED_ON, now);
		cancelled.updateApplicationSchedule(yesterday, tomorrow);

		mvc.perform(get("/api/notices").param("housingProgram", YOUTH_RENTAL).param("openOnly", "true"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.items[*].title", containsInAnyOrder("common-only", "unconfirmed-track")))
				.andExpect(jsonPath("$.items[*].applicationSchedule.opensAt",
						containsInAnyOrder(yesterday.toString(), yesterday.toString())))
				.andExpect(jsonPath("$.items[*].applicationSchedule.applicationStatus", containsInAnyOrder("OPEN", "OPEN")));
	}

	@Test
	void returnsDateOnlySchedulesWithoutTreatingThemAsOpen() throws Exception {
		Instant now = Instant.now();
		LocalDate today = now.atZone(ZoneId.of("Asia/Seoul")).toLocalDate();
		Notice notice = saveNotice("date-only", YOUTH_RENTAL, NoticeStatus.PUBLISHED, PUBLISHED_ON, now);
		notice.updateApplicationDates(today.minusDays(1), today.plusDays(1));
		saveTrack(notice, "named date-only track", null, null);
		jdbc.update("update supply_tracks set opens_on = ?, closes_on = ? where notice_id = ?",
				today, today, notice.getId());

		mvc.perform(get("/api/notices").param("housingProgram", YOUTH_RENTAL))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].applicationSchedule.opensAt").value(nullValue()))
				.andExpect(jsonPath("$.items[0].applicationSchedule.closesAt").value(nullValue()))
				.andExpect(jsonPath("$.items[0].applicationSchedule.opensOn").value(today.minusDays(1).toString()))
				.andExpect(jsonPath("$.items[0].applicationSchedule.closesOn").value(today.plusDays(1).toString()))
				.andExpect(jsonPath("$.items[0].applicationSchedule.applicationStatus").value("NEEDS_CONFIRMATION"))
				.andExpect(jsonPath("$.items[0].supplyTracks[0].opensOn").value(today.toString()))
				.andExpect(jsonPath("$.items[0].supplyTracks[0].closesOn").value(today.toString()))
				.andExpect(jsonPath("$.items[0].supplyTracks[0].applicationStatus").value("NEEDS_CONFIRMATION"));

		mvc.perform(get("/api/notices").param("housingProgram", YOUTH_RENTAL).param("openOnly", "true"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));
	}

	@Test
	void excludesConditionalTracksAndTheirCommonScheduleFromTheOpenFilter() throws Exception {
		Instant now = Instant.now();
		Instant opensAt = now.minus(1, ChronoUnit.DAYS);
		Instant closesAt = now.plus(1, ChronoUnit.DAYS);
		String program = "LANDLORD_RENTAL";
		Notice notice = saveNotice("conditional", program, NoticeStatus.PUBLISHED, PUBLISHED_ON, now);
		notice.updateApplicationSchedule(opensAt, closesAt);
		saveTrack(notice, "일반공급", opensAt, closesAt);
		jdbc.update("""
				update supply_tracks set application_availability = 'CONDITIONAL',
				  application_url = 'https://apply.lh.or.kr/application', application_url_type = 'DIRECT'
				where notice_id = ?
				""", notice.getId());

		mvc.perform(get("/api/notices").param("housingProgram", program))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].supplyTracks[0].applicationAvailability").value("CONDITIONAL"))
				.andExpect(jsonPath("$.items[0].supplyTracks[0].applicationStatus").value("NEEDS_CONFIRMATION"))
				.andExpect(jsonPath("$.items[0].supplyTracks[0].applicationUrl").value(nullValue()));
		mvc.perform(get("/api/notices").param("housingProgram", program).param("openOnly", "true"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));
	}

	@Test
	void returnsAnEmptyPageWithDefaults() throws Exception {
		mvc.perform(get("/api/notices"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(0))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(20))
				.andExpect(jsonPath("$.totalElements").value(0));
	}

	@Test
	void hidesOldApplicationInformationAfterStatusTransitions() throws Exception {
		Instant now = Instant.now();
		Instant opensAt = now.minus(1, ChronoUnit.DAYS);
		Instant closesAt = now.plus(1, ChronoUnit.DAYS);
		Notice cancelled = saveLhNotice("cancelled", now);
		cancelled.updateApplicationSchedule(opensAt, closesAt);
		Notice original = saveLhNotice("original", now);
		saveTrack(original, "open", opensAt, closesAt);
		Notice replacement = saveLhNotice("replacement", now);
		saveTrack(replacement, "open", opensAt, closesAt);
		jdbc.update("update supply_tracks set application_url = ?, application_url_type = 'DIRECT' where notice_id in (?, ?)",
				"https://apply.lh.or.kr/application", original.getId(), replacement.getId());

		noticeStatus.cancel("cancelled", "https://apply.lh.or.kr/cancellation");
		noticeStatus.replace("original", "replacement", "https://apply.lh.or.kr/correction");

		mvc.perform(get("/api/notices").param("openOnly", "true"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].title", containsInAnyOrder("replacement")))
				.andExpect(jsonPath("$.items[0].supplyTracks[0].applicationUrl").value("https://apply.lh.or.kr/application"));

		mvc.perform(get("/api/notices"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(3))
				.andExpect(jsonPath("$.items[1].status").value("SUPERSEDED"))
				.andExpect(jsonPath("$.items[1].officialNoticeUrl").value(OFFICIAL_URL))
				.andExpect(jsonPath("$.items[1].supplyTracks").isEmpty())
				.andExpect(jsonPath("$.items[2].status").value("CANCELLED"))
				.andExpect(jsonPath("$.items[2].officialNoticeUrl").value(OFFICIAL_URL))
				.andExpect(jsonPath("$.items[2].applicationSchedule").value(nullValue()));
	}

	@ParameterizedTest
	@CsvSource({"page,-1", "page,2147483647", "size,0", "size,101", "size,invalid", "openOnly,invalid"})
	void rejectsInvalidQueryParameters(String parameter, String value) throws Exception {
		mvc.perform(get("/api/notices").param(parameter, value)).andExpect(status().isBadRequest());
	}

	private Notice saveNotice(String title, String housingProgram, NoticeStatus status, LocalDate publishedOn,
			Instant now) {
		return notices.save(new Notice("TEST", title, Map.of(), "LH", housingProgram, title, publishedOn,
				OFFICIAL_URL, status, now));
	}

	private Notice saveLhNotice(String title, Instant now) {
		return notices.save(new Notice("LH", title, Map.of(), "LH", YOUTH_RENTAL, title, PUBLISHED_ON,
				OFFICIAL_URL, NoticeStatus.PUBLISHED, now));
	}

	private void saveTrack(Notice notice, String trackName, Instant opensAt, Instant closesAt) {
		jdbc.update("""
				insert into supply_tracks (notice_id, track_key, track_name, opens_at, closes_at)
				values (?, ?, ?, ?, ?)
				""", notice.getId(), trackName, trackName, opensAt == null ? null : Timestamp.from(opensAt),
				closesAt == null ? null : Timestamp.from(closesAt));
	}
}
