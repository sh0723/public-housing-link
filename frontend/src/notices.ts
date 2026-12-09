export const housingPrograms = new Map([
  ['PUBLIC_SALE', '공공분양'],
  ['HAPPY_HOUSING', '행복주택'],
  ['NATIONAL_RENTAL', '국민임대'],
  ['PERMANENT_RENTAL', '영구임대'],
  ['PUBLIC_RENTAL', '공공임대'],
  ['INTEGRATED_PUBLIC_RENTAL', '통합공공임대'],
  ['YOUTH_PURCHASE_RENTAL', '청년 매입임대'],
  ['YOUTH_NEWLYWED_PURCHASE_RENTAL', '청년·신혼부부 매입임대 리츠'],
  ['NEWLYWED_PURCHASE_RENTAL', '신혼·신생아 매입임대'],
  ['DORMITORY_YOUTH_HOUSING', '기숙사형 청년주택'],
  ['GENERAL_PURCHASE_RENTAL', '일반 매입임대'],
  ['MULTI_CHILD_PURCHASE_RENTAL', '다자녀 매입임대'],
  ['SENIOR_PURCHASE_RENTAL', '고령자 매입임대'],
  ['DEUNDEUN_JEONSE', '든든전세'],
  ['LANDLORD_RENTAL', '집주인 임대'],
])

export type ApplicationStatus = 'UPCOMING' | 'OPEN' | 'CLOSED' | 'NEEDS_CONFIRMATION'

export type ApplicationSchedule = {
  opensAt: string | null
  closesAt: string | null
  opensOn?: string | null
  closesOn?: string | null
  applicationStatus: ApplicationStatus
}

export type SupplyTrack = ApplicationSchedule & {
  id: number
  trackName: string
  applicationMethod: string | null
  applicationAvailability?: 'STANDARD' | 'CONDITIONAL'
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
