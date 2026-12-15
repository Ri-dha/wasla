package iq.wasla.common.mail;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.util.StringUtils;

/**
 * Picks the one {@link EmailSender} from {@code wasla.mail.provider}:
 *
 * <ul>
 *   <li>{@code log}: dev and test default. Ignored in the prod profile, where an email body must
 *       never reach the log (it holds a live token); prod falls back to {@code none}.</li>
 *   <li>{@code resend}: prod default. Needs WASLA_RESEND_API_KEY and WASLA_MAIL_FROM; without
 *       both it falls back to {@code none}.</li>
 *   <li>{@code none}, or anything unusable: nothing is sent, only the skip is logged.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class MailConfig {

    private static final Logger log = LoggerFactory.getLogger(MailConfig.class);

    private static final String PROVIDER = "wasla.mail.provider";

    /** Bean name of the executor that sends email off the request thread. */
    public static final String MAIL_TASK_EXECUTOR = "mailTaskExecutor";

    /**
     * A small bounded pool, so a slow or failing provider never holds a request. When every
     * worker is busy and the queue is full, {@code execute} throws
     * {@link org.springframework.core.task.TaskRejectedException} instead of blocking; the
     * caller logs and drops the email. Workers inherit the submitting thread's MDC, so the
     * correlation id and user id stay on their log lines. On shutdown, queued emails get
     * {@code wasla.mail.shutdown-wait} to go out.
     */
    @Bean(MAIL_TASK_EXECUTOR)
    ThreadPoolTaskExecutor mailTaskExecutor(MailProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("mail-");
        executor.setCorePoolSize(properties.sendThreads());
        executor.setMaxPoolSize(properties.sendThreads());
        executor.setQueueCapacity(properties.sendQueue());
        executor.setTaskDecorator(MailConfig::withCallerMdc);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationMillis(properties.shutdownWait().toMillis());
        return executor;
    }

    private static Runnable withCallerMdc(Runnable task) {
        Map<String, String> mdc = MDC.getCopyOfContextMap();
        return () -> {
            if (mdc != null) {
                MDC.setContextMap(mdc);
            }
            try {
                task.run();
            } finally {
                MDC.clear();
            }
        };
    }

    @Bean
    @Profile("!prod")
    @ConditionalOnProperty(name = PROVIDER, havingValue = "log")
    EmailSender loggingEmailSender() {
        return new LoggingEmailSender();
    }

    @Bean
    @ConditionalOnProperty(name = PROVIDER, havingValue = "resend")
    @Conditional(ResendConfigured.class)
    EmailSender resendEmailSender(MailProperties properties) {
        return new ResendEmailSender(properties);
    }

    @Bean
    @Conditional(NoUsableProvider.class)
    EmailSender noopEmailSender(MailProperties properties) {
        if (properties.provider() != MailProperties.Provider.NONE) {
            log.warn("Mail provider '{}' cannot be used here (log is not allowed in prod; resend needs "
                    + "WASLA_RESEND_API_KEY and WASLA_MAIL_FROM): no email will be sent",
                    properties.provider().name().toLowerCase(java.util.Locale.ROOT));
        }
        return new NoopEmailSender();
    }

    private static String provider(Environment env) {
        return env.getProperty(PROVIDER, "none").strip().toLowerCase(java.util.Locale.ROOT);
    }

    private static boolean resendConfigured(Environment env) {
        return StringUtils.hasText(env.getProperty("wasla.mail.resend-api-key"))
                && StringUtils.hasText(env.getProperty("wasla.mail.from"));
    }

    /** Resend is usable only with both an API key and a From address. */
    static class ResendConfigured implements Condition {

        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return resendConfigured(context.getEnvironment());
        }
    }

    /** True exactly when neither of the two real senders above is created. */
    static class NoUsableProvider implements Condition {

        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            Environment env = context.getEnvironment();
            return switch (provider(env)) {
                case "log" -> env.matchesProfiles("prod");
                case "resend" -> !resendConfigured(env);
                default -> true;
            };
        }
    }
}
