package com.cheongyaklink.notice.service;

import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.enums.NoticeStatus;
import com.cheongyaklink.notice.repository.NoticeRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LhNoticeStatusService {

	private final NoticeRepository notices;

	public LhNoticeStatusService(NoticeRepository notices) {
		this.notices = notices;
	}

	@Transactional
	public Result cancel(String panId, String evidenceUrl) {
		String evidence = officialEvidence(evidenceUrl);
		Notice notice = lockNotice(requiredPanId(panId));
		if (notice.getStatus() == NoticeStatus.CANCELLED) {
			return Result.ALREADY_APPLIED;
		}
		requirePublished(notice);
		notice.cancel(evidence, Instant.now());
		return Result.APPLIED;
	}

	@Transactional
	public Result replace(String originalPanId, String replacementPanId, String evidenceUrl) {
		String originalId = requiredPanId(originalPanId);
		String replacementId = requiredPanId(replacementPanId);
		String evidence = officialEvidence(evidenceUrl);
		if (originalId.equals(replacementId)) {
			throw new IllegalArgumentException("Original and replacement PAN_ID must be different");
		}

		// Every replacement locks both notices in the same order, regardless of the relation's direction.
		boolean originalFirst = originalId.compareTo(replacementId) < 0;
		Notice first = lockNotice(originalFirst ? originalId : replacementId);
		Notice second = lockNotice(originalFirst ? replacementId : originalId);
		Notice original = originalFirst ? first : second;
		Notice replacement = originalFirst ? second : first;
		Notice previousOriginal = replacement.getSupersedesNotice();
		if (original.getStatus() == NoticeStatus.SUPERSEDED && previousOriginal != null
				&& original.getId().equals(previousOriginal.getId())) {
			return Result.ALREADY_APPLIED;
		}

		requirePublished(original);
		requirePublished(replacement);
		if (previousOriginal != null) {
			throw new IllegalStateException("Replacement already belongs to a different original PAN_ID: " + replacementId);
		}
		original.replaceWith(replacement, evidence, Instant.now());
		return Result.APPLIED;
	}

	private Notice lockNotice(String panId) {
		return notices.findForUpdateBySourceAndExternalNoticeId("LH", panId)
				.orElseThrow(() -> new IllegalArgumentException("No stored LH notice for PAN_ID " + panId));
	}

	private static void requirePublished(Notice notice) {
		if (notice.getStatus() != NoticeStatus.PUBLISHED) {
			throw new IllegalStateException("Conflicting status for PAN_ID " + notice.getExternalNoticeId()
					+ ": " + notice.getStatus());
		}
	}

	private static String requiredPanId(String panId) {
		if (panId == null || panId.isBlank()) {
			throw new IllegalArgumentException("LH PAN_ID is required");
		}
		return panId.strip();
	}

	private static String officialEvidence(String evidenceUrl) {
		String url = evidenceUrl == null ? "" : evidenceUrl.strip();
		if (url.length() > 2048 || !LhNoticeUrl.isOfficial(url)) {
			throw new IllegalArgumentException("An official LH evidence URL is required");
		}
		return url;
	}

	public enum Result {
		APPLIED,
		ALREADY_APPLIED
	}
}
