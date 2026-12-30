package com.kraft.web.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** 필터 단계 오류 응답. API는 컨트롤러 오류와 같은 JSON 형식을 쓴다. */
public final class ErrorResponses {

    private ErrorResponses() {
    }

    public static boolean isApi(HttpServletRequest request) {
        return request.getRequestURI().startsWith(request.getContextPath() + "/api/");
    }

    public static void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
                             String code, String message) throws IOException {
        if (!isApi(request)) {
            response.sendError(status.value());
            return;
        }
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(JsonMapper.shared().writeValueAsString(ApiError.of(code, message)));
    }
}
