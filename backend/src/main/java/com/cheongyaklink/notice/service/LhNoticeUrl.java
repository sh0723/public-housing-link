package com.cheongyaklink.notice.service;

import java.net.URI;
import java.util.Locale;

final class LhNoticeUrl {

	private LhNoticeUrl() {
	}

	static boolean isOfficial(String value) {
		try {
			URI uri = URI.create(value);
			if (uri.getHost() == null || uri.getUserInfo() != null) {
				return false;
			}
			String host = uri.getHost().toLowerCase(Locale.ROOT);
			return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
					&& (host.equals("lh.or.kr") || host.endsWith(".lh.or.kr"));
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}
}
