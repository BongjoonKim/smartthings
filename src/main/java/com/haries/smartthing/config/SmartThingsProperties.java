package com.haries.smartthing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "smartthings")
public record SmartThingsProperties(
        String baseUrl,
        String pat,
        String airPurifierDeviceId,
        String airPurifierLabel
) {
}
