package com.srh.cinepass.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

@Configuration(proxyBeanMethods = false)
public class OtpMailConfiguration {

    @Bean
    public RestTemplate brevoOtpRestTemplate(
            @Value("${spring.mail.properties.mail.smtp.connectiontimeout:5000}") int connectTimeoutMs,
            @Value("${spring.mail.properties.mail.smtp.timeout:10000}") int readTimeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.max(1000, connectTimeoutMs)));
        factory.setReadTimeout(Duration.ofMillis(Math.max(1000, readTimeoutMs)));
        return new RestTemplate(factory);
    }
}
