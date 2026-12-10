package com.srh.cinepass.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

@Configuration(proxyBeanMethods = false)
public class OtpMailConfiguration {

    @Bean
    public RestTemplate brevoOtpRestTemplate() {
        return new RestTemplate();
    }
}
