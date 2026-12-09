package com.cheongyaklink.notice.service;

import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.domain.SupplyTrack;
import com.cheongyaklink.notice.dto.NoticeApplicationScheduleResponse;
import com.cheongyaklink.notice.dto.NoticeListRequest;
import com.cheongyaklink.notice.dto.NoticeListResponse;
import com.cheongyaklink.notice.dto.NoticeResponse;
import com.cheongyaklink.notice.dto.SupplyTrackResponse;
import com.cheongyaklink.notice.enums.ApplicationAvailability;
import com.cheongyaklink.notice.enums.ApplicationStatus;
import com.cheongyaklink.notice.enums.NoticeStatus;
import com.cheongyaklink.notice.repository.NoticeRepository;
import com.cheongyaklink.notice.repository.SupplyTrackRepository;
import com.cheongyaklink.notice.schedule.ApplicationDates;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoticeService {

	private final NoticeRepository noticeRepository;
	private final SupplyTrackRepository supplyTrackRepository;

	public NoticeService(NoticeRepository noticeRepository, SupplyTrackRepository supplyTrackRepository) {
		this.noticeRepository = noticeRepository;
		this.supplyTrackRepository = supplyTrackRepository;
	}

	@Transactional(readOnly = true)
	public NoticeListResponse getNotices(NoticeListRequest request) {
		Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
		Page<Notice> noticePage = noticeRepository.findNoticePage(
				request.housingProgram(), request.openOnly(), now, PageRequest.of(request.page(), request.size()));
		List<Long> noticeIds = noticePage.getContent().stream()
				.filter(notice -> notice.getStatus() == NoticeStatus.PUBLISHED)
				.map(Notice::getId).toList();
		Map<Long, List<SupplyTrackResponse>> tracksByNoticeId = new HashMap<>();
		if (!noticeIds.isEmpty()) {
			for (SupplyTrack track : supplyTrackRepository.findByNotice_IdInOrderByIdAsc(noticeIds)) {
				if (LhLandlordScheduleParser.isFromReceptionGuide(track)
						&& track.getOpensAt() == null && track.getOpensOn() == null) {
					continue;
				}
				tracksByNoticeId.computeIfAbsent(track.getNotice().getId(), id -> new ArrayList<>())
						.add(toSupplyTrackResponse(track, now));
			}
		}

		List<NoticeResponse> items = noticePage.getContent().stream()
				.map(notice -> new NoticeResponse(notice.getId(), notice.getTitle(), notice.getIssuer(),
						notice.getHousingProgram(), notice.getPublishedOn(), notice.getStatus(),
						notice.getOfficialNoticeUrl(), toApplicationSchedule(notice, now),
						tracksByNoticeId.getOrDefault(notice.getId(), List.of())))
				.toList();
		return new NoticeListResponse(items, noticePage.getNumber(), noticePage.getSize(),
				noticePage.getTotalElements(), noticePage.getTotalPages());
	}

	private NoticeApplicationScheduleResponse toApplicationSchedule(Notice notice, Instant now) {
		if (notice.getStatus() != NoticeStatus.PUBLISHED) {
			return null;
		}
		Instant opensAt = notice.getApplicationOpensAt();
		Instant closesAt = notice.getApplicationClosesAt();
		ApplicationDates dates = new ApplicationDates(notice.getApplicationOpensOn(), notice.getApplicationClosesOn());
		ApplicationStatus status = ApplicationStatus.fromSchedule(opensAt, closesAt, now);
		if (status == ApplicationStatus.NEEDS_CONFIRMATION && !dates.isKnown()) {
			return null;
		}
		return new NoticeApplicationScheduleResponse(opensAt, closesAt, dates.opensOn(), dates.closesOn(), status);
	}

	private SupplyTrackResponse toSupplyTrackResponse(SupplyTrack track, Instant now) {
		ApplicationAvailability availability = track.getApplicationAvailability();
		boolean conditional = availability == ApplicationAvailability.CONDITIONAL;
		ApplicationStatus status = conditional ? ApplicationStatus.NEEDS_CONFIRMATION
				: ApplicationStatus.fromSchedule(track.getOpensAt(), track.getClosesAt(), now);
		return new SupplyTrackResponse(track.getId(), track.getTrackName(), track.getOpensAt(), track.getClosesAt(),
				track.getOpensOn(), track.getClosesOn(), status, availability, track.getApplicationMethod(),
				conditional ? null : track.getApplicationUrl(), conditional ? null : track.getApplicationUrlType(),
				track.hasEligibilityRules());
	}
}
