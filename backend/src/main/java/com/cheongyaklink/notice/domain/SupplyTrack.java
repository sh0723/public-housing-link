package com.cheongyaklink.notice.domain;

import com.cheongyaklink.notice.enums.ApplicationAvailability;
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

	@Column(name = "opens_on")
	private LocalDate opensOn;

	@Column(name = "closes_on")
	private LocalDate closesOn;

	@Column(name = "application_method", length = 32)
	private String applicationMethod;

	@Enumerated(EnumType.STRING)
	@Column(name = "application_availability", length = 32)
	private ApplicationAvailability applicationAvailability;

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

	public ApplicationAvailability getApplicationAvailability() {
		return applicationAvailability == null ? ApplicationAvailability.STANDARD : applicationAvailability;
	}

	public void requireApplicationConfirmation() {
		applicationAvailability = ApplicationAvailability.CONDITIONAL;
	}

	public void clearApplicationSchedule() {
		opensAt = null;
		closesAt = null;
		opensOn = null;
		closesOn = null;
	}

	public void refreshFrom(SupplyTrack snapshot) {
		trackName = snapshot.trackName;
		boolean hasTimes = snapshot.opensAt != null && snapshot.closesAt != null
				&& snapshot.opensAt.isBefore(snapshot.closesAt);
		if (hasTimes) {
			opensAt = snapshot.opensAt;
			closesAt = snapshot.closesAt;
			opensOn = null;
			closesOn = null;
		}
		if (hasTimes || updateApplicationDates(snapshot.opensOn, snapshot.closesOn)) {
			scheduleSource = snapshot.scheduleSource;
			scheduleSourceUrl = snapshot.scheduleSourceUrl;
		}
		if (snapshot.applicationMethod != null) {
			applicationMethod = snapshot.applicationMethod;
		}
		if (snapshot.applicationAvailability == ApplicationAvailability.CONDITIONAL) {
			requireApplicationConfirmation();
		}
	}

	public boolean updateApplicationDates(LocalDate start, LocalDate end) {
		ApplicationDates dates = new ApplicationDates(start, end);
		if (!dates.isKnown() || dates.matches(opensAt, closesAt)) {
			return false;
		}
		opensAt = null;
		closesAt = null;
		opensOn = start;
		closesOn = end;
		return true;
	}
}
