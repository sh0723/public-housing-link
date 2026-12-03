import { useEffect, useState } from 'react'
import { fetchNotices } from './notices'
import type { Notice, NoticePage, NoticeQuery, SupplyTrack } from './notices'

const housingPrograms = new Map([
  ['PUBLIC_SALE', '공공분양'],
  ['HAPPY_HOUSING', '행복주택'],
  ['YOUTH_PURCHASE_RENTAL', '청년 매입임대'],
])

const applicationStatuses = {
  UPCOMING: '접수 예정',
  OPEN: '접수 중',
  CLOSED: '접수 마감',
  NEEDS_CONFIRMATION: '일정 확인 필요',
}

const applicationMethods = new Map([
  ['ONLINE', '온라인 접수'],
  ['VISIT', '방문 접수'],
  ['MAIL', '우편 접수'],
])

const applicationLinkLabels = new Map([
  ['DIRECT', '공식 신청 페이지'],
  ['OFFICIAL_LIST', '공식 접수 목록'],
])

const scheduleFormatter = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

const numberFormatter = new Intl.NumberFormat('ko-KR')

function webUrl(value: string | null) {
  if (!value) return undefined

  try {
    const url = new URL(value)
    return url.protocol === 'https:' || url.protocol === 'http:' ? url.href : undefined
  } catch {
    return undefined
  }
}

function ScheduleTime({ value }: { value: string | null }) {
  return value ? <time dateTime={value}>{scheduleFormatter.format(new Date(value))}</time> : '확인 필요'
}

function SupplyTrackRow({ track }: { track: SupplyTrack }) {
  const applicationUrl = webUrl(track.applicationUrl)
  const linkLabel = applicationLinkLabels.get(track.applicationUrlType ?? '')
  const method = applicationMethods.get(track.applicationMethod ?? '')

  return (
    <li className="track">
      <div>
        <h3 className="track-heading">
          {track.trackName}
          <span className="badge" data-status={track.applicationStatus}>
            {applicationStatuses[track.applicationStatus]}
          </span>
        </h3>
        <dl className="track-schedule">
          <div><dt>시작</dt><dd><ScheduleTime value={track.opensAt} /></dd></div>
          <div><dt>마감</dt><dd><ScheduleTime value={track.closesAt} /></dd></div>
        </dl>
      </div>
      <div className="track-action">
        {method && <span>{method}</span>}
        {applicationUrl && linkLabel ? (
          <a className="button" href={applicationUrl} target="_blank" rel="noopener noreferrer">
            {linkLabel} <span aria-hidden="true">↗</span><span className="sr-only"> (새 창)</span>
          </a>
        ) : <span>접수처는 공고 원문에서 확인</span>}
      </div>
    </li>
  )
}

function NoticeCard({ notice }: { notice: Notice }) {
  const noticeUrl = webUrl(notice.officialNoticeUrl)

  return (
    <article className="notice">
      <header className="notice-header">
        <div className="notice-meta">
          <span className="badge program">{housingPrograms.get(notice.housingProgram) ?? notice.housingProgram}</span>
          <span>{notice.issuer}</span>
          <span>공고일 <time dateTime={notice.publishedOn}>{notice.publishedOn}</time></span>
          {notice.status === 'CANCELLED' && <span className="badge">취소 공고</span>}
          {notice.status === 'SUPERSEDED' && <span className="badge">변경된 공고</span>}
        </div>
        <h2>
          {noticeUrl ? (
            <a href={noticeUrl} target="_blank" rel="noopener noreferrer">
              {notice.title} <span aria-hidden="true">↗</span><span className="sr-only"> (공식 공고 원문, 새 창)</span>
            </a>
          ) : notice.title}
        </h2>
      </header>
      {notice.supplyTracks.length > 0 ? (
        <ul className="track-list" aria-label="신청 유형별 접수 일정">
          {notice.supplyTracks.map((track) => <SupplyTrackRow key={track.id} track={track} />)}
        </ul>
      ) : <p className="no-tracks">신청 유형과 접수 일정은 공고 원문에서 확인해 주세요.</p>}
    </article>
  )
}

type NoticeResult = { query: NoticeQuery; response: NoticePage | null }

export function App() {
  const [query, setQuery] = useState<NoticeQuery>({ housingProgram: '', openOnly: false, page: 0 })
  const [result, setResult] = useState<NoticeResult | null>(null)
  const currentResult = result?.query === query ? result : null
  const response = currentResult?.response

  useEffect(() => {
    const controller = new AbortController()
    fetchNotices(query, controller.signal).then((response) => {
      if (controller.signal.aborted) return

      const lastPage = Math.max(0, response.totalPages - 1)
      if (query.page > lastPage) {
        setQuery({ ...query, page: lastPage })
        return
      }
      setResult({ query, response })
    }).catch(() => {
      if (!controller.signal.aborted) {
        setResult({ query, response: null })
      }
    })
    return () => controller.abort()
  }, [query])

  return (
    <>
      <header className="site-header">
        <div className="page-width brand">청약링크</div>
      </header>
      <main className="page-width">
        <div className="page-intro">
          <h1>공공주택 모집공고</h1>
          <p>공공분양과 공공임대의 신청 유형별 접수 일정을 확인하세요.</p>
        </div>
        <fieldset className="filters" aria-label="공고 필터">
          <label className="program-filter">
            주택 유형
            <select
              value={query.housingProgram}
              onChange={(event) => setQuery({ ...query, housingProgram: event.target.value, page: 0 })}
            >
              <option value="">전체 주택 유형</option>
              {[...housingPrograms].map(([code, label]) => <option key={code} value={code}>{label}</option>)}
            </select>
          </label>
          <label className="open-filter">
            <input
              type="checkbox"
              checked={query.openOnly}
              onChange={(event) => setQuery({ ...query, openOnly: event.target.checked, page: 0 })}
            />
            접수 중인 공고만 보기
          </label>
        </fieldset>

        <p className="result-summary" role="status">
          {response ? `공고 ${numberFormatter.format(response.totalElements)}건` : ''}
          {!currentResult && '공고를 불러오는 중입니다.'}
        </p>
        {currentResult && !response && (
          <div className="feedback">
            <p role="alert">공고를 불러오지 못했습니다.</p>
            <button className="button" onClick={() => setQuery({ ...query })}>다시 시도</button>
          </div>
        )}
        {response && (
          <>
            {response.items.length === 0 && <p className="feedback">조회 조건에 해당하는 공고가 없습니다.</p>}
            <div className="notice-list">
              {response.items.map((notice) => <NoticeCard key={notice.id} notice={notice} />)}
            </div>
            {response.totalPages > 0 && (
              <nav className="pagination" aria-label="공고 목록 페이지">
                <button className="button" disabled={response.page === 0}
                  onClick={() => setQuery({ ...query, page: response.page - 1 })}>이전</button>
                <span aria-current="page">{response.page + 1} / {response.totalPages} 페이지</span>
                <button className="button" disabled={response.page + 1 >= response.totalPages}
                  onClick={() => setQuery({ ...query, page: response.page + 1 })}>다음</button>
              </nav>
            )}
          </>
        )}
      </main>
    </>
  )
}
