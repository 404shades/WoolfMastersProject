package scaler.project.ecommercemasterbackendproject.notifications;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

// for running without a mail server (notification.channel=log): the email only goes to the log
@Component
@ConditionalOnProperty(name = "notification.channel", havingValue = "log")
public class LoggingNotificationSender implements NotificationSender {
    private static final Logger log = LoggerFactory.getLogger(LoggingNotificationSender.class);

    @Override
    public void send(Notification notification) {
        log.info("Notification to {}: {}\n{}", notification.to(), notification.subject(), notification.body());
    }
}
