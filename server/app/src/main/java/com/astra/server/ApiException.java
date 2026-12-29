package com.astra.server;

import org.springframework.http.HttpStatus;

/** A refusal the client knows by its code. */
public class ApiException extends RuntimeException {
    public final HttpStatus status;
    public final String code;
    /** In so many milliseconds it is worth trying again, 0: nobody knows. */
    public final long millis;

    public ApiException(HttpStatus status, String code) {
        this(status, code, 0);
    }

    ApiException(HttpStatus status, String code, long millis) {
        super(code, null, false, false);
        this.status = status;
        this.code = code;
        this.millis = millis;
    }

    static ApiException conflict(String code) {
        return new ApiException(HttpStatus.CONFLICT, code);
    }

    static ApiException badRequest() {
        return new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST");
    }
}
