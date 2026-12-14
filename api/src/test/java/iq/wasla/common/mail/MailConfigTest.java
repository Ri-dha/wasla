package iq.wasla.common.mail;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Which sender each profile gets, read from the real application.yml and application-prod.yml.
 * NFR-04: the prod profile never gets the sender that logs email bodies.
 */
class MailConfigTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(MailProperties.class)
    @Import(MailConfig.class)
    static class TestConfig {
    }

    private static ApplicationContextRunner runner(String profile) {
        // The initializer loads application*.yml the way the real application does.
        return new ApplicationContextRunner()
                .withPropertyValues("spring.profiles.active=" + profile)
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(TestConfig.class);
    }

    private static final String KEY = "WASLA_RESEND_API_KEY=re_test_key";
    private static final String FROM = "WASLA_MAIL_FROM=Wasla <no-reply@wasla.test>";

    @Test
    void devLogsEmails() {
        runner("dev").run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(LoggingEmailSender.class));
    }

    @Test
    void testProfileLogsEmails() {
        runner("test").run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(LoggingEmailSender.class));
    }

    @Test
    void devCanBePointedAtResend() {
        runner("dev").withPropertyValues("WASLA_MAIL_PROVIDER=resend", KEY, FROM)
                .run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(ResendEmailSender.class));
    }

    @Test
    void prodWithAKeySendsThroughResend() {
        runner("prod").withPropertyValues(KEY, FROM)
                .run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(ResendEmailSender.class));
    }

    @Test
    void prodWithoutAKeySendsNothing() {
        runner("prod").run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(NoopEmailSender.class));
        runner("prod").withPropertyValues("WASLA_RESEND_API_KEY=", FROM)
                .run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(NoopEmailSender.class));
    }

    @Test
    void prodWithAKeyButNoFromAddressSendsNothing() {
        runner("prod").withPropertyValues(KEY)
                .run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(NoopEmailSender.class));
    }

    @Test
    void prodNeverLogsEmailsEvenWhenAskedTo() {
        runner("prod").withPropertyValues("WASLA_MAIL_PROVIDER=log", KEY, FROM)
                .run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(NoopEmailSender.class));
    }

    @Test
    void noneSendsNothing() {
        runner("dev").withPropertyValues("WASLA_MAIL_PROVIDER=none")
                .run(context -> assertThat(context).getBean(EmailSender.class).isInstanceOf(NoopEmailSender.class));
    }
}
