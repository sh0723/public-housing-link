package com.cheongyaklink.notice.service;

import com.cheongyaklink.client.dto.LhNoticeDetailResponse;
import com.cheongyaklink.client.dto.LhNoticeDetailResponse.ReceptionOffice;
import com.cheongyaklink.client.dto.LhNoticeDetailResponse.Schedule;
import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.domain.SupplyTrack;
import com.cheongyaklink.notice.service.LhNoticeCollector.ApplicationPeriod;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LhLandlordScheduleParser {

	private static final String SCHEDULE_SOURCE = "LH_DETAIL_API_RECEPTION_GUIDE";
	private static final String PRIORITY = "우선공급";
	private static final String GENERAL = "일반공급";
	private static final Pattern SECTION = Pattern.compile("\\[([^\\[\\]]+)\\]([^\\[]*)");
	private static final Pattern DATE_RANGE = Pattern.compile(
			"(?<![\\d.])(\\d{1,2})\\.(\\d{1,2})\\s*[~～]\\s*(?:(\\d{1,2})\\.)?(\\d{1,2})(?![\\d.])");

	private LhLandlordScheduleParser() {
	}

	static boolean isFromReceptionGuide(SupplyTrack track) {
		return SCHEDULE_SOURCE.equals(track.getScheduleSource());
	}

	static Optional<List<SupplyTrack>> collect(Notice notice, LhNoticeDetailResponse detail) {
		List<Schedule> schedules = detail.schedules().stream().distinct().toList();
		if (schedules.size() != 1) {
			return Optional.empty();
		}
		Schedule schedule = schedules.getFirst();
		if (!compact(schedule.trackName()).isEmpty() || !compact(schedule.complexName()).isEmpty()) {
			return Optional.empty();
		}
		if (detail.receptionOffices().stream().noneMatch(office ->
				!sections(office, PRIORITY).isEmpty() || !sections(office, GENERAL).isEmpty())) {
			return Optional.empty();
		}

		List<SupplyTrack> tracks = new ArrayList<>();
		List<DateRange> priorityPeriods = detail.receptionOffices().stream()
				.filter(office -> !sections(office, PRIORITY).isEmpty())
				.map(LhLandlordScheduleParser::priorityPeriod).distinct().toList();
		if (priorityPeriods.size() == 1 && priorityPeriods.getFirst() != null) {
			DateRange dates = priorityPeriods.getFirst();
			SupplyTrack priority = new SupplyTrack(notice, "LH:" + PRIORITY + ":", PRIORITY,
					null, null, "VISIT", SCHEDULE_SOURCE);
			priority.updateApplicationDates(dates.start(), dates.end());
			tracks.add(priority);
		}

		ApplicationPeriod period = LhNoticeCollector.parseExactPeriod(schedule.applicationPeriod(), "", "");
		if (period.opensAt() != null) {
			DateRange dates = new DateRange(period.opensAt().atZone(LhNoticeCollector.LH_TIME_ZONE).toLocalDate(),
					period.closesAt().atZone(LhNoticeCollector.LH_TIME_ZONE).toLocalDate());
			if (matchesGeneralInstructions(detail.receptionOffices(), dates)) {
				SupplyTrack general = new SupplyTrack(notice, "LH:" + GENERAL + ":", GENERAL,
						period.opensAt(), period.closesAt(), "ONLINE", SCHEDULE_SOURCE);
				if (isConditional(detail)) {
					general.requireApplicationConfirmation();
				}
				tracks.add(general);
			}
		}
		return Optional.of(List.copyOf(tracks));
	}

	private static DateRange priorityPeriod(ReceptionOffice office) {
		LocalDate start = LhNoticeCollector.parseDate(office.operatingStart());
		LocalDate end = LhNoticeCollector.parseDate(office.operatingEnd());
		if (start == null || end == null || start.isAfter(end)) {
			return null;
		}
		DateRange dates = new DateRange(start, end);
		return sections(office, PRIORITY).stream().allMatch(section ->
				(compact(section).contains("현장접수") || compact(section).contains("방문접수"))
						&& matchesRange(section, dates)) ? dates : null;
	}

	private static boolean matchesGeneralInstructions(List<ReceptionOffice> offices, DateRange dates) {
		List<String> sections = offices.stream().flatMap(office -> sections(office, GENERAL).stream()).toList();
		return !sections.isEmpty() && sections.stream().allMatch(section ->
				(compact(section).contains("온라인") || compact(section).contains("인터넷"))
						&& matchesRange(section, dates));
	}

	private static List<String> sections(ReceptionOffice office, String label) {
		return SECTION.matcher(Objects.toString(office.instructions(), "")).results()
				.filter(match -> compact(match.group(1)).equals(label)).map(match -> match.group(2)).toList();
	}

	private static boolean matchesRange(String section, DateRange dates) {
		Matcher matcher = DATE_RANGE.matcher(section);
		if (!matcher.find()) {
			return false;
		}
		int startMonth = Integer.parseInt(matcher.group(1));
		int startDay = Integer.parseInt(matcher.group(2));
		int endMonth = matcher.group(3) == null ? startMonth : Integer.parseInt(matcher.group(3));
		int endDay = Integer.parseInt(matcher.group(4));
		return dates.start().getMonthValue() == startMonth && dates.start().getDayOfMonth() == startDay
				&& dates.end().getMonthValue() == endMonth && dates.end().getDayOfMonth() == endDay
				&& !matcher.find();
	}

	private static boolean isConditional(LhNoticeDetailResponse detail) {
		return detail.notes().stream().map(note -> compact(note.cautions())).anyMatch(caution ->
				caution.contains(PRIORITY) && (caution.contains(GENERAL) || caution.contains("일반모집"))
						&& (caution.contains("받지아니") || caution.contains("받지않")
								|| caution.contains("접수여부") || caution.contains("접수하지않")));
	}

	private static String compact(String text) {
		return Objects.toString(text, "").replaceAll("\\s+", "");
	}

	private record DateRange(LocalDate start, LocalDate end) {
	}
}
