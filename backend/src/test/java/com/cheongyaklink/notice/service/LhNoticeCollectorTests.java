package com.cheongyaklink.notice.service;

import com.cheongyaklink.client.LhNoticeClient;
import com.cheongyaklink.client.LhNoticeClientException;
import com.cheongyaklink.notice.domain.SupplyTrack;
import com.cheongyaklink.notice.enums.HousingProgram;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class LhNoticeCollectorTests {

	private static final LocalDate FROM = LocalDate.of(2026, 9, 1);
	private static final LocalDate TO = LocalDate.of(2026, 12, 4);

	private MockRestServiceServer server;
	private LhNoticeCollector collector;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder().baseUrl("https://apis.data.go.kr");
		server = MockRestServiceServer.bindTo(builder).build();
		collector = new LhNoticeCollector(new LhNoticeClient(builder.build(), JsonMapper.builder().build(),
				"list+/=", "detail+/="));
	}

	@Test
	void preservesPublicSaleIdAndMapsConfirmedSchedulesToUtc() {
		expectList("05", "0000061217", "05", "050", "02", "분양주택", "공공분양주택 예비입주자 모집");
		expectDetail("0000061217", "050", "02", """
				{"HS_SBSC_ACP_TRG_CD_NM":"일반공급","ACP_DTTM":"2026.12.14 10:00 ~ 2026.12.15 17:00","RMK":"인터넷접수"},
				{"HS_SBSC_ACP_TRG_CD_NM":"기관추천","ACP_DTTM":"2026.12.07 10:00 ~ 2026.12.08 17:00"}
				""");

		LhNoticeCollector.CollectedPage page = collector.collectPage("05", 1, 10, FROM, TO);

		assertThat(page.upstreamTotalCount()).isEqualTo(3);
		LhNoticeCollector.CollectedNotice collected = page.notices().getFirst();
		assertThat(collected.notice().getExternalNoticeId()).isEqualTo("0000061217");
		assertThat(collected.notice().getSourceDetailKeys()).containsEntry("CCR_CNNT_SYS_DS_CD", "02");
		assertThat(collected.notice().getHousingProgram()).isEqualTo(HousingProgram.PUBLIC_SALE.name());
		assertThat(collected.notice().getPublishedOn()).isEqualTo(LocalDate.of(2026, 12, 2));
		assertThat(collected.supplyTracks()).extracting(SupplyTrack::getTrackName)
				.containsExactly("일반공급", "기관추천");
		SupplyTrack track = collected.supplyTracks().getFirst();
		assertThat(track.getOpensAt()).isEqualTo(Instant.parse("2026-12-14T01:00:00Z"));
		assertThat(track.getClosesAt()).isEqualTo(Instant.parse("2026-12-15T08:00:00Z"));
		assertThat(track.getApplicationMethod()).isEqualTo("ONLINE");
		assertThat(track.getApplicationUrl()).isNull();
		server.verify();
	}

	@Test
	void usesNamedComplexesAndLeavesDateOnlySchedulesUnconfirmed() {
		expectList("06", "2015122300021145", "10", "063", "03", "행복주택", "행복주택 예비입주자 모집");
		expectDetail("2015122300021145", "063", "03", """
				{"SBD_LGO_NM":"A 단지","ACP_DTTM":"2026.12.14 10:00 ~ 2026.12.15 17:00",
				 "SBSC_ACP_ST_DT":"2026.12.14","SBSC_ACP_CLSG_DT":"2026.12.15"},
				{"SBD_LGO_NM":"B 단지","SBSC_ACP_ST_DT":"2026.12.14","SBSC_ACP_CLSG_DT":"2026.12.15"}
				""");

		LhNoticeCollector.CollectedNotice collected = collector.collectPage("06", 1, 10, FROM, TO).notices().getFirst();

		assertThat(collected.notice().getHousingProgram()).isEqualTo(HousingProgram.HAPPY_HOUSING.name());
		assertThat(collected.supplyTracks()).extracting(SupplyTrack::getTrackName).containsExactly("A 단지", "B 단지");
		assertThat(collected.supplyTracks().getFirst().getClosesAt()).isEqualTo(Instant.parse("2026-12-15T08:00:00Z"));
		assertThat(collected.supplyTracks().getLast().getClosesAt()).isNull();
		server.verify();
	}

	@Test
	void classifiesYouthPurchaseRentalBySupplyCodeWithoutInventingTracks() {
		expectList("13", "2015122300020821", "26", "131", "03", "매입임대", "청년매입임대주택 예비입주자 모집");
		expectDetail("2015122300020821", "131", "03", """
				{"ACP_DTTM":"2026.10.12 10:00 ~ 2026.10.14 16:10","SBSC_ACP_ST_DT":"2026.10.12",
				 "SBSC_ACP_CLSG_DT":"2026.10.14"}
				""");

		LhNoticeCollector.CollectedNotice collected = collector.collectPage("13", 1, 10, FROM, TO).notices().getFirst();

		assertThat(collected.notice().getHousingProgram()).isEqualTo(HousingProgram.YOUTH_PURCHASE_RENTAL.name());
		assertThat(collected.supplyTracks()).isEmpty();
		server.verify();
	}

	@Test
	void skipsAnUnconfirmedPublicSaleWithoutRequestingDetail() {
		expectList("05", "0000059250", "05", "050", "02", "분양주택", "오피스텔 모집");

		assertThat(collector.collectPage("05", 1, 10, FROM, TO).notices()).isEmpty();
		server.verify();
	}

	@Test
	void treatsAnLhFailureInAnHttp200ResponseAsAnError() {
		server.expect(request -> assertThat(request.getURI().getPath()).endsWith("/lhLeaseNoticeInfo1"))
				.andRespond(withSuccess("[{\"resHeader\":[{\"SS_CODE\":\"N\"}],\"dsList\":[]}]", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> collector.collectPage("05", 1, 10, FROM, TO))
				.isInstanceOf(LhNoticeClientException.class).hasMessageContaining("SS_CODE=Y");
		server.verify();
	}

	private void expectList(String category, String noticeId, String type, String supplyCode, String connection,
			String typeName, String title) {
		server.expect(request -> {
			assertThat(request.getURI().getPath()).endsWith("/lhLeaseNoticeInfo1/lhLeaseNoticeInfo1");
			assertThat(request.getURI().getRawQuery()).contains("serviceKey=list%2B%2F%3D", "UPP_AIS_TP_CD=" + category,
					"PAGE=1", "PG_SZ=10", "PAN_ST_DT=20260901", "PAN_ED_DT=20261204");
		}).andRespond(withSuccess("""
				[{"dsSch":[{"PAGE":"1"}]},{"resHeader":[{"SS_CODE":"Y"}],"dsList":[{
				 "PAN_ID":"%s","UPP_AIS_TP_CD":"%s","AIS_TP_CD":"%s","SPL_INF_TP_CD":"%s","CCR_CNNT_SYS_DS_CD":"%s",
				 "AIS_TP_CD_NM":"%s","PAN_NM":"%s","PAN_NT_ST_DT":"2026.12.02","PAN_SS":"공고중",
				 "DTL_URL":" https://apply.lh.or.kr/lhapply/apply/wt/wrtanc/selectWrtancInfo.do?panId=%s","ALL_CNT":"3"
				 }]}]
				""".formatted(noticeId, category, type, supplyCode, connection, typeName, title, noticeId),
				MediaType.APPLICATION_JSON));
	}

	private void expectDetail(String noticeId, String supplyCode, String connection, String schedules) {
		server.expect(request -> {
			assertThat(request.getURI().getPath()).endsWith("/lhLeaseNoticeDtlInfo1/getLeaseNoticeDtlInfo1");
			assertThat(request.getURI().getRawQuery()).contains("serviceKey=detail%2B%2F%3D", "PAN_ID=" + noticeId,
					"SPL_INF_TP_CD=" + supplyCode, "CCR_CNNT_SYS_DS_CD=" + connection);
		}).andRespond(withSuccess("""
				[{"dsSch":[{"PAN_ID":"%s"}]},{"resHeader":[{"SS_CODE":"Y"}],"dsSplScdl":[%s]}]
				""".formatted(noticeId, schedules), MediaType.APPLICATION_JSON));
	}
}
