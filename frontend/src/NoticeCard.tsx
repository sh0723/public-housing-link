import { useState } from 'react'
import { housingPrograms } from './notices'
import type { ApplicationSchedule, Notice, SupplyTrack } from './notices'

const schedulePreviewSize = 3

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

const scheduleDateFormatter = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'UTC',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
})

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

function ScheduleDate({ value }: { value: string }) {
  return <time dateTime={value}>{scheduleDateFormatter.format(new Date(value))}</time>
}

function applicationLink(track: SupplyTrack) {
  if (track.applicationAvailability === 'CONDITIONAL') return undefined

  const url = webUrl(track.applicationUrl)
  const label = applicationLinkLabels.get(track.applicationUrlType ?? '')
  return url && label ? { url, label } : undefined
}

function ScheduleDetails({ name, schedule, statusLabel }: {
  name: string
  schedule: ApplicationSchedule
  statusLabel?: string
}) {
  const { opensAt, closesAt, opensOn, closesOn } = schedule
  const dateOnly = !opensAt && !closesAt && opensOn && closesOn

  return (
    <div>
      <h3 className="track-heading">
        <span className="track-name">{name}</span>
        <span className="badge" data-status={schedule.applicationStatus}>
          {statusLabel ?? (dateOnly ? '접수 시각 확인 필요' : applicationStatuses[schedule.applicationStatus])}
        </span>
      </h3>
      <dl className="track-schedule">
        {dateOnly ? (
          <div>
            <dt>접수 기간</dt>
            <dd>
              <ScheduleDate value={opensOn} />
              {opensOn !== closesOn && <> ~ <ScheduleDate value={closesOn} /></>}
            </dd>
          </div>
        ) : (
          <>
            <div><dt>시작</dt><dd><ScheduleTime value={opensAt} /></dd></div>
            <div><dt>마감</dt><dd><ScheduleTime value={closesAt} /></dd></div>
          </>
        )}
      </dl>
    </div>
  )
}

function SupplyTrackRow({ track, link, noticeUrl }: {
  track: SupplyTrack
  link: ReturnType<typeof applicationLink>
  noticeUrl: string | undefined
}) {
  const method = applicationMethods.get(track.applicationMethod ?? '')
  const conditional = track.applicationAvailability === 'CONDITIONAL'

  return (
    <li className="track">
      <div>
        <ScheduleDetails name={track.trackName} schedule={track}
          statusLabel={conditional ? '진행 여부 확인 필요' : undefined} />
        {conditional && <p className="notice-note">우선공급 결과에 따라 진행되지 않을 수 있어요.</p>}
      </div>
      {(method || link || (conditional && noticeUrl)) && (
        <div className="track-action">
          {method && <span>{method}</span>}
          {link && (
            <a className="button" href={link.url} target="_blank" rel="noopener noreferrer">
              {link.label} <span aria-hidden="true">↗</span><span className="sr-only"> (새 창)</span>
            </a>
          )}
          {conditional && noticeUrl && (
            <a className="button" href={noticeUrl} target="_blank" rel="noopener noreferrer">
              공고 원문 <span aria-hidden="true">↗</span><span className="sr-only"> (새 창)</span>
            </a>
          )}
        </div>
      )}
    </li>
  )
}

function NoticeSchedule({ notice, noticeUrl }: { notice: Notice; noticeUrl: string | undefined }) {
  const [expanded, setExpanded] = useState(false)
  const scheduleId = `notice-${notice.id}-schedule`
  const commonSchedule = notice.applicationSchedule
  const rows = [...notice.supplyTracks]
    .sort((first, second) => Number(second.applicationStatus === 'OPEN') - Number(first.applicationStatus === 'OPEN'))
    .map((track) => ({ track, link: applicationLink(track) }))
  const remainingCount = rows.length - schedulePreviewSize
  const visibleRows = expanded ? rows : rows.slice(0, schedulePreviewSize)

  if (!commonSchedule && rows.length === 0) {
    return <p className="notice-note">접수 일정은 공고 원문에서 확인해 주세요.</p>
  }

  return (
    <>
      <ul id={scheduleId} className="track-list" aria-label="접수 일정">
        {commonSchedule && (
          <li className="track">
            <ScheduleDetails name="공고 전체 접수 기간" schedule={commonSchedule} />
          </li>
        )}
        {visibleRows.map(({ track, link }) => (
          <SupplyTrackRow key={track.id} track={track} link={link} noticeUrl={noticeUrl} />
        ))}
      </ul>
      {remainingCount > 0 && (
        <button
          type="button"
          className="button schedule-toggle"
          aria-controls={scheduleId}
          aria-expanded={expanded}
          onClick={() => setExpanded((previous) => !previous)}
        >
          {expanded ? '접수 일정 접기' : `접수 일정 ${remainingCount}개 더 보기`}
        </button>
      )}
      {(rows.length === 0 || rows.some(({ link }) => !link)) && (
        <p className="notice-note">접수처는 공고 원문에서 확인해 주세요.</p>
      )}
    </>
  )
}

export function NoticeCard({ notice }: { notice: Notice }) {
  const noticeUrl = webUrl(notice.officialNoticeUrl)

  return (
    <article className="notice">
      <header className="notice-header">
        <div className="notice-meta">
          <span className="badge program">{housingPrograms.get(notice.housingProgram) ?? notice.housingProgram}</span>
          <span>{notice.issuer}</span>
          <span>공고일 <time dateTime={notice.publishedOn}>{notice.publishedOn}</time></span>
          {notice.status === 'CANCELLED' && <span className="badge">취소 공고</span>}
          {notice.status === 'SUPERSEDED' && <span className="badge">정정본으로 대체된 공고</span>}
        </div>
        <h2>
          {noticeUrl ? (
            <a href={noticeUrl} target="_blank" rel="noopener noreferrer">
              {notice.title} <span aria-hidden="true">↗</span><span className="sr-only"> (공식 공고 원문, 새 창)</span>
            </a>
          ) : notice.title}
        </h2>
      </header>
      {notice.status === 'PUBLISHED' && <NoticeSchedule notice={notice} noticeUrl={noticeUrl} />}
    </article>
  )
}
