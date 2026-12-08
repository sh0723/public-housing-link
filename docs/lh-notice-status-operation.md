# LH 공고 취소·대체 반영

LH 청약플러스 원공고와 정정·취소 공고를 대조해 대상 `PAN_ID`와 근거 URL을 확인한다. 아래 표본에서는 원공고 상세 HTML의 `currPanId`와 정정·취소 상세의 `sOtxtPanId`가 서로를 가리킨다. 청주지북A4 본문은 전체 취소를 명시하고, 의령동동 정정본은 바뀐 현장 접수 일시와 장소를 담고 있다.

| 사례 | 변경 대상 | 공식 근거 |
| --- | --- | --- |
| 청주지북A4 행복주택 취소 | [`2015122300019976`](https://apply.lh.or.kr/lhapply/apply/wt/wrtanc/selectWrtancInfo.do?panId=2015122300019976&ccrCnntSysDsCd=03&uppAisTpCd=06&aisTpCd=10&mi=1026) | [취소공고 `2015122300020011`](https://apply.lh.or.kr/lhapply/apply/wt/wrtanc/selectWrtancInfo.do?panId=2015122300020011&ccrCnntSysDsCd=03&uppAisTpCd=06&aisTpCd=10&mi=1026) |
| 의령동동 행복주택 대체 | [`2015122300020910`](https://apply.lh.or.kr/lhapply/apply/wt/wrtanc/selectWrtancInfo.do?panId=2015122300020910&ccrCnntSysDsCd=03&uppAisTpCd=06&aisTpCd=10&mi=1026) | [정정본 `2015122300020920`](https://apply.lh.or.kr/lhapply/apply/wt/wrtanc/selectWrtancInfo.do?panId=2015122300020920&ccrCnntSysDsCd=03&uppAisTpCd=06&aisTpCd=10&mi=1026) |

## 로컬 실행

로컬 DB와 LH API 키를 설정한 뒤 `backend/`에서 실행한다. 취소는 원공고만 저장돼 있으면 실행할 수 있다. 대체는 원공고와 정정본을 모두 수집한 뒤 실행한다. 아래 날짜는 각 원공고의 게시일이다.

```sh
./gradlew bootRun --args='--spring.profiles.active=local --spring.main.web-application-type=none --cheongyak.lh.sync.run=true --cheongyak.lh.sync.from=2026-05-15 --cheongyak.lh.sync.to=2026-05-15'
./gradlew bootRun --args='--spring.profiles.active=local --spring.main.web-application-type=none --cheongyak.lh.sync.run=true --cheongyak.lh.sync.from=2026-10-15 --cheongyak.lh.sync.to=2026-10-15'

./gradlew bootRun --args='--spring.profiles.active=local --spring.main.web-application-type=none --cheongyak.lh.sync.run=true --cheongyak.lh.sync.notice-action=cancel --cheongyak.lh.sync.pan-id=2015122300019976 --cheongyak.lh.sync.evidence-url=https://apply.lh.or.kr/lhapply/apply/wt/wrtanc/selectWrtancInfo.do?panId=2015122300020011&ccrCnntSysDsCd=03&uppAisTpCd=06&aisTpCd=10&mi=1026'
./gradlew bootRun --args='--spring.profiles.active=local --spring.main.web-application-type=none --cheongyak.lh.sync.run=true --cheongyak.lh.sync.notice-action=replace --cheongyak.lh.sync.pan-id=2015122300020910 --cheongyak.lh.sync.replacement-pan-id=2015122300020920 --cheongyak.lh.sync.evidence-url=https://apply.lh.or.kr/lhapply/apply/wt/wrtanc/selectWrtancInfo.do?panId=2015122300020920&ccrCnntSysDsCd=03&uppAisTpCd=06&aisTpCd=10&mi=1026'
```

첫 실행 결과는 `APPLIED`, 동일 명령의 재실행 결과는 `ALREADY_APPLIED`다. 전체 목록의 취소·대체 공고는 원문 URL을 반환하고 접수 정보는 `applicationSchedule: null`, `supplyTracks: []`로 반환한다. `GET /api/notices?openOnly=true`에서는 두 원공고가 제외된다. 정정본은 자체 접수 일정으로 판단한다. 두 표본의 접수 기간이 이미 끝났으므로, 열린 일정과 신청 URL을 가진 회귀 테스트 데이터로 상태 필터와 링크 차단도 검증한다.
