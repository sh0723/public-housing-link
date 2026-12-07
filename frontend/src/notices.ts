export const housingPrograms = new Map([
  ['PUBLIC_SALE', '공공분양'],
  ['HAPPY_HOUSING', '행복주택'],
  ['YOUTH_PURCHASE_RENTAL', '청년 매입임대'],
])

export type ApplicationStatus = 'UPCOMING' | 'OPEN' | 'CLOSED' | 'NEEDS_CONFIRMATION'

export type ApplicationSchedule = {
  opensAt: string | null
  closesAt: string | null
  applicationStatus: ApplicationStatus
}

export type SupplyTrack = ApplicationSchedule & {
  id: number
  trackName: string
  applicationMethod: string | null
  applicationUrl: string | null
  applicationUrlType: string | null
}

export type Notice = {
  id: number
  title: string
  issuer: string
  housingProgram: string
  publishedOn: string
  status: 'PUBLISHED' | 'CANCELLED' | 'SUPERSEDED'
  officialNoticeUrl: string
  applicationSchedule?: ApplicationSchedule | null
  supplyTracks: SupplyTrack[]
}

export type NoticePage = {
  items: Notice[]
  page: number
  totalElements: number
  totalPages: number
}

export type NoticeQuery = {
  housingProgram: string
  openOnly: boolean
  page: number
}

export async function fetchNotices(query: NoticeQuery, signal: AbortSignal): Promise<NoticePage> {
  const params = new URLSearchParams({
    page: String(query.page),
    openOnly: String(query.openOnly),
  })
  if (query.housingProgram) {
    params.set('housingProgram', query.housingProgram)
  }

  const response = await fetch(`/api/notices?${params}`, { signal })
  if (!response.ok) {
    throw new Error(`Notice list request failed (${response.status})`)
  }
  return response.json()
}
