import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'

const officialNoticeUrl = 'https://apply.lh.or.kr/example/notice'
const applicationUrl = 'https://apply.lh.or.kr/example/application'
const schedule = {
  opensAt: '2026-12-01T01:00:00Z',
  closesAt: '2026-12-10T08:00:00Z',
  applicationStatus: 'OPEN',
}
const publishedNotice = {
  id: 1,
  title: '행복주택 모집공고',
  issuer: '한국토지주택공사',
  housingProgram: 'HAPPY_HOUSING',
  publishedOn: '2026-12-01',
  status: 'PUBLISHED',
  officialNoticeUrl,
  applicationSchedule: schedule,
  supplyTracks: [{
    ...schedule,
    id: 2,
    trackName: '일반공급',
    applicationUrl,
    applicationUrlType: 'DIRECT',
    applicationMethod: 'ONLINE',
  }],
}

let vite
let NoticeCard
let fetchNotices

before(async () => {
  vite = await createServer({ server: { middlewareMode: true, ws: false, watch: null } })
  const cardModule = await vite.ssrLoadModule('/src/NoticeCard.tsx')
  const noticesModule = await vite.ssrLoadModule('/src/notices.ts')
  NoticeCard = cardModule.NoticeCard
  fetchNotices = noticesModule.fetchNotices
})

after(async () => {
  await vite?.close()
})

for (const [status, label] of [
  ['CANCELLED', '취소 공고'],
  ['SUPERSEDED', '정정본으로 대체된 공고'],
]) {
  test(`${status} keeps the source link and hides any stale application information`, () => {
    const html = renderToStaticMarkup(createElement(NoticeCard, { notice: { ...publishedNotice, status } }))

    assert.ok(html.includes(label))
    assert.ok(html.includes(`href="${officialNoticeUrl}"`))
    assert.doesNotMatch(html, /공고 전체 접수 기간|일반공급|접수 중|공식 신청 페이지|<time[^>]+T01:00:00Z/)
    assert.ok(!html.includes(applicationUrl))
  })
}

test('a published notice keeps its source, schedules and official application link', () => {
  const html = renderToStaticMarkup(createElement(NoticeCard, { notice: publishedNotice }))

  assert.ok(html.includes(`href="${officialNoticeUrl}"`))
  assert.ok(html.includes(`href="${applicationUrl}"`))
  assert.match(html, /공고 전체 접수 기간/)
  assert.match(html, /일반공급/)
  assert.match(html, /공식 신청 페이지/)
})

test('separate supply tracks show date-only visits and conditional online times without an apply link', () => {
  const notice = {
    ...publishedNotice,
    applicationSchedule: null,
    supplyTracks: [
      {
        id: 2,
        trackName: '우선공급',
        opensAt: null,
        closesAt: null,
        opensOn: '2026-12-16',
        closesOn: '2026-12-17',
        applicationMethod: 'VISIT',
        applicationStatus: 'NEEDS_CONFIRMATION',
      },
      {
        ...publishedNotice.supplyTracks[0],
        id: 3,
        opensAt: '2026-12-21T01:00:00Z',
        closesAt: '2026-12-22T07:10:00Z',
        applicationAvailability: 'CONDITIONAL',
        applicationStatus: 'NEEDS_CONFIRMATION',
      },
    ],
  }
  const html = renderToStaticMarkup(createElement(NoticeCard, { notice }))

  assert.match(html, /우선공급.*접수 시각 확인 필요.*2026-12-16.*2026-12-17.*방문 접수/)
  assert.match(html, /일반공급.*진행 여부 확인 필요.*2026-12-21T01:00:00Z.*2026-12-22T07:10:00Z.*온라인 접수/)
  assert.match(html, /우선공급 결과에 따라 진행되지 않을 수 있어요/)
  assert.equal(html.split(officialNoticeUrl).length - 1, 2)
  assert.ok(!html.includes(applicationUrl))
  assert.doesNotMatch(html, /접수 중|공고 전체 접수 기간/)
})

test('date-only common and track schedules show dates and an unconfirmed time', () => {
  const dateOnly = {
    opensAt: null,
    closesAt: null,
    opensOn: '2026-12-14',
    closesOn: '2026-12-16',
    applicationStatus: 'NEEDS_CONFIRMATION',
  }
  const notice = {
    ...publishedNotice,
    applicationSchedule: dateOnly,
    supplyTracks: [{ ...publishedNotice.supplyTracks[0], ...dateOnly, opensOn: dateOnly.closesOn }],
  }
  const html = renderToStaticMarkup(createElement(NoticeCard, { notice }))

  assert.equal(html.match(/접수 시각 확인 필요/g)?.length, 2)
  assert.equal(html.match(/dateTime="2026-12-14"/gi)?.length, 1)
  assert.equal(html.match(/dateTime="2026-12-16"/gi)?.length, 2)
  assert.doesNotMatch(html, /접수 중|접수 일정은 공고 원문에서 확인/)
})

test('the open-only filter is sent to the list API', async (t) => {
  const page = { items: [publishedNotice], page: 0, totalElements: 1, totalPages: 1 }
  const request = t.mock.method(globalThis, 'fetch', async () => Response.json(page))
  const { signal } = new AbortController()

  const result = await fetchNotices({ housingProgram: 'HAPPY_HOUSING', openOnly: true, page: 0 }, signal)

  assert.equal(request.mock.callCount(), 1)
  const [path, options] = request.mock.calls[0].arguments
  const url = new URL(path, 'http://localhost')
  assert.equal(url.pathname, '/api/notices')
  assert.deepEqual(Object.fromEntries(url.searchParams), {
    page: '0', openOnly: 'true', housingProgram: 'HAPPY_HOUSING',
  })
  assert.equal(options.signal, signal)
  assert.deepEqual(result, page)
})
