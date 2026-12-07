package com.cheongyaklink.notice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@NoArgsConstructor
@Table(name = "supply_tracks", uniqueConstraints = @UniqueConstraint(
		name = "uk_supply_tracks_notice_id_track_key", columnNames = {"notice_id", "track_key"}))
public class SupplyTrack {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "notice_id", nullable = false, foreignKey = @ForeignKey(name = "fk_supply_tracks_notice"))
	private Notice notice;

	@Column(name = "track_key", nullable = false)
	private String trackKey;

	@Column(name = "track_name", nullable = false)
	private String trackName;

	@Column(name = "region_code", length = 32)
	private String regionCode;

	@Column(name = "unit_type", length = 64)
	private String unitType;

	@Column(name = "eligibility_as_of")
	private LocalDate eligibilityAsOf;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "eligibility_rules")
	private Map<String, Object> eligibilityRules;

	@Column(name = "opens_at")
	private Instant opensAt;

	@Column(name = "closes_at")
	private Instant closesAt;

	@Column(name = "application_method", length = 32)
	private String applicationMethod;

	@Column(name = "application_url", length = 2048)
	private String applicationUrl;

	@Column(name = "application_url_type", length = 32)
	private String applicationUrlType;

	@Column(name = "schedule_source", length = 64)
	private String scheduleSource;

	@Column(name = "schedule_source_url", length = 2048)
	private String scheduleSourceUrl;


	public SupplyTrack(Notice notice, String trackKey, String trackName) {
		this.notice = notice;
		this.trackKey = trackKey;
		this.trackName = trackName;
	}

	public SupplyTrack(Notice notice, String trackKey, String trackName, Instant opensAt, Instant closesAt,
			String applicationMethod, String scheduleSource) {
		this(notice, trackKey, trackName);
		this.opensAt = opensAt;
		this.closesAt = closesAt;
		this.applicationMethod = applicationMethod;
		this.scheduleSource = scheduleSource;
	}

	public boolean hasEligibilityRules() {
		return eligibilityRules != null && !eligibilityRules.isEmpty();
	}

	public void refreshFrom(SupplyTrack snapshot) {
		trackName = snapshot.trackName;
		if (snapshot.opensAt != null && snapshot.closesAt != null) {
			opensAt = snapshot.opensAt;
			closesAt = snapshot.closesAt;
			scheduleSource = snapshot.scheduleSource;
			scheduleSourceUrl = snapshot.scheduleSourceUrl;
		}
		if (snapshot.applicationMethod != null) {
			applicationMethod = snapshot.applicationMethod;
		}
	}
}
