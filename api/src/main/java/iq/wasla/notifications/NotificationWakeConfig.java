package iq.wasla.notifications;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Notices are written by database triggers, so no service knows it caused one. Every request that
 * may have changed something therefore wakes the email sender once it has answered, by which time
 * its transactions have committed.
 */
@Configuration(proxyBeanMethods = false)
class NotificationWakeConfig implements WebMvcConfigurer {

    private final NotificationEmails emails;

    NotificationWakeConfig(NotificationEmails emails) {
        this.emails = emails;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
                String method = request.getMethod();
                if (ex == null && response.getStatus() < 400 && !"GET".equals(method) && !"HEAD".equals(method)
                        && !"OPTIONS".equals(method)) {
                    emails.wake();
                }
            }
        }).addPathPatterns("/api/v1/**");
    }
}
