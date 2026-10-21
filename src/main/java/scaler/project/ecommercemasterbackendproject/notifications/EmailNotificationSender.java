package scaler.project.ecommercemasterbackendproject.notifications;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

// plain text email over SMTP. which server comes from spring.mail.* For now testing using MailTrap Dev SMTP Server
@Component
@ConditionalOnProperty(name = "notification.channel", havingValue = "email")
public class EmailNotificationSender implements NotificationSender {
    JavaMailSender mailSender;
    String from;

    public EmailNotificationSender(JavaMailSender mailSender, @Value("${notification.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void send(Notification notification) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(notification.to());
        message.setSubject(notification.subject());
        message.setText(notification.body());
        mailSender.send(message);
    }
}
