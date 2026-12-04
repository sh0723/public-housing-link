package com.cheongyaklink.notice.service;

import com.cheongyaklink.client.LhNoticeClient;
import com.cheongyaklink.client.LhNoticeClientException;
import com.cheongyaklink.client.dto.LhNoticeDetailResponse.Schedule;
import com.cheongyaklink.client.dto.LhNoticeListResponse;
import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.domain.SupplyTrack;
import com.cheongyaklink.notice.enums.HousingProgram;
import com.cheongyaklink.notice.enums.NoticeStatus;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class LhNoticeCollector {

	private static final Logger log = LoggerFactory.getLogger(LhNoticeCollector.class);
	private static final ZoneId LH_TIME_ZONE = ZoneId.of("Asia/Seoul");
	private static final DateTimeFormatter LH_DATE = DateTimeFormatter.ofPattern("uuuu.MM.dd")
			.withResolverStyle(ResolverStyle.STRICT);
	private static final DateTimeFormatter LH_DATE_TIME = DateTimeFormatter.ofPattern("uuuu.MM.dd H:mm[:ss]")
			.withResolverStyle(ResolverStyle.STRICT);
	private static final Set<String> PUBLISHED_STATES = Set.of("공고중", "접수중", "접수마감", "상담요청", "정정공고중");

	private final LhNoticeClient client;

	public LhNoticeCollector(LhNoticeClient client) {
		this.client = client;
	}

	public CollectedPage collectPage(String category, int page, int size, LocalDate from, LocalDate to) {
		LhNoticeListResponse response = client.fetchPage(category, page, size, from, to);
		List<CollectedNotice> collected = new ArrayList<>();
		int failedDetails = 0;
		for (LhNoticeListResponse.Item item : response.items()) {
			try {
				collect(item).ifPresent(collected::add);
			} catch (LhNoticeClientException exception) {
				failedDetails++;
				log.warn("LH notice detail could not be collected for PAN_ID {}: {}",
						item.externalNoticeId(), exception.getMessage());
			}
		}
		return new CollectedPage(List.copyOf(collected), response.totalCount(), response.items().size(), failedDetails);
	}

	public Optional<CollectedNotice> collect(LhNoticeListResponse.Item item) {
		Notice notice = toNotice(item, Instant.now());
		if (notice == null) {
			return Optional.empty();
		}
		List<Schedule> schedules = client.fetchDetail(item).schedules();
		return Optional.of(new CollectedNotice(notice, toSupplyTracks(notice, schedules)));
	}

	private Notice toNotice(LhNoticeListResponse.Item item, Instant fetchedAt) {
		HousingProgram program = housingProgram(item);
		String id = clean(item.externalNoticeId());
		String title = clean(item.title());
		String officialUrl = clean(item.officialNoticeUrl());
		LocalDate publishedOn = parseDate(item.publishedOn());
		if (program == null || id.isEmpty() || title.isEmpty() || publishedOn == null
				|| !isLhUrl(officialUrl) || !PUBLISHED_STATES.contains(compact(item.status()))) {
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
					? HousingProgram.HAPPY_HOUSING : null;
			case "13" -> supplyCode.equals("131") || supplyCode.equals("1315")
					? HousingProgram.YOUTH_PURCHASE_RENTAL : null;
			default -> null;
		};
	}

	private List<SupplyTrack> toSupplyTracks(Notice notice, List<Schedule> schedules) {
		Map<String, SupplyTrack> tracks = new LinkedHashMap<>();
		Set<String> ambiguousKeys = new HashSet<>();
		for (Schedule schedule : schedules) {
			String target = clean(schedule.trackName());
			String complex = clean(schedule.complexName());
			if (target.isEmpty() && complex.isEmpty()) {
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
					applicationMethod(schedule.applicationMethod()), period.opensAt() == null ? null : "LH_DETAIL_API");
			SupplyTrack previous = tracks.putIfAbsent(key, track);
			if (previous != null && !sameSchedule(previous, track)) {
				ambiguousKeys.add(key);
			}
		}
		ambiguousKeys.forEach(tracks::remove);
		return List.copyOf(tracks.values());
	}

	private ApplicationPeriod parsePeriod(Schedule schedule) {
		String period = clean(schedule.applicationPeriod());
		String[] bounds = period.isEmpty()
				? new String[] {schedule.applicationStart(), schedule.applicationEnd()}
				: period.split("~", -1);
		if (bounds.length != 2) {
			return ApplicationPeriod.UNKNOWN;
		}
		try {
			LocalDateTime opens = LocalDateTime.parse(clean(bounds[0]), LH_DATE_TIME);
			LocalDateTime closes = LocalDateTime.parse(clean(bounds[1]), LH_DATE_TIME);
			if (opens.isBefore(closes) && matchesDate(opens, schedule.applicationStart())
					&& matchesDate(closes, schedule.applicationEnd())) {
				return new ApplicationPeriod(opens.atZone(LH_TIME_ZONE).toInstant(), closes.atZone(LH_TIME_ZONE).toInstant());
			}
		} catch (DateTimeParseException exception) {
			return ApplicationPeriod.UNKNOWN;
		}
		return ApplicationPeriod.UNKNOWN;
	}

	private boolean matchesDate(LocalDateTime dateTime, String documentedDate) {
		String date = clean(documentedDate);
		return date.isEmpty() || dateTime.toLocalDate().equals(parseDate(date.split("\\s+", 2)[0]));
	}

	private boolean sameSchedule(SupplyTrack previous, SupplyTrack current) {
		return Objects.equals(previous.getOpensAt(), current.getOpensAt())
				&& Objects.equals(previous.getClosesAt(), current.getClosesAt())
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

	private LocalDate parseDate(String value) {
		String date = clean(value);
		try {
			DateTimeFormatter format = date.contains(".") ? LH_DATE : DateTimeFormatter.BASIC_ISO_DATE;
			return LocalDate.parse(date, format);
		} catch (DateTimeParseException exception) {
			return null;
		}
	}

	private boolean isLhUrl(String value) {
		try {
			URI uri = URI.create(value);
			if (uri.getHost() == null || uri.getUserInfo() != null) {
				return false;
			}
			String host = uri.getHost().toLowerCase(Locale.ROOT);
			return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
					&& (host.equals("lh.or.kr") || host.endsWith(".lh.or.kr"));
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}

	private static String clean(String value) {
		return value == null ? "" : value.strip();
	}

	private static String compact(String value) {
		return clean(value).replaceAll("\\s+", "");
	}

	public record CollectedPage(List<CollectedNotice> notices, int upstreamTotalCount, int sourceRowCount, int failedDetails) {
	}

	public record CollectedNotice(Notice notice, List<SupplyTrack> supplyTracks) {
	}

	private record ApplicationPeriod(Instant opensAt, Instant closesAt) {
		private static final ApplicationPeriod UNKNOWN = new ApplicationPeriod(null, null);
	}
}
