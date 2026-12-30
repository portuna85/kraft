package com.kraft.service;

import com.kraft.config.logging.CommitLog;
import com.kraft.config.logging.SecurityLog;
import com.kraft.domain.user.Role;
import com.kraft.domain.user.User;
import com.kraft.domain.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
@Service
public class AccountService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public boolean emailTaken(String email) {
        return userRepository.existsByEmail(User.normalizeEmail(email));
    }

    public boolean nicknameTaken(String nickname) {
        return userRepository.existsByUsername(nickname.strip());
    }

    /** 공개 가입은 항상 GUEST다. */
    public void signUp(String email, String nickname, String rawPassword) {
        if (userRepository.existsByEmail(User.normalizeEmail(email))) {
            SecurityLog.signUpRejected("중복 이메일");
            throw new DuplicateEmailException();
        }
        if (nicknameTaken(nickname)) {
            SecurityLog.signUpRejected("중복 닉네임");
            throw new DuplicateNicknameException();
        }
        try {
            User user = userRepository.saveAndFlush(User.guest(email, nickname, passwordEncoder.encode(rawPassword)));
            SecurityLog.signedUp(user.getId());
        } catch (DataIntegrityViolationException e) {
            // 동시 가입은 DB 유일 제약이 막는다. 그 밖의 제약 위반은 내부 오류로 남긴다.
            String cause = String.valueOf(e.getMostSpecificCause().getMessage());
            if (cause.endsWith("for key 'uk_users_email'")) {
                SecurityLog.signUpRejected("중복 이메일");
                throw new DuplicateEmailException();
            }
            if (cause.endsWith("for key 'uk_users_username'")) {
                SecurityLog.signUpRejected("중복 닉네임");
                throw new DuplicateNicknameException();
            }
            throw e;
        }
    }

    /** 기존 계정은 승격하지 않는다. 동시 실행은 DB 유일 제약(admin_marker)이 막는다. */
    @Transactional
    public void createAdmin(String email, String nickname, String rawPassword) {
        if (userRepository.existsByRole(Role.ADMIN)) {
            throw new IllegalStateException("관리자가 이미 있습니다. 중단합니다.");
        }
        if (userRepository.existsByEmail(User.normalizeEmail(email))) {
            throw new IllegalStateException("같은 이메일의 계정이 있습니다. 승격하지 않고 중단합니다.");
        }
        if (nicknameTaken(nickname)) {
            throw new IllegalStateException("이미 사용 중인 닉네임입니다. 중단합니다.");
        }
        User admin = userRepository.saveAndFlush(User.admin(email, nickname, passwordEncoder.encode(rawPassword)));
        CommitLog.afterCommit(() -> SecurityLog.adminCreated(admin.getId()));
    }

    /** 운영자가 본인 확인을 마친 뒤 관리자 비밀번호만 재설정한다. */
    @Transactional
    public void resetAdminPassword(String email, String rawPassword) {
        User admin = userRepository.findByEmail(User.normalizeEmail(email))
                .filter(user -> user.getRole() == Role.ADMIN)
                .orElseThrow(() -> new IllegalStateException("해당 이메일의 관리자가 없습니다."));
        admin.changePassword(passwordEncoder.encode(rawPassword));
        CommitLog.afterCommit(() -> SecurityLog.adminPasswordReset(admin.getId()));
    }
}
