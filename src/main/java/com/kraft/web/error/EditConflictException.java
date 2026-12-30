package com.kraft.web.error;

import org.springframework.http.HttpStatus;

/** 편집을 시작한 뒤 다른 곳에서 먼저 바뀐 경우. */
public class EditConflictException extends ApiException {

    public static final String CODE = "EDIT_CONFLICT";
    public static final String MESSAGE = "다른 곳에서 먼저 변경되었습니다. 최신 내용을 확인한 뒤 다시 시도해 주세요.";

    public EditConflictException() {
        super(HttpStatus.CONFLICT, CODE, MESSAGE);
    }
}
