package com.kraft;

import com.kraft.config.auth.AccountPrincipal;
import com.kraft.domain.comment.CommentRepository;
import com.kraft.domain.post.PostRepository;
import com.kraft.domain.user.User;
import com.kraft.domain.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.mariadb.MariaDBContainer;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

/** 실제 MariaDB 컨테이너와 실제 보안 필터를 사용한다. */
@SpringBootTest(properties = {
        "kraft.rate-limit.login.requests=1000",
        "kraft.rate-limit.signup.requests=1000",
        "kraft.rate-limit.comment.requests=1000",
        "kraft.rate-limit.email.requests=1000",
        "kraft.rate-limit.check.requests=1000",
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=warn"
})
@AutoConfigureMockMvc
abstract class IntegrationTest {

    static final String PASSWORD = "password-1234";

    // 테스트 클래스 전체가 컨테이너 하나를 공유한다. 종료는 Testcontainers가 처리한다.
    @ServiceConnection
    static final MariaDBContainer DB = new MariaDBContainer("mariadb:11.8");

    static {
        DB.start();
    }

    @MockitoBean JavaMailSender mailSender;

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired CommentRepository comments;
    @Autowired PasswordEncoder encoder;

    User admin;
    User guest;

    @BeforeEach
    void resetData() {
        SecurityContextHolder.clearContext();
        comments.deleteAllInBatch();
        posts.deleteAllInBatch();
        users.deleteAllInBatch();
        admin = users.save(User.admin("admin@example.com", "주인", encoder.encode(PASSWORD)));
        guest = users.save(User.guest("guest@example.com", "손님", encoder.encode(PASSWORD)));
    }

    static RequestPostProcessor as(User account) {
        return user(new AccountPrincipal(account));
    }
}
