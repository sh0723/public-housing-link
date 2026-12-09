package com.cheongyaklink.notice.domain;

import com.cheongyaklink.notice.enums.NoticeStatus;
import com.cheongyaklink.notice.schedule.ApplicationDates;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@NoArgsConstructor
@Table(name = "notices", uniqueConstraints = {
		@UniqueConstraint(name = "uk_notices_source_external_notice_id", columnNames = {"source", "external_notice_id"}),
		@UniqueConstraint(name = "uk_notices_supersedes_notice_id", columnNames = "supersedes_notice_id")})
public class Notice {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 32)
	private String source;

	@Column(name = "external_notice_id", nullable = false, length = 128)
	private String externalNoticeId;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "source_detail_keys", nullable = false)
	private Map<String, String> sourceDetailKeys;

	@Column(nullable = false)
	private String issuer;

	@Column(name = "housing_program", nullable = false, length = 64)
	private String housingProgram;

	@Column(nullable = false, length = 512)
	private String title;

	@Column(name = "published_on", nullable = false)
	private LocalDate publishedOn;

	@Column(name = "official_notice_url", nullable = false, length = 2048)
	private String officialNoticeUrl;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 32)
	private NoticeStatus status;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "supersedes_notice_id", foreignKey = @ForeignKey(name = "fk_notices_supersedes_notice"))
	private Notice supersedesNotice;

	@Column(name = "status_evidence_url", length = 2048)
	private String statusEvidenceUrl;

	@Column(name = "status_confirmed_at")
	private Instant statusConfirmedAt;

	@Column(name = "last_synced_at", nullable = false)
	private Instant lastSyncedAt;

	@Column(name = "application_opens_at")
	private Instant applicationOpensAt;

	@Column(name = "application_closes_at")
	private Instant applicationClosesAt;

	@Column(name = "application_opens_on")
	private LocalDate applicationOpensOn;

	@Column(name = "application_closes_on")
	private LocalDate applicationClosesOn;

	public Notice(String source, String externalNoticeId, Map<String, String> sourceDetailKeys,
			String issuer, String housingProgram, String title, LocalDate publishedOn,
			String officialNoticeUrl, NoticeStatus status, Instant lastSyncedAt) {
		this.source = source;
		this.externalNoticeId = externalNoticeId;
		this.sourceDetailKeys = Map.copyOf(sourceDetailKeys);
		this.issuer = issuer;
		this.housingProgram = housingProgram;
		this.title = title;
		this.publishedOn = publishedOn;
		this.officialNoticeUrl = officialNoticeUrl;
		this.status = status;
		this.lastSyncedAt = lastSyncedAt;
	}

	public void refreshFrom(Notice snapshot) {
		Map<String, String> detailKeys = new HashMap<>(sourceDetailKeys);
		detailKeys.putAll(snapshot.sourceDetailKeys);
		sourceDetailKeys = Map.copyOf(detailKeys);
		issuer = snapshot.issuer;
		housingProgram = snapshot.housingProgram;
		title = snapshot.title;
		publishedOn = snapshot.publishedOn;
		officialNoticeUrl = snapshot.officialNoticeUrl;
		markSynced(snapshot.lastSyncedAt);
	}

	public void markSynced(Instant synchronizedAt) {
		lastSyncedAt = synchronizedAt;
	}

	public void cancel(String evidenceUrl, Instant confirmedAt) {
		confirmStatus(NoticeStatus.CANCELLED, evidenceUrl, confirmedAt);
	}

	public void replaceWith(Notice replacement, String evidenceUrl, Instant confirmedAt) {
		confirmStatus(NoticeStatus.SUPERSEDED, evidenceUrl, confirmedAt);
		replacement.supersedesNotice = this;
	}

	private void confirmStatus(NoticeStatus confirmedStatus, String evidenceUrl, Instant confirmedAt) {
		status = confirmedStatus;
		statusEvidenceUrl = evidenceUrl;
		statusConfirmedAt = confirmedAt;
	}

	public void updateApplicationSchedule(Instant opensAt, Instant closesAt) {
		if (opensAt != null && closesAt != null && opensAt.isBefore(closesAt)) {
			applicationOpensAt = opensAt;
			applicationClosesAt = closesAt;
			applicationOpensOn = null;
			applicationClosesOn = null;
		}
	}

	public void updateApplicationDates(LocalDate opensOn, LocalDate closesOn) {
		ApplicationDates dates = new ApplicationDates(opensOn, closesOn);
		if (dates.isKnown() && !dates.matches(applicationOpensAt, applicationClosesAt)) {
			applicationOpensAt = null;
			applicationClosesAt = null;
			applicationOpensOn = opensOn;
			applicationClosesOn = closesOn;
		}
	}

	public void clearApplicationSchedule() {
		applicationOpensAt = null;
		applicationClosesAt = null;
		applicationOpensOn = null;
		applicationClosesOn = null;
	}
}
