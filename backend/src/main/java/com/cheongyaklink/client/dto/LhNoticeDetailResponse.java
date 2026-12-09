package com.cheongyaklink.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record LhNoticeDetailResponse(List<Schedule> schedules, List<ReceptionOffice> receptionOffices,
		List<NoticeNotes> notes) {

	public LhNoticeDetailResponse(List<Schedule> schedules) {
		this(schedules, List.of(), List.of());
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record ReceptionOffice(
			@JsonProperty("TSK_ST_DTTM") String operatingStart,
			@JsonProperty("TSK_ED_DTTM") String operatingEnd,
			@JsonProperty("SIL_OFC_GUD_FCTS") String instructions) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record NoticeNotes(@JsonProperty("CAU_FCTS") String cautions) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Schedule(
			@JsonProperty("HS_SBSC_ACP_TRG_CD_NM") String trackName,
			@JsonProperty("SBD_LGO_NM") String complexName,
			@JsonProperty("ACP_DTTM") String applicationPeriod,
			@JsonProperty("SBSC_ACP_ST_DT") String applicationStart,
			@JsonProperty("SBSC_ACP_CLSG_DT") String applicationEnd,
			@JsonProperty("RMK") String applicationMethod) {
	}
}
