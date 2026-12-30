package com.kraft.config.logging;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 변경 로그는 커밋된 뒤에만 남긴다. 트랜잭션이 없으면 바로 실행한다. */
public final class CommitLog {

    private CommitLog() {
    }

    public static void afterCommit(Runnable log) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            log.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                log.run();
            }
        });
    }
}
