package com.kraft.web.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** 상태 코드와 안내문을 그대로 API 오류로 내보낸다. */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}
