package com.cheongyaklink.notice.service;

import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.domain.SupplyTrack;
import com.cheongyaklink.notice.enums.ApplicationAvailability;
import com.cheongyaklink.notice.enums.NoticeStatus;
import com.cheongyaklink.notice.repository.NoticeRepository;
import com.cheongyaklink.notice.repository.SupplyTrackRepository;
import com.cheongyaklink.notice.service.LhNoticeCollector.ApplicationPeriod;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedNotice;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedSchedules;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoticeSaveService {

	private final NoticeRepository noticeRepository;
	private final SupplyTrackRepository supplyTrackRepository;

	public NoticeSaveService(NoticeRepository noticeRepository, SupplyTrackRepository supplyTrackRepository) {
		this.noticeRepository = noticeRepository;
		this.supplyTrackRepository = supplyTrackRepository;
	}

	@Transactional
	public void save(CollectedNotice collected) {
		Notice snapshot = collected.notice();
		Notice notice = noticeRepository.findForUpdateBySourceAndExternalNoticeId(snapshot.getSource(),
				snapshot.getExternalNoticeId()).orElse(null);
		if (notice == null) {
			updateCommonPeriod(snapshot, collected.schedules(), List.of());
			Notice savedNotice = noticeRepository.save(snapshot);
			for (SupplyTrack track : collected.schedules().supplyTracks()) {
				saveTrack(savedNotice, track);
			}
			return;
		}
		if (!canRefresh(notice, snapshot.getLastSyncedAt())) {
			return;
		}

		notice.refreshFrom(snapshot);
		mergeSchedules(notice, collected.schedules());
	}

	@Transactional
	public void refreshSchedules(Notice target, CollectedSchedules schedules, Instant fetchedAt) {
		Notice notice = noticeRepository.findForUpdateBySourceAndExternalNoticeId(target.getSource(),
				target.getExternalNoticeId()).orElseThrow();
		if (canRefresh(notice, fetchedAt)) {
			mergeSchedules(notice, schedules);
			notice.markSynced(fetchedAt);
		}
	}

	private boolean canRefresh(Notice notice, Instant fetchedAt) {
		return notice.getStatus() == NoticeStatus.PUBLISHED && !fetchedAt.isBefore(notice.getLastSyncedAt());
	}

	private void mergeSchedules(Notice notice, CollectedSchedules schedules) {
		List<SupplyTrack> storedTracks = supplyTrackRepository.findByNotice_IdInOrderByIdAsc(List.of(notice.getId()));
		updateCommonPeriod(notice, schedules, storedTracks);
		Map<String, SupplyTrack> existingTracks = new HashMap<>();
		for (SupplyTrack track : storedTracks) {
			existingTracks.put(track.getTrackKey(), track);
		}
		for (SupplyTrack track : schedules.supplyTracks()) {
			SupplyTrack existing = existingTracks.remove(track.getTrackKey());
			if (existing == null) {
				saveTrack(notice, track);
			} else {
				existing.refreshFrom(track);
			}
		}
		if (schedules.separatesSupplyPeriods()) {
			existingTracks.values().stream().filter(LhLandlordScheduleParser::isFromReceptionGuide)
					.forEach(SupplyTrack::clearApplicationSchedule);
		}
	}

	private void updateCommonPeriod(Notice notice, CollectedSchedules schedules, List<SupplyTrack> storedTracks) {
		if (schedules.separatesSupplyPeriods() || storedTracks.stream().anyMatch(LhLandlordScheduleParser::isFromReceptionGuide)) {
			notice.clearApplicationSchedule();
			return;
		}
		ApplicationPeriod period = schedules.commonPeriod();
		notice.updateApplicationSchedule(period.opensAt(), period.closesAt());
		notice.updateApplicationDates(period.opensOn(), period.closesOn());
	}

	private void saveTrack(Notice notice, SupplyTrack snapshot) {
		SupplyTrack track = new SupplyTrack(notice, snapshot.getTrackKey(), snapshot.getTrackName(),
				snapshot.getOpensAt(), snapshot.getClosesAt(), snapshot.getApplicationMethod(), snapshot.getScheduleSource());
		track.updateApplicationDates(snapshot.getOpensOn(), snapshot.getClosesOn());
		if (snapshot.getApplicationAvailability() == ApplicationAvailability.CONDITIONAL) {
			track.requireApplicationConfirmation();
		}
		supplyTrackRepository.save(track);
	}
}
