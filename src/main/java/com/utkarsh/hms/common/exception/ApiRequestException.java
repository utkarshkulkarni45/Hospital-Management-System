package com.utkarsh.hms.common.exception;

public class ApiRequestException extends RuntimeException {

    private final int status;

    public ApiRequestException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }

    public static ApiRequestException of(int status, String message) {
        return new ApiRequestException(status, message);
    }

    public static ApiRequestException badRequest(String message) {
        return new ApiRequestException(400, message);
    }

    public static ApiRequestException notFound(String message) {
        return new ApiRequestException(404, message);
    }

    public static ApiRequestException conflict(String message) {
        return new ApiRequestException(409, message);
    }

    public static ApiRequestException forbidden(String message) {
        return new ApiRequestException(403, message);
    }

    public static ApiRequestException tooManyRequests(String message) {
        return new ApiRequestException(429, message);
    }
}
