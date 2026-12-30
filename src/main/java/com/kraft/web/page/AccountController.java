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

@RequiredArgsConstructor
@Controller
public class AccountController {

    /** 이 브라우저 세션이 인증을 마친 이메일. */
    private static final String VERIFIED_EMAIL = "kraft.verifiedEmail";

    private final AccountService accountService;

    public static void markVerified(HttpSession session, String email) {
        session.setAttribute(VERIFIED_EMAIL, User.normalizeEmail(email));
    }

    @GetMapping("/login")
    String login(@RequestParam(required = false) Long postId, HttpSession session) {
        if (postId != null) {
            session.setAttribute(LoginSuccessHandler.RETURN_POST_ID, postId);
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
                && !User.normalizeEmail(form.email()).equals(session.getAttribute(VERIFIED_EMAIL))) {
            errors.rejectValue("email", "unverified", "이메일 인증을 해 주세요.");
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
