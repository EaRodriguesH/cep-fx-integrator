package com.portfolio.cepfx.exception;

public class UpstreamTimeoutException extends UpstreamServiceException {
    public UpstreamTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
