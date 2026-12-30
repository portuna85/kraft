package com.kraft.web.page;

import com.kraft.config.auth.LoginSuccessHandler;
import com.kraft.domain.user.User;
import com.kraft.service.AccountService;
import com.kraft.service.DuplicateEmailException;
import com.kraft.service.DuplicateNicknameException;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;

@RequiredArgsConstructor
@Controller
public class AccountController {

    /** 이 브라우저 세션이 인증을 마친 이메일과 시각. */
    private static final String VERIFIED_EMAIL = "kraft.verifiedEmail";
    private static final Duration SIGNUP_WITHIN = Duration.ofMinutes(10);

    private record Verified(String email, Instant at) implements Serializable {

        boolean covers(String other) {
            return email.equals(User.normalizeEmail(other)) && Instant.now().isBefore(at.plus(SIGNUP_WITHIN));
        }
    }

    private final AccountService accountService;

    public static void markVerified(HttpSession session, String email) {
        markVerified(session, email, Instant.now());
    }

    public static void markVerified(HttpSession session, String email, Instant at) {
        session.setAttribute(VERIFIED_EMAIL, new Verified(User.normalizeEmail(email), at));
    }

    @GetMapping("/login")
    String login(@RequestParam(required = false) Long postId,
                 @RequestParam(required = false) Integer commentPage,
                 @RequestParam(required = false) String error, HttpSession session) {
        if (postId != null) {
            session.setAttribute(LoginSuccessHandler.RETURN_POST_ID, postId);
            session.setAttribute(LoginSuccessHandler.RETURN_COMMENT_PAGE, commentPage);
        } else if (error == null) {
            // 새로 연 일반 로그인이다. 실패 후 재시도라면 돌아갈 글을 유지한다.
            session.removeAttribute(LoginSuccessHandler.RETURN_POST_ID);
            session.removeAttribute(LoginSuccessHandler.RETURN_COMMENT_PAGE);
        }
        return "login";
    }

    @GetMapping("/signup")
    String signupForm(@ModelAttribute("form") SignupForm form) {
        return "signup";
    }

    @PostMapping("/signup")
    String signup(@Valid @ModelAttribute("form") SignupForm form, BindingResult errors,
                  HttpServletResponse response, HttpSession session) {
        if (!errors.hasFieldErrors("password") && !form.password().equals(form.passwordConfirm())) {
            errors.rejectValue("passwordConfirm", "mismatch", "비밀번호가 일치하지 않습니다.");
        }
        if (!errors.hasFieldErrors("email")
                && !(session.getAttribute(VERIFIED_EMAIL) instanceof Verified verified
                && verified.covers(form.email()))) {
            errors.rejectValue("email", "unverified", "이메일 인증을 해 주세요. 인증 후 10분 안에 가입해야 합니다.");
        }
        if (!errors.hasErrors()) {
            try {
                accountService.signUp(form.email(), form.nickname(), form.password());
                session.removeAttribute(VERIFIED_EMAIL);
                return "redirect:/login?registered";
            } catch (DuplicateEmailException e) {
                errors.rejectValue("email", "duplicate", "이미 가입된 이메일입니다.");
                response.setStatus(HttpStatus.CONFLICT.value());
                return "signup";
            } catch (DuplicateNicknameException e) {
                errors.rejectValue("nickname", "duplicate", "이미 사용 중인 닉네임입니다.");
                response.setStatus(HttpStatus.CONFLICT.value());
                return "signup";
            }
        }
        response.setStatus(HttpStatus.BAD_REQUEST.value());
        return "signup";
    }
}
