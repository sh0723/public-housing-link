package com.cheongyaklink.notice.service;

import com.cheongyaklink.client.LhNoticeClient;
import com.cheongyaklink.client.dto.LhNoticeDetailResponse;
import com.cheongyaklink.client.dto.LhNoticeDetailResponse.Schedule;
import com.cheongyaklink.client.dto.LhNoticeListResponse;
import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.domain.SupplyTrack;
import com.cheongyaklink.notice.enums.HousingProgram;
import com.cheongyaklink.notice.enums.NoticeStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class LhNoticeCollector {

	static final ZoneId LH_TIME_ZONE = ZoneId.of("Asia/Seoul");
	private static final DateTimeFormatter LH_DATE = DateTimeFormatter.ofPattern("uuuu.MM.dd")
			.withResolverStyle(ResolverStyle.STRICT);
	private static final DateTimeFormatter LH_DATE_TIME = DateTimeFormatter.ofPattern("uuuu.MM.dd H:mm[:ss]")
			.withResolverStyle(ResolverStyle.STRICT);
	private static final Set<String> PUBLISHED_STATES = Set.of("공고중", "접수중", "접수마감", "상담요청", "정정공고중");

	private final LhNoticeClient client;

	public LhNoticeCollector(LhNoticeClient client) {
		this.client = client;
	}

	public NoticePage fetchPage(String category, int page, int size, LocalDate from, LocalDate to) {
		Instant fetchedAt = Instant.now();
		LhNoticeListResponse response = client.fetchPage(category, page, size, from, to);
		List<Notice> notices = response.items().stream().map(item -> toNotice(item, fetchedAt))
				.filter(Objects::nonNull).toList();
		return new NoticePage(notices, response.totalCount(), response.items().size());
	}

	public CollectedSchedules fetchSchedules(Notice notice) {
		LhNoticeDetailResponse detail = client.fetchDetail(notice.getExternalNoticeId(), notice.getSourceDetailKeys());
		if (HousingProgram.LANDLORD_RENTAL.name().equals(notice.getHousingProgram())) {
			return LhLandlordScheduleParser.collect(notice, detail)
					.map(tracks -> new CollectedSchedules(tracks, ApplicationPeriod.UNKNOWN, true))
					.orElseGet(() -> toSchedules(notice, detail.schedules()));
		}
		return toSchedules(notice, detail.schedules());
	}

	private Notice toNotice(LhNoticeListResponse.Item item, Instant fetchedAt) {
		HousingProgram program = housingProgram(item);
		String id = clean(item.externalNoticeId());
		String title = clean(item.title());
		String officialUrl = clean(item.officialNoticeUrl());
		LocalDate publishedOn = parseDate(item.publishedOn());
		// LH can list a withdrawal bulletin as closed. It is evidence about the original notice.
		if (program == null || id.isEmpty() || title.isEmpty() || compact(title).startsWith("[취소공고]") || publishedOn == null
				|| !LhNoticeUrl.isOfficial(officialUrl) || !PUBLISHED_STATES.contains(compact(item.status()))) {
			return null;
		}
		return new Notice("LH", id, item.detailCodes(), "한국토지주택공사", program.name(), title, publishedOn,
				officialUrl, NoticeStatus.PUBLISHED, fetchedAt);
	}

	private HousingProgram housingProgram(LhNoticeListResponse.Item item) {
		String supplyCode = clean(item.supplyInfoCode());
		String typeName = compact(item.typeName());
		return switch (clean(item.categoryCode())) {
			case "05" -> supplyCode.equals("050")
					&& (typeName.contains("공공분양") || compact(item.title()).contains("공공분양"))
					? HousingProgram.PUBLIC_SALE : null;
			case "06" -> supplyCode.equals("063") || typeName.equals("행복주택")
					? HousingProgram.HAPPY_HOUSING : rentalProgram(clean(item.typeCode()));
			case "13" -> welfareProgram(supplyCode);
			default -> null;
		};
	}

	// National, permanent and integrated rentals share SPL_INF_TP_CD 062, so the rental type code tells them apart.
	private HousingProgram rentalProgram(String typeCode) {
		return switch (typeCode) {
			case "07" -> HousingProgram.NATIONAL_RENTAL;
			case "08", "52" -> HousingProgram.PUBLIC_RENTAL;
			case "09" -> HousingProgram.PERMANENT_RENTAL;
			case "48" -> HousingProgram.INTEGRATED_PUBLIC_RENTAL;
			default -> null;
		};
	}

	private HousingProgram welfareProgram(String supplyCode) {
		return switch (supplyCode) {
			case "131", "1315" -> HousingProgram.YOUTH_PURCHASE_RENTAL;
			case "130" -> HousingProgram.YOUTH_NEWLYWED_PURCHASE_RENTAL;
			case "132" -> HousingProgram.NEWLYWED_PURCHASE_RENTAL;
			case "133" -> HousingProgram.LANDLORD_RENTAL;
			case "134" -> HousingProgram.DORMITORY_YOUTH_HOUSING;
			case "135", "136" -> HousingProgram.GENERAL_PURCHASE_RENTAL;
			case "141" -> HousingProgram.MULTI_CHILD_PURCHASE_RENTAL;
			case "142" -> HousingProgram.SENIOR_PURCHASE_RENTAL;
			case "144" -> HousingProgram.DEUNDEUN_JEONSE;
			default -> null;
		};
	}

	private CollectedSchedules toSchedules(Notice notice, List<Schedule> schedules) {
		Map<String, SupplyTrack> tracks = new LinkedHashMap<>();
		Set<String> ambiguousKeys = new HashSet<>();
		Set<ApplicationPeriod> commonPeriods = new HashSet<>();
		for (Schedule schedule : schedules) {
			String target = clean(schedule.trackName());
			String complex = clean(schedule.complexName());
			if (target.isEmpty() && complex.isEmpty()) {
				commonPeriods.add(parsePeriod(schedule));
				continue;
			}
			String key = "LH:" + compact(target) + ":" + compact(complex);
			String name = target.isEmpty() ? complex : target;
			if (!target.isEmpty() && !complex.isEmpty()) {
				name = target + " (" + complex + ")";
			}
			if (key.length() > 255 || name.length() > 255) {
				continue;
			}
			ApplicationPeriod period = parsePeriod(schedule);
			SupplyTrack track = new SupplyTrack(notice, key, name, period.opensAt(), period.closesAt(),
					applicationMethod(schedule.applicationMethod()), period.equals(ApplicationPeriod.UNKNOWN) ? null : "LH_DETAIL_API");
			track.updateApplicationDates(period.opensOn(), period.closesOn());
			SupplyTrack previous = tracks.putIfAbsent(key, track);
			if (previous != null && !sameSchedule(previous, track)) {
				ambiguousKeys.add(key);
			}
		}
		ambiguousKeys.forEach(tracks::remove);
		ApplicationPeriod commonPeriod = commonPeriods.size() == 1
				? commonPeriods.iterator().next() : ApplicationPeriod.UNKNOWN;
		return new CollectedSchedules(List.copyOf(tracks.values()), commonPeriod);
	}

	private ApplicationPeriod parsePeriod(Schedule schedule) {
		String period = clean(schedule.applicationPeriod());
		if (period.isEmpty() || period.equals("~")) {
			LocalDate opensOn = parseDate(schedule.applicationStart());
			LocalDate closesOn = parseDate(schedule.applicationEnd());
			if (opensOn != null && closesOn != null && !opensOn.isAfter(closesOn)) {
				return new ApplicationPeriod(null, null, opensOn, closesOn);
			}
		}
		return parseExactPeriod(period, schedule.applicationStart(), schedule.applicationEnd());
	}

	static ApplicationPeriod parseExactPeriod(String period, String start, String end) {
		period = clean(period);
		String[] bounds = period.isEmpty() ? new String[] {start, end} : period.split("~", -1);
		if (bounds.length != 2) {
			return ApplicationPeriod.UNKNOWN;
		}
		try {
			LocalDateTime opens = LocalDateTime.parse(clean(bounds[0]), LH_DATE_TIME);
			LocalDateTime closes = LocalDateTime.parse(clean(bounds[1]), LH_DATE_TIME);
			if (opens.isBefore(closes) && matchesDate(opens, start) && matchesDate(closes, end)) {
				return new ApplicationPeriod(opens.atZone(LH_TIME_ZONE).toInstant(), closes.atZone(LH_TIME_ZONE).toInstant());
			}
		} catch (DateTimeParseException exception) {
			return ApplicationPeriod.UNKNOWN;
		}
		return ApplicationPeriod.UNKNOWN;
	}

	private static boolean matchesDate(LocalDateTime dateTime, String documentedDate) {
		String date = clean(documentedDate);
		return date.isEmpty() || dateTime.toLocalDate().equals(parseDate(date.split("\\s+", 2)[0]));
	}

	private boolean sameSchedule(SupplyTrack previous, SupplyTrack current) {
		return Objects.equals(previous.getOpensAt(), current.getOpensAt())
				&& Objects.equals(previous.getClosesAt(), current.getClosesAt())
				&& Objects.equals(previous.getOpensOn(), current.getOpensOn())
				&& Objects.equals(previous.getClosesOn(), current.getClosesOn())
				&& Objects.equals(previous.getApplicationMethod(), current.getApplicationMethod());
	}

	private String applicationMethod(String method) {
		return switch (compact(method)) {
			case "인터넷접수", "온라인접수" -> "ONLINE";
			case "현장접수", "방문접수" -> "VISIT";
			case "우편접수" -> "MAIL";
			default -> null;
		};
	}

	static LocalDate parseDate(String value) {
		String date = clean(value);
		try {
			DateTimeFormatter format = date.contains(".") ? LH_DATE : DateTimeFormatter.BASIC_ISO_DATE;
			return LocalDate.parse(date, format);
		} catch (DateTimeParseException exception) {
			return null;
		}
	}

	private static String clean(String value) {
		return value == null ? "" : value.strip();
	}

	private static String compact(String value) {
		return clean(value).replaceAll("\\s+", "");
	}

	public record NoticePage(List<Notice> notices, int upstreamTotalCount, int sourceRowCount) {
	}

	public record CollectedNotice(Notice notice, CollectedSchedules schedules) {
	}

	public record CollectedSchedules(List<SupplyTrack> supplyTracks, ApplicationPeriod commonPeriod,
			boolean separatesSupplyPeriods) {

		public CollectedSchedules(List<SupplyTrack> supplyTracks, ApplicationPeriod commonPeriod) {
			this(supplyTracks, commonPeriod, false);
		}
	}

	record ApplicationPeriod(Instant opensAt, Instant closesAt, LocalDate opensOn, LocalDate closesOn) {
		static final ApplicationPeriod UNKNOWN = new ApplicationPeriod(null, null);

		ApplicationPeriod(Instant opensAt, Instant closesAt) {
			this(opensAt, closesAt, null, null);
		}
	}
}
