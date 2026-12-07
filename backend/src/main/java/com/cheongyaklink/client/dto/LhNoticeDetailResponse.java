package com.cheongyaklink.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record LhNoticeDetailResponse(List<Schedule> schedules) {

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
