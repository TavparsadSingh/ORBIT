package com.orbit.backend.dto;

import java.util.Collections;
import java.util.Map;

public class ErrorResponse {

    private ErrorDetail error;

    public ErrorResponse() {}

    public ErrorResponse(String code, String message) {
        this.error = new ErrorDetail(code, message, Collections.emptyMap());
    }

    public ErrorResponse(String code, String message, Map<String, Object> details) {
        this.error = new ErrorDetail(code, message, details != null ? details : Collections.emptyMap());
    }

    public ErrorDetail getError() { return error; }
    public void setError(ErrorDetail error) { this.error = error; }

    public static class ErrorDetail {
        private String code;
        private String message;
        private Map<String, Object> details;

        public ErrorDetail() {}

        public ErrorDetail(String code, String message, Map<String, Object> details) {
            this.code = code;
            this.message = message;
            this.details = details;
        }

        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }

        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }

        public Map<String, Object> getDetails() { return details; }
        public void setDetails(Map<String, Object> details) { this.details = details; }
    }
}
