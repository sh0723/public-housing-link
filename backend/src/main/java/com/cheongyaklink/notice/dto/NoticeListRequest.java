package com.cheongyaklink.notice.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record NoticeListRequest(
		@Size(max = 64) String housingProgram,
		Boolean openOnly,
		@Min(0) Integer page,
		@Min(1) @Max(100) Integer size) {

	public NoticeListRequest {
		housingProgram = housingProgram == null || housingProgram.isBlank() ? null : housingProgram.strip();
		openOnly = Boolean.TRUE.equals(openOnly);
		page = page == null ? 0 : page;
		size = size == null ? 20 : size;
	}

	@AssertTrue(message = "page and size exceed the supported offset")
	public boolean isOffsetSupported() {
		return (long) page * size <= Integer.MAX_VALUE;
	}
}
