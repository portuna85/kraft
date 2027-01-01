package com.kraft.config.logging;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExceptionTraceTest {

    @Test
    @DisplayName("예외 종류와 위치는 남기고 메시지는 버린다")
    void keepsTypesAndFramesButNoMessages() {
        var thrown = new IllegalStateException("person@example.com",
                new IllegalArgumentException("010-0000-0000"));
        assertThat(RequestLogFilter.traceWithoutMessages(thrown))
                .contains("java.lang.IllegalStateException", "Caused by: java.lang.IllegalArgumentException",
                        "at com.kraft.config.logging.ExceptionTraceTest")
                .doesNotContain("person@example.com", "010-0000-0000");
    }
}
