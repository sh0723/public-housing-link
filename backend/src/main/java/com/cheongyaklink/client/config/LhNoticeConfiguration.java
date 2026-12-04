package com.cheongyaklink.client.config;

import com.cheongyaklink.client.LhNoticeClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
class LhNoticeConfiguration {

	@Bean
	LhNoticeClient lhNoticeClient(ObjectMapper objectMapper,
			@Value("${CHEONGYAK_LH_SERVICE_KEY:}") String serviceKey,
			@Value("${CHEONGYAK_LH_LIST_SERVICE_KEY:}") String listServiceKey,
			@Value("${CHEONGYAK_LH_DETAIL_SERVICE_KEY:}") String detailServiceKey) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(3));
		requestFactory.setReadTimeout(Duration.ofSeconds(5));
		RestClient restClient = RestClient.builder()
				.baseUrl("https://apis.data.go.kr")
				.requestFactory(requestFactory)
				.build();
		return new LhNoticeClient(restClient, objectMapper,
				listServiceKey.isBlank() ? serviceKey : listServiceKey,
				detailServiceKey.isBlank() ? serviceKey : detailServiceKey);
	}
}
