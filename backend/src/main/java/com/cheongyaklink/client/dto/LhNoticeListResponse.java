package com.cheongyaklink.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public record LhNoticeListResponse(List<Item> items, int totalCount) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Item(
			@JsonProperty("PAN_ID") String externalNoticeId,
			@JsonProperty("UPP_AIS_TP_CD") String categoryCode,
			@JsonProperty("AIS_TP_CD") String typeCode,
			@JsonProperty("AIS_TP_CD_NM") String typeName,
			@JsonProperty("SPL_INF_TP_CD") String supplyInfoCode,
			@JsonProperty("CCR_CNNT_SYS_DS_CD") String connectionCode,
			@JsonProperty("PAN_NM") String title,
			@JsonProperty("PAN_NT_ST_DT") String publishedOn,
			@JsonProperty("DTL_URL") String officialNoticeUrl,
			@JsonProperty("PAN_SS") String status,
			@JsonProperty("ALL_CNT") Integer totalCount) {

		public Map<String, String> detailCodes() {
			Map<String, String> codes = new HashMap<>();
			putCode(codes, "UPP_AIS_TP_CD", categoryCode);
			putCode(codes, "SPL_INF_TP_CD", supplyInfoCode);
			putCode(codes, "CCR_CNNT_SYS_DS_CD", connectionCode);
			putCode(codes, "AIS_TP_CD", typeCode);
			return codes;
		}

		private static void putCode(Map<String, String> codes, String name, String value) {
			if (value != null && !value.isBlank()) {
				codes.put(name, value.strip());
			}
		}
	}
}
