package com.haries.smartthing.controller;

import com.haries.smartthing.client.SmartThingsApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(SmartThingsApiException.class)
    public ResponseEntity<Map<String, Object>> handleSmartThings(SmartThingsApiException e) {
        log.warn("SmartThings API error: status={}, message={}", e.statusCode(), e.getMessage());
        return switch (e.statusCode()) {
            case 401 -> respond(HttpStatus.UNAUTHORIZED,
                    "PAT expired or invalid. Regenerate at https://account.smartthings.com/tokens (PATs last 24h).");
            case 403 -> respond(HttpStatus.FORBIDDEN,
                    "Token lacks scope for this device. Required: r:devices:*, x:devices:*.");
            case 404 -> respond(HttpStatus.NOT_FOUND,
                    "Device not found. Check the deviceId via GET /api/devices.");
            case 409 -> respond(HttpStatus.CONFLICT,
                    "Device is offline. Check Wi-Fi / power on the appliance.");
            default -> respond(HttpStatus.BAD_GATEWAY,
                    "SmartThings API error (HTTP " + e.statusCode() + ").");
        };
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalState(IllegalStateException e) {
        log.warn("Illegal state: {}", e.getMessage());
        return respond(HttpStatus.NOT_FOUND, e.getMessage());
    }

    private ResponseEntity<Map<String, Object>> respond(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of(
                "status", status.value(),
                "error", status.getReasonPhrase(),
                "message", message
        ));
    }
}
