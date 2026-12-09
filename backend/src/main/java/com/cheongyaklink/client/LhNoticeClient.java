package com.cheongyaklink.client;

import com.cheongyaklink.client.dto.LhNoticeDetailResponse;
import com.cheongyaklink.client.dto.LhNoticeListResponse;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

public class LhNoticeClient {

	private static final String LIST_PATH = "/B552555/lhLeaseNoticeInfo1/lhLeaseNoticeInfo1";
	private static final String DETAIL_PATH = "/B552555/lhLeaseNoticeDtlInfo1/getLeaseNoticeDtlInfo1";
	private static final Set<String> REQUIRED_DETAIL_CODES = Set.of("SPL_INF_TP_CD", "CCR_CNNT_SYS_DS_CD", "UPP_AIS_TP_CD");

	private final RestClient restClient;
	private final ObjectMapper objectMapper;
	private final String listServiceKey;
	private final String detailServiceKey;

	public LhNoticeClient(RestClient restClient, ObjectMapper objectMapper, String listServiceKey, String detailServiceKey) {
		this.restClient = restClient;
		this.objectMapper = objectMapper;
		this.listServiceKey = listServiceKey.strip();
		this.detailServiceKey = detailServiceKey.strip();
	}

	public LhNoticeListResponse fetchPage(String category, int page, int size, LocalDate from, LocalDate to) {
		if (page < 1 || page > 9999 || size < 1 || size > 9999 || from.isAfter(to)) {
			throw new IllegalArgumentException("Invalid LH notice page or publication date range");
		}
		List<ResponsePart> parts = fetch(LIST_PATH, listServiceKey, Map.of(
				"UPP_AIS_TP_CD", category,
				"PAGE", Integer.toString(page),
				"PG_SZ", Integer.toString(size),
				"PAN_ST_DT", from.format(DateTimeFormatter.BASIC_ISO_DATE),
				"PAN_ED_DT", to.format(DateTimeFormatter.BASIC_ISO_DATE)));
		List<LhNoticeListResponse.Item> items = parts.stream()
				.map(ResponsePart::items)
				.filter(Objects::nonNull)
				.findFirst()
				.orElseThrow(() -> new LhNoticeClientException("LH notice response is missing dsList"))
				.stream().filter(Objects::nonNull).toList();
		int total = items.stream().map(LhNoticeListResponse.Item::totalCount)
				.filter(Objects::nonNull).findFirst().orElse(items.size());
		return new LhNoticeListResponse(items, total);
	}

	public LhNoticeDetailResponse fetchDetail(String noticeId, Map<String, String> detailCodes) {
		if (noticeId == null || noticeId.isBlank() || !detailCodes.keySet().containsAll(REQUIRED_DETAIL_CODES)) {
			throw new LhNoticeClientException("LH notice lacks required detail request codes");
		}
		Map<String, String> parameters = new HashMap<>(detailCodes);
		parameters.put("PAN_ID", noticeId);
		List<ResponsePart> parts = fetch(DETAIL_PATH, detailServiceKey, parameters);
		boolean differentNotice = parts.stream().map(ResponsePart::search)
				.filter(Objects::nonNull).flatMap(List::stream)
				.filter(Objects::nonNull).map(Search::noticeId).filter(Objects::nonNull)
				.anyMatch(returnedId -> !noticeId.equals(returnedId.strip()));
		if (differentNotice) {
			throw new LhNoticeClientException("LH detail response returned a different notice ID");
		}
		return new LhNoticeDetailResponse(detailRows(parts, ResponsePart::schedules),
				detailRows(parts, ResponsePart::receptionOffices), detailRows(parts, ResponsePart::notes));
	}

	private <T> List<T> detailRows(List<ResponsePart> parts, Function<ResponsePart, List<T>> rows) {
		return parts.stream().map(rows).filter(Objects::nonNull).flatMap(List::stream)
				.filter(Objects::nonNull).toList();
	}

	private List<ResponsePart> fetch(String path, String serviceKey, Map<String, String> parameters) {
		if (serviceKey.isBlank()) {
			throw new LhNoticeClientException("LH API service key is not configured for " + path);
		}
		Map<String, String> variables = new HashMap<>(parameters);
		variables.put("serviceKey", serviceKey);
		String body;
		try {
			body = restClient.get().uri(builder -> {
				builder.path(path);
				variables.keySet().forEach(name -> builder.queryParam(name, "{" + name + "}"));
				return builder.build(variables);
			}).accept(MediaType.APPLICATION_JSON).retrieve().body(String.class);
		} catch (RestClientResponseException exception) {
			throw new LhNoticeClientException("LH API returned HTTP " + exception.getStatusCode().value());
		} catch (RestClientException exception) {
			throw new LhNoticeClientException("LH API request failed: " + exception.getClass().getSimpleName());
		}
		if (body == null || body.isBlank()) {
			throw new LhNoticeClientException("LH API returned an empty response body");
		}
		ResponsePart[] response;
		try {
			response = objectMapper.readValue(body, ResponsePart[].class);
		} catch (JacksonException exception) {
			throw new LhNoticeClientException("LH API returned an unexpected response format");
		}
		if (response == null) {
			throw new LhNoticeClientException("LH API returned a null response");
		}
		List<ResponsePart> parts = Arrays.stream(response).filter(Objects::nonNull).toList();
		boolean success = parts.stream().map(ResponsePart::headers)
				.filter(Objects::nonNull).flatMap(List::stream).filter(Objects::nonNull)
				.map(Header::code).filter(Objects::nonNull)
				.findFirst().filter("Y"::equals).isPresent();
		if (!success) {
			throw new LhNoticeClientException("LH API response did not report SS_CODE=Y");
		}
		return parts;
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	private record ResponsePart(
			@JsonProperty("resHeader") List<Header> headers,
			@JsonProperty("dsList") List<LhNoticeListResponse.Item> items,
			@JsonProperty("dsSch") List<Search> search,
			@JsonProperty("dsSplScdl") List<LhNoticeDetailResponse.Schedule> schedules,
			@JsonProperty("dsCtrtPlc") List<LhNoticeDetailResponse.ReceptionOffice> receptionOffices,
			@JsonProperty("dsEtcInfo") List<LhNoticeDetailResponse.NoticeNotes> notes) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	private record Header(@JsonProperty("SS_CODE") String code) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	private record Search(@JsonProperty("PAN_ID") String noticeId) {
	}
}
