package com.haries.smartthing.client;

public class SmartThingsApiException extends RuntimeException {

    private final int statusCode;

    public SmartThingsApiException(int statusCode, String message, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
    }

    public int statusCode() {
        return statusCode;
    }
}
