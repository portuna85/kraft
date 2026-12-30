package com.kraft.config.auth;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** 글 상세에서 로그인하러 온 경우 그 글로, 아니면 차단됐던 화면으로 돌아간다. */
@Component
public class LoginSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    /** 값은 숫자 글 ID만 저장하므로 외부 주소로 보낼 수 없다. */
    public static final String RETURN_POST_ID = "kraft.returnPostId";
    public static final String RETURN_COMMENT_PAGE = "kraft.returnCommentPage";

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(RETURN_POST_ID) instanceof Long postId) {
            String query = session.getAttribute(RETURN_COMMENT_PAGE) instanceof Integer page && page > 1
                    ? "?commentPage=" + page : "";
            session.removeAttribute(RETURN_POST_ID);
            session.removeAttribute(RETURN_COMMENT_PAGE);
            getRedirectStrategy().sendRedirect(request, response, "/posts/" + postId + query);
            return;
        }
        super.onAuthenticationSuccess(request, response, authentication);
    }
}
