package com.cheongyaklink.notice.controller;

import com.cheongyaklink.notice.dto.NoticeListRequest;
import com.cheongyaklink.notice.dto.NoticeListResponse;
import com.cheongyaklink.notice.service.NoticeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/notices")
public class NoticeController {

	private final NoticeService noticeService;

	@GetMapping
	public NoticeListResponse getNotices(@Valid @ModelAttribute NoticeListRequest request) {
		return noticeService.getNotices(request);
	}

}
