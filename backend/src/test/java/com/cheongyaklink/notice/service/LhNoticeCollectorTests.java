package com.cheongyaklink.notice.service;

import com.cheongyaklink.client.LhNoticeClient;
import com.cheongyaklink.client.LhNoticeClientException;
import com.cheongyaklink.notice.domain.Notice;
import com.cheongyaklink.notice.domain.SupplyTrack;
import com.cheongyaklink.notice.enums.HousingProgram;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
	void readsReceptionOfficeAndCautionsForLandlordRental() {
		String panId = "2015122300991166";
		expectList("13", panId, "36", "133", "03", "집주인 임대", "집주인 임대 모집공고");
		server.expect(request -> assertThat(request.getURI().getRawQuery()).contains("SPL_INF_TP_CD=133"))
				.andRespond(withSuccess("""
						[{"dsSch":[{"PAN_ID":"%s"}]},{"resHeader":[{"SS_CODE":"Y"}],
						"dsSplScdl":[{"ACP_DTTM":"2026.12.21 10:00 ~ 2026.12.22 16:10",
						             "SBSC_ACP_ST_DT":"2026.12.16","SBSC_ACP_CLSG_DT":"2026.12.22"}],
						"dsCtrtPlc":[{"TSK_ST_DTTM":"2026.12.16","TSK_ED_DTTM":"2026.12.17",
						             "SIL_OFC_GUD_FCTS":"[우선공급] 현장접수 12.16~17 [일반공급] 온라인 12.21~22"}],
						"dsEtcInfo":[{"CAU_FCTS":"우선공급 접수 결과에 따라 일반모집 접수는 받지 아니합니다."}]}]
						""".formatted(panId), MediaType.APPLICATION_JSON));

		Notice notice = collector.fetchPage("13", 1, 10, FROM, TO).notices().getFirst();
		var schedules = collector.fetchSchedules(notice);

		assertThat(schedules.separatesSupplyPeriods()).isTrue();
		assertThat(schedules.commonPeriod()).isEqualTo(LhNoticeCollector.ApplicationPeriod.UNKNOWN);
		assertThat(schedules.supplyTracks()).extracting(SupplyTrack::getTrackName)
				.containsExactly("우선공급", "일반공급");
		assertThat(schedules.supplyTracks().getLast().getApplicationAvailability().name()).isEqualTo("CONDITIONAL");
		server.verify();
	}

	@Test
	void preservesPublicSaleIdAndMapsConfirmedSchedulesToUtc() {
		expectList("05", "0000061217", "05", "050", "02", "분양주택", "공공분양주택 예비입주자 모집");
		expectDetail("0000061217", "050", "02", """
				{"HS_SBSC_ACP_TRG_CD_NM":"일반공급","ACP_DTTM":"2026.12.14 10:00 ~ 2026.12.15 17:00","RMK":"인터넷접수"},
				{"HS_SBSC_ACP_TRG_CD_NM":"기관추천","ACP_DTTM":"2026.12.07 10:00 ~ 2026.12.08 17:00"}
				""");

		LhNoticeCollector.NoticePage page = collector.fetchPage("05", 1, 10, FROM, TO);

		assertThat(page.upstreamTotalCount()).isEqualTo(3);
		Notice notice = page.notices().getFirst();
		assertThat(notice.getExternalNoticeId()).isEqualTo("0000061217");
		assertThat(notice.getSourceDetailKeys()).containsEntry("CCR_CNNT_SYS_DS_CD", "02");
		assertThat(notice.getHousingProgram()).isEqualTo(HousingProgram.PUBLIC_SALE.name());
		assertThat(notice.getPublishedOn()).isEqualTo(LocalDate.of(2026, 12, 2));
		var tracks = collector.fetchSchedules(notice).supplyTracks();
		assertThat(tracks).extracting(SupplyTrack::getTrackName).containsExactly("일반공급", "기관추천");
		SupplyTrack track = tracks.getFirst();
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

		Notice notice = collector.fetchPage("06", 1, 10, FROM, TO).notices().getFirst();
		var tracks = collector.fetchSchedules(notice).supplyTracks();

		assertThat(notice.getHousingProgram()).isEqualTo(HousingProgram.HAPPY_HOUSING.name());
		assertThat(tracks).extracting(SupplyTrack::getTrackName).containsExactly("A 단지", "B 단지");
		assertThat(tracks.getFirst().getClosesAt()).isEqualTo(Instant.parse("2026-12-15T08:00:00Z"));
		assertThat(tracks.getLast().getClosesAt()).isNull();
		server.verify();
	}

	@Test
	void keepsTheYouthRentalCommonPeriodSeparateFromSupplyTracks() {
		expectList("13", "2015122300020821", "26", "131", "03", "매입임대", "청년매입임대주택 예비입주자 모집");
		expectDetail("2015122300020821", "131", "03", """
				{"ACP_DTTM":"2026.10.12 10:00 ~ 2026.10.14 16:10","SBSC_ACP_ST_DT":"2026.10.12",
				 "SBSC_ACP_CLSG_DT":"2026.10.14"}
				""");

		Notice notice = collector.fetchPage("13", 1, 10, FROM, TO).notices().getFirst();

		assertThat(notice.getHousingProgram()).isEqualTo(HousingProgram.YOUTH_PURCHASE_RENTAL.name());
		var schedules = collector.fetchSchedules(notice);
		assertThat(schedules.supplyTracks()).isEmpty();
		assertThat(schedules.commonPeriod().opensAt()).isEqualTo(Instant.parse("2026-10-12T01:00:00Z"));
		assertThat(schedules.commonPeriod().closesAt()).isEqualTo(Instant.parse("2026-10-14T07:10:00Z"));
		server.verify();
	}

	@Test
	void keepsAnUnnamedHappyHousingScheduleAsTheCommonPeriod() {
		expectList("06", "2015122300020605", "10", "063", "03", "행복주택", "[정정공고]서울번동3 행복주택 예비입주자 모집");
		expectDetail("2015122300020605", "063", "03", """
				{"SBD_LGO_NM":"","ACP_DTTM":"2026.08.31 10:00 ~ 2026.09.02 17:00",
				 "SBSC_ACP_ST_DT":"2026.08.31","SBSC_ACP_CLSG_DT":"2026.09.02"}
				""");

		Notice notice = collector.fetchPage("06", 1, 10, FROM, TO).notices().getFirst();

		assertThat(notice.getHousingProgram()).isEqualTo(HousingProgram.HAPPY_HOUSING.name());
		var schedules = collector.fetchSchedules(notice);
		assertThat(schedules.supplyTracks()).isEmpty();
		assertThat(schedules.commonPeriod().opensAt()).isEqualTo(Instant.parse("2026-08-31T01:00:00Z"));
		assertThat(schedules.commonPeriod().closesAt()).isEqualTo(Instant.parse("2026-09-02T08:00:00Z"));
		server.verify();
	}

	@Test
	void readsTheCommonPeriodWhenLhOnlyProvidesDates() {
		expectList("13", "2015122300020821", "26", "131", "03", "매입임대", "청년매입임대주택 예비입주자 모집");
		expectDetail("2015122300020821", "131", "03", """
				{"ACP_DTTM":"~","SBSC_ACP_ST_DT":"2026.10.14","SBSC_ACP_CLSG_DT":"2026.10.14"}
				""");
		Notice notice = collector.fetchPage("13", 1, 10, FROM, TO).notices().getFirst();

		assertThat(collector.fetchSchedules(notice).commonPeriod()).isEqualTo(
				new LhNoticeCollector.ApplicationPeriod(null, null, LocalDate.of(2026, 10, 14), LocalDate.of(2026, 10, 14)));
		server.verify();
	}

	@Test
	void leavesTheCommonPeriodUnknownWhenUnnamedSchedulesDisagree() {
		expectList("13", "2015122300020821", "26", "131", "03", "매입임대", "청년매입임대주택 예비입주자 모집");
		expectDetail("2015122300020821", "131", "03", """
				{"ACP_DTTM":"2026.10.12 10:00 ~ 2026.10.14 16:10"},
				{"ACP_DTTM":"2026.10.12 10:00 ~ 2026.10.15 16:10"}
				""");
		Notice notice = collector.fetchPage("13", 1, 10, FROM, TO).notices().getFirst();

		assertThat(collector.fetchSchedules(notice).commonPeriod()).isEqualTo(LhNoticeCollector.ApplicationPeriod.UNKNOWN);
		server.verify();
	}

	@ParameterizedTest
	@CsvSource({
			"06, 07, 062, 국민임대, 하남풍산3단지 국민임대 예비입주자 모집, NATIONAL_RENTAL",
			"06, 08, 061, 공공임대, 동해천곡5단지 50년 공공임대 예비입주자 모집, PUBLIC_RENTAL",
			"06, 52, 065, 6년 공공임대주택, 군포대야미 A-1블록 6년 분양전환공공임대주택 입주자모집공고, PUBLIC_RENTAL",
			"06, 09, 062, 영구임대, 구미황상3 영구임대주택 예비입주자 모집, PERMANENT_RENTAL",
			"06, 48, 062, 통합공공임대, 고흥도양 통합공공임대 최초 입주자모집, INTEGRATED_PUBLIC_RENTAL",
			"13, 26, 130, 매입임대, [청년신혼부부매입임대리츠]_강원지역 입주자 모집, YOUTH_NEWLYWED_PURCHASE_RENTAL",
			"13, 26, 132, 매입임대, 신혼·신생아 매입임대Ⅰ 예비입주자 모집공고, NEWLYWED_PURCHASE_RENTAL",
			"13, 36, 133, 집주인임대, 집주인 임대주택 예비입주자 모집공고, LANDLORD_RENTAL",
			"13, 26, 134, 매입임대, 기숙사형 청년주택 예비입주자 모집 공고, DORMITORY_YOUTH_HOUSING",
			"13, 26, 135, 매입임대, 일반 매입임대주택 예비입주자 모집공고, GENERAL_PURCHASE_RENTAL",
			"13, 26, 136, 매입임대, 기존주택 등 매입임대주택 예비입주자 모집 공고, GENERAL_PURCHASE_RENTAL",
			"13, 26, 141, 매입임대, 다자녀 매입임대주택 예비입주자 모집, MULTI_CHILD_PURCHASE_RENTAL",
			"13, 26, 142, 매입임대, 고령자 매입임대주택 예비입주자 모집공고, SENIOR_PURCHASE_RENTAL",
			"13, 26, 144, 매입임대, 든든전세주택 입주자 모집공고, DEUNDEUN_JEONSE"
	})
	void mapsLhRentalTypesToHousingPrograms(String category, String type, String supplyCode, String typeName,
			String title, HousingProgram program) {
		expectList(category, "2015122300021161", type, supplyCode, "03", typeName, title);

		Notice notice = collector.fetchPage(category, 1, 10, FROM, TO).notices().getFirst();

		assertThat(notice.getHousingProgram()).isEqualTo(program.name());
		server.verify();
	}

	@ParameterizedTest
	@CsvSource({
			"06, 40, 064, 가정어린이집, 성남신촌 A1블록 가정어린이집 운영예정자 모집공고",
			"05, 05, 051, 분양주택, 포항권 미분양매입 잔여세대 선착순 일반매각 공고"
	})
	void skipsNoticesThatAreNotPublicHousingRecruitments(String category, String type, String supplyCode,
			String typeName, String title) {
		expectList(category, "2015122300021169", type, supplyCode, "03", typeName, title);

		assertThat(collector.fetchPage(category, 1, 10, FROM, TO).notices()).isEmpty();
		server.verify();
	}

	@Test
	void skipsAnUnconfirmedPublicSaleWithoutRequestingDetail() {
		expectList("05", "0000059250", "05", "050", "02", "분양주택", "오피스텔 모집");

		assertThat(collector.fetchPage("05", 1, 10, FROM, TO).notices()).isEmpty();
		server.verify();
	}

	@Test
	void treatsAnLhFailureInAnHttp200ResponseAsAnError() {
		server.expect(request -> assertThat(request.getURI().getPath()).endsWith("/lhLeaseNoticeInfo1"))
				.andRespond(withSuccess("[{\"resHeader\":[{\"SS_CODE\":\"N\"}],\"dsList\":[]}]", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> collector.fetchPage("05", 1, 10, FROM, TO))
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
