package scaler.project.ecommercemasterbackendproject.notifications;

// How a notification leaves the app. The listener doesn't know if it is SMTP, a log line or
// later an other provider example Firebase Notification or SMS. Read using notification.channel in application.properties
public interface NotificationSender {
    void send(Notification notification);
}
