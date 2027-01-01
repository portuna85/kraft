package com.kraft;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

/** MockMvc에는 Tomcat이 없으므로 실제 서버를 띄워 컨테이너의 예외 로그를 확인한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(ContainerExceptionLogTest.Failing.class)
@ExtendWith(OutputCaptureExtension.class)
class ContainerExceptionLogTest extends IntegrationTest {

    @LocalServerPort int port;

    @TestConfiguration
    static class Failing {
        @Bean
        Filter failingFilter() {
            return (request, response, chain) -> {
                throw new IllegalStateException("leak-marker@example.com");
            };
        }
    }

    @Test
    @DisplayName("처리되지 않은 예외의 메시지는 로그에 남지 않는다")
    void unhandledExceptionMessageIsNotLogged(CapturedOutput output) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/")).build();
        try (var client = HttpClient.newHttpClient()) {
            assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(500);
        }

        assertThat(output.getAll())
                .contains("처리되지 않은 예외", IllegalStateException.class.getName())
                .doesNotContain("leak-marker");
    }
}
