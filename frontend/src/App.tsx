import { useEffect, useState } from 'react'
import { NoticeCard } from './NoticeCard'
import { fetchNotices, housingPrograms } from './notices'
import type { NoticePage, NoticeQuery } from './notices'

const numberFormatter = new Intl.NumberFormat('ko-KR')
const initialQuery: NoticeQuery = { housingProgram: '', openOnly: false, page: 0 }

type NoticeResult = { query: NoticeQuery; response: NoticePage | null }

export function App() {
  const [query, setQuery] = useState<NoticeQuery>(initialQuery)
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
            {response.items.length === 0 && (
              <div className="feedback">
                <p>조회 조건에 해당하는 공고가 없습니다.</p>
                {(query.housingProgram || query.openOnly) && (
                  <button type="button" className="button" onClick={() => setQuery(initialQuery)}>필터 초기화</button>
                )}
              </div>
            )}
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
