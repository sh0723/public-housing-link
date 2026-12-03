package com.cheongyaklink.notice.dto;

import java.util.List;

public record NoticeListResponse(
		List<NoticeResponse> items,
		int page,
		int size,
		long totalElements,
		int totalPages) {
}
