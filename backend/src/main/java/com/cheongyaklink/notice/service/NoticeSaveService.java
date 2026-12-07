package com.cheongyaklink.notice.service;

import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.domain.SupplyTrack;
import com.cheongyaklink.notice.enums.NoticeStatus;
import com.cheongyaklink.notice.repository.NoticeRepository;
import com.cheongyaklink.notice.repository.SupplyTrackRepository;
import com.cheongyaklink.notice.service.LhNoticeCollector.CollectedNotice;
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
			Notice savedNotice = noticeRepository.save(snapshot);
			for (SupplyTrack track : collected.supplyTracks()) {
				saveTrack(savedNotice, track);
			}
			return;
		}
		if (!canRefresh(notice, snapshot.getLastSyncedAt())) {
			return;
		}

		notice.refreshFrom(snapshot);
		refreshTracks(notice, collected.supplyTracks());
	}

	@Transactional
	public void refreshSchedules(Notice target, List<SupplyTrack> tracks, Instant fetchedAt) {
		Notice notice = noticeRepository.findForUpdateBySourceAndExternalNoticeId(target.getSource(),
				target.getExternalNoticeId()).orElseThrow();
		if (canRefresh(notice, fetchedAt)) {
			refreshTracks(notice, tracks);
			notice.markSynced(fetchedAt);
		}
	}

	private boolean canRefresh(Notice notice, Instant fetchedAt) {
		return notice.getStatus() == NoticeStatus.PUBLISHED && !fetchedAt.isBefore(notice.getLastSyncedAt());
	}

	private void refreshTracks(Notice notice, List<SupplyTrack> tracks) {
		Map<String, SupplyTrack> existingTracks = new HashMap<>();
		for (SupplyTrack track : supplyTrackRepository.findByNotice_IdInOrderByIdAsc(List.of(notice.getId()))) {
			existingTracks.put(track.getTrackKey(), track);
		}
		for (SupplyTrack track : tracks) {
			SupplyTrack existing = existingTracks.get(track.getTrackKey());
			if (existing == null) {
				saveTrack(notice, track);
			} else {
				existing.refreshFrom(track);
			}
		}
	}

	private void saveTrack(Notice notice, SupplyTrack snapshot) {
		supplyTrackRepository.save(new SupplyTrack(notice, snapshot.getTrackKey(), snapshot.getTrackName(),
				snapshot.getOpensAt(), snapshot.getClosesAt(), snapshot.getApplicationMethod(), snapshot.getScheduleSource()));
	}
}
