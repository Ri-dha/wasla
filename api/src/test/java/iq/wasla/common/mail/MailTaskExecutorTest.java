package iq.wasla.common.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** The executor that sends email off the request thread: bounded, named, MDC-aware, drains on shutdown. */
class MailTaskExecutorTest {

    private ThreadPoolTaskExecutor executor;

    private ThreadPoolTaskExecutor executor(int threads, int queue) {
        MailProperties properties = new MailProperties(MailProperties.Provider.NONE, null, null, null, null, null,
                threads, queue, Duration.ofSeconds(5));
        executor = new MailConfig().mailTaskExecutor(properties);
        executor.initialize();
        return executor;
    }

    @AfterEach
    void shutDown() {
        MDC.clear();
        if (executor != null) {
            executor.shutdown();
        }
    }

    @Test
    void defaultsAreTwoThreadsAQueueOfAHundredAndATenSecondShutdownWait() {
        MailProperties defaults = new MailProperties(null, null, null, null, null, null, null, null, null);

        assertThat(defaults.sendThreads()).isEqualTo(2);
        assertThat(defaults.sendQueue()).isEqualTo(100);
        assertThat(defaults.shutdownWait()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void rejectsInsteadOfBlockingWhenWorkersAndQueueAreFull() throws Exception {
        ThreadPoolTaskExecutor pool = executor(1, 1);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);

        pool.execute(() -> {
            started.countDown();
            await(release);
            done.countDown();
        });
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        pool.execute(done::countDown); // waits in the queue

        assertThatThrownBy(() -> pool.execute(() -> { })).isInstanceOf(TaskRejectedException.class);

        release.countDown();
        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void workersAreNamedAndCarryTheCallersMdc() throws Exception {
        ThreadPoolTaskExecutor pool = executor(1, 5);
        List<String> seen = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(2);

        MDC.put("correlationId", "corr-1");
        MDC.put("userId", "user-1");
        pool.execute(() -> {
            seen.add(Thread.currentThread().getName());
            seen.add(MDC.get("correlationId") + "/" + MDC.get("userId"));
            done.countDown();
        });
        MDC.clear();
        // The next task, submitted without an MDC, must not see the previous one's.
        pool.execute(() -> {
            seen.add(String.valueOf(MDC.get("correlationId")));
            done.countDown();
        });

        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(seen.get(0)).startsWith("mail-");
        assertThat(seen.get(1)).isEqualTo("corr-1/user-1");
        assertThat(seen.get(2)).isEqualTo("null");
    }

    @Test
    void shutdownLetsQueuedEmailsFinish() throws Exception {
        ThreadPoolTaskExecutor pool = executor(1, 5);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        List<String> finished = new CopyOnWriteArrayList<>();

        pool.execute(() -> {
            started.countDown();
            await(release);
            finished.add("running");
        });
        pool.execute(() -> finished.add("queued"));
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        // Release the worker shortly after shutdown has begun waiting.
        Thread releaser = new Thread(() -> {
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            release.countDown();
        });
        releaser.start();
        pool.shutdown();
        releaser.join();

        assertThat(finished).containsExactly("running", "queued");
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
