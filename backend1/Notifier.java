import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.*;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Sends email and SMS alerts to students.
//
// Settings live in notifier.properties (see notifier.properties.example).
// If email.enabled / sms.enabled are not "true", the message is only
// printed to the console and logged as SIMULATED (demo mode), so the
// project works without any account.
//
//  - Email: plain SMTP over SSL (port 465), e.g. Gmail with an App Password
//  - SMS:   Twilio REST API
//
// Every attempt is written to notifications.txt, which the student
// dashboard shows under "Recent Notifications".
public class Notifier {

    private static final String CONFIG_FILE = "notifier.properties";

    // Messages are sent on a background thread so the web page never waits
    private static final ExecutorService worker =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "notifier");
                t.setDaemon(true);
                return t;
            });

    // ================= CONTACTS =================

    public static Contact getContact(String studentId) {

        for (Contact c : FileHandler.loadContacts()) {
            if (c.getStudentId().equals(studentId)) {
                return c;
            }
        }

        return null;
    }

    public static boolean hasContact(String studentId) {
        Contact c = getContact(studentId);
        return c != null && c.hasAnyChannel();
    }

    public static synchronized void saveContact(Contact contact) {

        ArrayList<Contact> all = FileHandler.loadContacts();

        boolean found = false;

        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getStudentId().equals(contact.getStudentId())) {
                all.set(i, contact);
                found = true;
            }
        }

        if (!found) {
            all.add(contact);
        }

        FileHandler.saveContacts(all);
    }

    // ================= SETTINGS =================

    private static Properties loadConfig() {

        Properties p = new Properties();

        File file = new File(CONFIG_FILE);

        if (file.exists()) {
            try (Reader reader = new InputStreamReader(
                    new FileInputStream(file), StandardCharsets.UTF_8)) {
                p.load(reader);
            } catch (IOException ignored) {
            }
        }

        return p;
    }

    public static boolean isEmailConfigured() {
        return "true".equalsIgnoreCase(
                loadConfig().getProperty("email.enabled", "false").trim());
    }

    public static boolean isSmsConfigured() {
        return "true".equalsIgnoreCase(
                loadConfig().getProperty("sms.enabled", "false").trim());
    }

    // ================= SENDING =================

    // Queue an alert for a student (email and/or SMS, whichever is on)
    public static void notifyStudent(String studentId,
                                     String subject,
                                     String message) {

        worker.submit(() -> {
            try {
                deliver(studentId, subject, message);
            } catch (Exception e) {
                log(studentId, "-", "FAILED: " + e.getMessage(), subject);
            }
        });
    }

    private static void deliver(String studentId,
                                String subject,
                                String message) {

        Contact c = getContact(studentId);

        boolean tried = false;

        if (c != null && c.isEmailEnabled() && !c.getEmail().isEmpty()) {
            tried = true;
            sendChannel(studentId, "EMAIL", c.getEmail(), subject, message);
        }

        if (c != null && c.isSmsEnabled() && !c.getPhone().isEmpty()) {
            tried = true;
            sendChannel(studentId, "SMS", c.getPhone(), subject, message);
        }

        if (!tried) {
            log(studentId, "-", "NO_CONTACT", subject);
        }
    }

    private static void sendChannel(String studentId, String channel,
                                    String to, String subject,
                                    String message) {

        Properties cfg = loadConfig();

        String flag = channel.equals("EMAIL") ? "email.enabled" : "sms.enabled";

        boolean live = "true".equalsIgnoreCase(
                cfg.getProperty(flag, "false").trim());

        if (!live) {
            System.out.println("[DEMO " + channel + "] to " + to
                    + " | " + subject + " | " + message);
            log(studentId, channel, "SIMULATED", subject);
            return;
        }

        try {

            if (channel.equals("EMAIL")) {
                smtpSend(cfg, to, "LibraryHub: " + subject, message);
            } else {
                twilioSend(cfg, to, "LibraryHub: " + message);
            }

            log(studentId, channel, "SENT", subject);

        } catch (Exception e) {

            System.out.println("[" + channel + " FAILED] " + e.getMessage());
            log(studentId, channel, "FAILED: " + e.getMessage(), subject);
        }
    }

    // ---------- Email: SMTP over SSL (port 465) ----------

    private static void smtpSend(Properties cfg, String to,
                                 String subject, String body)
            throws Exception {

        String host = cfg.getProperty("smtp.host", "smtp.gmail.com").trim();
        int port = Integer.parseInt(
                cfg.getProperty("smtp.port", "465").trim());
        String user = cfg.getProperty("smtp.user", "").trim();
        String pass = cfg.getProperty("smtp.password", "").trim();
        String from = cfg.getProperty("email.from", user).trim();

        SSLSocketFactory factory =
                (SSLSocketFactory) SSLSocketFactory.getDefault();

        try (SSLSocket socket = (SSLSocket) factory.createSocket(host, port)) {

            socket.setSoTimeout(15000);

            BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(),
                            StandardCharsets.UTF_8));

            BufferedWriter out = new BufferedWriter(
                    new OutputStreamWriter(socket.getOutputStream(),
                            StandardCharsets.UTF_8));

            expect(in, "220");
            command(out, in, "EHLO libraryhub", "250");
            command(out, in, "AUTH LOGIN", "334");
            command(out, in, base64(user), "334");
            command(out, in, base64(pass), "235");
            command(out, in, "MAIL FROM:<" + from + ">", "250");
            command(out, in, "RCPT TO:<" + to + ">", "250");
            command(out, in, "DATA", "354");

            // Subject and body are base64 encoded, so any character works
            String message =
                    "From: LibraryHub <" + from + ">\r\n"
                    + "To: " + to + "\r\n"
                    + "Subject: =?UTF-8?B?" + base64(subject) + "?=\r\n"
                    + "MIME-Version: 1.0\r\n"
                    + "Content-Type: text/plain; charset=UTF-8\r\n"
                    + "Content-Transfer-Encoding: base64\r\n"
                    + "\r\n"
                    + Base64.getMimeEncoder().encodeToString(
                            body.getBytes(StandardCharsets.UTF_8))
                    + "\r\n.\r\n";

            out.write(message);
            out.flush();
            expect(in, "250");

            out.write("QUIT\r\n");
            out.flush();
        }
    }

    private static String readReply(BufferedReader in) throws IOException {

        String line;
        String last = null;

        // Multi-line replies look like "250-..." and end with "250 ..."
        while ((line = in.readLine()) != null) {
            last = line;
            if (line.length() < 4 || line.charAt(3) != '-') {
                break;
            }
        }

        if (last == null) {
            throw new IOException("SMTP connection closed");
        }

        return last;
    }

    private static void expect(BufferedReader in, String code)
            throws IOException {

        String reply = readReply(in);

        if (!reply.startsWith(code)) {
            throw new IOException("SMTP error: " + reply);
        }
    }

    private static void command(BufferedWriter out, BufferedReader in,
                                String text, String code)
            throws IOException {

        out.write(text + "\r\n");
        out.flush();
        expect(in, code);
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(
                text.getBytes(StandardCharsets.UTF_8));
    }

    // ---------- SMS: Twilio REST API ----------

    private static void twilioSend(Properties cfg, String to, String text)
            throws Exception {

        String sid = cfg.getProperty("twilio.sid", "").trim();
        String token = cfg.getProperty("twilio.token", "").trim();
        String from = cfg.getProperty("twilio.from", "").trim();

        String url = "https://api.twilio.com/2010-04-01/Accounts/"
                + sid + "/Messages.json";

        String form = "To=" + enc(normalizePhone(to))
                + "&From=" + enc(from)
                + "&Body=" + enc(text);

        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Basic " + base64(sid + ":" + token))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();

        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() / 100 != 2) {
            throw new IOException("Twilio HTTP " + response.statusCode());
        }
    }

    // 10-digit numbers get the India code (+91); others need their own "+"
    static String normalizePhone(String phone) {

        String p = phone.replaceAll("[\\s-]", "");

        if (p.startsWith("+")) {
            return p;
        }

        if (p.matches("\\d{10}")) {
            return "+91" + p;
        }

        return "+" + p;
    }

    private static String enc(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    // ================= LOG =================

    private static String clean(String text) {
        return text == null ? "" : text.replaceAll("[\\t\\r\\n]+", " ");
    }

    private static synchronized void log(String studentId, String channel,
                                         String status, String subject) {

        String time = LocalDateTime.now().format(
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        FileHandler.appendNotification(
                time + "\t" + clean(studentId) + "\t" + channel
                + "\t" + clean(status) + "\t" + clean(subject));
    }

    // Newest first: {time, channel, status, subject}
    public static ArrayList<String[]> getRecent(String studentId, int max) {

        ArrayList<String[]> all = new ArrayList<>();

        for (String line : FileHandler.loadNotificationLines()) {

            String[] p = line.split("\t", 5);

            if (p.length == 5 && p[1].equals(studentId)) {
                all.add(new String[]{p[0], p[2], p[3], p[4]});
            }
        }

        ArrayList<String[]> recent = new ArrayList<>();

        for (int i = all.size() - 1; i >= 0 && recent.size() < max; i--) {
            recent.add(all.get(i));
        }

        return recent;
    }
}