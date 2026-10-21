package scaler.project.ecommercemasterbackendproject.notifications;

// one message for one person, the same whether it goes out as an email or just a log line
public record Notification(String to, String subject, String body) {
}
