package com.eventbooking.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

@Configuration
@Getter
public class ZaloPayConfig {

    @Value("${zalopay.app-id:}")
    private String appId;

    @Value("${zalopay.key1:}")
    private String key1;

    @Value("${zalopay.key2:}")
    private String key2;

    @Value("${zalopay.callback-url:}")
    private String callbackUrl;

    @Value("${zalopay.create-order-url}")
    private String createOrderUrl;

    @Value("${zalopay.query-order-url}")
    private String queryOrderUrl;

    @Value("${zalopay.redirect-url}")
    private String redirectUrl;
}
