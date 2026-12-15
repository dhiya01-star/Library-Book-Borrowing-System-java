import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class Main {

    private static final int PORT = 8080;
    private static LibraryService library = new LibraryService();

    public static void main(String[] args) throws Exception {

        HttpServer server = HttpServer.create(
                new InetSocketAddress(PORT), 0
        );

        // Frontend
        server.createContext("/", Main::handleRequest);

        // Backend APIs
        server.createContext("/api/books", Main::handleBooks);
        server.createContext("/api/borrow", Main::handleBorrow);
        server.createContext("/api/return", Main::handleReturn);
        server.createContext("/api/history", Main::handleHistory);
        server.createContext("/api/rate", Main::handleRate);
        server.createContext("/api/alerts", Main::handleAlerts);

        // Librarian panel APIs
        server.createContext("/api/admin/addBook", Main::handleAddBook);
        server.createContext("/api/admin/updateBook", Main::handleUpdateBook);
        server.createContext("/api/admin/deleteBook", Main::handleDeleteBook);
        server.createContext("/api/admin/allhistory", Main::handleAllHistory);
        server.createContext("/api/admin/addCopies", Main::handleAddCopies);
        server.createContext("/api/admin/requests", Main::handleRequests);
        server.createContext("/api/admin/approve", Main::handleApprove);
        server.createContext("/api/admin/reject", Main::handleReject);
        server.createContext("/api/admin/waitlist", Main::handleAdminWaitlist);

        // Waiting list, notification settings, notification log
        server.createContext("/api/waitlist", Main::handleWaitlist);
        server.createContext("/api/contact", Main::handleContact);
        server.createContext("/api/notifications", Main::handleNotifications);

        server.setExecutor(null);
        server.start();

        System.out.println("=================================");
        System.out.println(" LibraryHub Server Started!");
        System.out.println(" http://localhost:" + PORT);
        System.out.println("=================================");

        startReminderTimer();

        openBrowser("http://localhost:" + PORT);
    }

    // ================= BACKGROUND TIMER =================
    // Every hour: expire old waiting-list holds, pass free copies to the
    // next student, and send due-soon / overdue reminders (email / SMS).

    private static void startReminderTimer() {

        ScheduledExecutorService timer =
                Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread t = new Thread(r, "reminder-timer");
                    t.setDaemon(true);
                    return t;
                });

        timer.scheduleAtFixedRate(() -> {
            try {
                library.processAllWaitlists();
                library.sendDueReminders();
            } catch (Exception e) {
                System.out.println("Reminder timer error: " + e.getMessage());
            }
        }, 10, 3600, TimeUnit.SECONDS);
    }

    // ================= FRONTEND =================

    private static void handleRequest(HttpExchange exchange)
            throws IOException {

        String requestPath = exchange.getRequestURI().getPath();

        if (requestPath.equals("/")) {
            requestPath = "/index.html";
        }

        Path frontendPath = Paths.get(
                "..",
                "Frontend",
                requestPath.substring(1)
        ).normalize();

        Path frontendFolder = Paths.get(
                "..",
                "Frontend"
        ).toAbsolutePath().normalize();

        if (!frontendPath.toAbsolutePath().normalize()
                .startsWith(frontendFolder)) {

            sendResponse(exchange, 403, "Forbidden");
            return;
        }

        if (!Files.exists(frontendPath)
                || Files.isDirectory(frontendPath)) {

            sendResponse(exchange, 404, "404 - File Not Found");
            return;
        }

        byte[] fileData = Files.readAllBytes(frontendPath);

        exchange.getResponseHeaders().set(
                "Content-Type",
                getContentType(frontendPath.toString())
        );

        exchange.sendResponseHeaders(200, fileData.length);

        OutputStream output = exchange.getResponseBody();
        output.write(fileData);
        output.close();
    }

    // ================= GET BOOKS =================

    private static void handleBooks(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("GET")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        StringBuilder json = new StringBuilder("[");
        boolean first = true;

        for (Book book : library.getBooks()) {

            if (!first) {
                json.append(",");
            }

            json.append("{")
                    .append("\"id\":").append(book.getBookId()).append(",")
                    .append("\"title\":\"")
                    .append(escapeJson(book.getTitle()))
                    .append("\",")
                    .append("\"author\":\"")
                    .append(escapeJson(book.getAuthor()))
                    .append("\",")
                    .append("\"available\":")
                    .append(book.isAvailable())
                    .append(",")
                    .append("\"totalCopies\":")
                    .append(book.getTotalCopies())
                    .append(",")
                    .append("\"availableCopies\":")
                    .append(book.getAvailableCopies())
                    .append(",")
                    .append("\"genre\":\"")
                    .append(escapeJson(book.getGenre()))
                    .append("\",")
                    .append("\"isbn\":\"")
                    .append(escapeJson(book.getIsbn()))
                    .append("\",")
                    .append("\"avgRating\":")
                    .append(book.getAverageRating())
                    .append(",")
                    .append("\"ratingCount\":")
                    .append(book.getRatingCount())
                    .append(",")
                    .append("\"reserved\":")
                    .append(library.getReservedCopies(book.getBookId()))
                    .append(",")
                    .append("\"waiting\":")
                    .append(library.countWaiting(book.getBookId()))
                    .append("}");

            first = false;
        }

        json.append("]");

        sendJson(exchange, 200, json.toString());
    }

    // ================= REQUEST TO BORROW (student) =================
    // The book is NOT borrowed yet. A PENDING request is created and
    // the librarian must approve it.

    private static void handleBorrow(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("POST")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();

        String studentId = getParameter(query, "studentId");
        String bookIdText = getParameter(query, "bookId");

        if (studentId == null || bookIdText == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing studentId or bookId\"}");
            return;
        }

        try {

            int bookId = Integer.parseInt(bookIdText);

            BorrowRecord record =
                    library.requestBorrow(studentId, bookId);

            String response =
                    "{"
                    + "\"success\":true,"
                    + "\"message\":\"Request sent to the librarian\","
                    + "\"status\":\"" + record.getStatus() + "\","
                    + "\"requestId\":" + record.getRequestId() + ","
                    + "\"book\":\""
                    + escapeJson(record.getBookTitle())
                    + "\""
                    + "}";

            sendJson(exchange, 200, response);

        } catch (BookNotFoundException | OverdueBookException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\""
                    + escapeJson(e.getMessage())
                    + "\"}");

        } catch (NumberFormatException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Invalid book ID\"}");
        }
    }

    // ================= RETURN BOOK =================

    private static void handleReturn(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("POST")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();

        String studentId = getParameter(query, "studentId");
        String bookIdText = getParameter(query, "bookId");

        if (studentId == null || bookIdText == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing studentId or bookId\"}");
            return;
        }

        try {

            int bookId = Integer.parseInt(bookIdText);

            long fine =
                    library.returnBook(studentId, bookId);

            String response =
                    "{"
                    + "\"success\":true,"
                    + "\"message\":\"Book returned successfully\","
                    + "\"fine\":"
                    + fine
                    + "}";

            sendJson(exchange, 200, response);

        } catch (BookNotFoundException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\""
                    + escapeJson(e.getMessage())
                    + "\"}");

        } catch (NumberFormatException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Invalid book ID\"}");
        }
    }

    // ================= BORROWING HISTORY =================

    private static void handleHistory(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("GET")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();

        String studentId = getParameter(query, "studentId");

        if (studentId == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing studentId\"}");
            return;
        }

        StringBuilder json = new StringBuilder("[");
        boolean first = true;

        for (BorrowRecord record : library.getBorrowRecords()) {

            if (!record.getStudentId().equals(studentId)) {
                continue;
            }

            if (!first) {
                json.append(",");
            }

            json.append("{")
                    .append("\"requestId\":")
                    .append(record.getRequestId()).append(",")
                    .append("\"bookId\":").append(record.getBookId()).append(",")
                    .append("\"bookTitle\":\"")
                    .append(escapeJson(record.getBookTitle()))
                    .append("\",")
                    .append("\"status\":\"")
                    .append(record.getStatus())
                    .append("\",")
                    .append("\"borrowDate\":\"")
                    .append(record.getBorrowDateText())
                    .append("\",")
                    .append("\"dueDate\":\"")
                    .append(record.getDueDateText())
                    .append("\",")
                    .append("\"returnDate\":\"")
                    .append(record.getReturnDateText())
                    .append("\",")
                    .append("\"returned\":")
                    .append(record.isReturned())
                    .append(",")
                    .append("\"fine\":")
                    .append(record.calculateFine())
                    .append("}");

            first = false;
        }

        json.append("]");

        sendJson(exchange, 200, json.toString());
    }

    // ================= ALERTS (student) =================
    // dueSoon = due within 2 days (or today), overdue = due date missed

    private static void handleAlerts(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("GET")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();

        String studentId = getParameter(query, "studentId");

        if (studentId == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing studentId\"}");
            return;
        }

        String json = "{"
                + "\"dueSoon\":"
                + alertsToJson(library.getDueSoon(studentId))
                + ","
                + "\"overdue\":"
                + alertsToJson(library.getOverdue(studentId))
                + "}";

        sendJson(exchange, 200, json);
    }

    private static String alertsToJson(ArrayList<BorrowRecord> records) {

        StringBuilder json = new StringBuilder("[");
        boolean first = true;

        for (BorrowRecord record : records) {

            if (!first) {
                json.append(",");
            }

            json.append("{")
                    .append("\"bookId\":").append(record.getBookId()).append(",")
                    .append("\"bookTitle\":\"")
                    .append(escapeJson(record.getBookTitle()))
                    .append("\",")
                    .append("\"dueDate\":\"")
                    .append(record.getDueDateText())
                    .append("\",")
                    .append("\"daysLeft\":")
                    .append(record.daysLeft())
                    .append(",")
                    .append("\"fine\":")
                    .append(record.calculateFine())
                    .append("}");

            first = false;
        }

        json.append("]");

        return json.toString();
    }

    // ================= RATE BOOK =================

    private static void handleRate(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("POST")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();

        String bookIdText = getParameter(query, "bookId");
        String ratingText = getParameter(query, "rating");

        if (bookIdText == null || ratingText == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing bookId or rating\"}");
            return;
        }

        try {

            int bookId = Integer.parseInt(bookIdText);
            int rating = Integer.parseInt(ratingText);

            library.rateBook(bookId, rating);

            sendJson(exchange, 200,
                    "{\"success\":true,\"message\":\"Rating submitted\"}");

        } catch (BookNotFoundException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\""
                    + escapeJson(e.getMessage())
                    + "\"}");

        } catch (NumberFormatException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Invalid bookId or rating\"}");
        }
    }

    // ================= LIBRARIAN: ADD BOOK =================

    private static void handleAddBook(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("POST")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();

        String title = getParameter(query, "title");
        String author = getParameter(query, "author");
        String genre = getParameter(query, "genre");
        String isbn = getParameter(query, "isbn");
        String copiesText = getParameter(query, "copies");

        if (title == null || author == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing title or author\"}");
            return;
        }

        if (genre == null) {
            genre = "General";
        }

        if (isbn == null) {
            isbn = "N/A";
        }

        int copies = 1;

        if (copiesText != null) {
            try {
                copies = Integer.parseInt(copiesText.trim());
            } catch (NumberFormatException e) {
                copies = 1;
            }
        }

        Book book = library.addNewBook(title, author, genre, isbn, copies);

        sendJson(exchange, 200,
                "{\"success\":true,\"message\":\"Book added\",\"id\":"
                + book.getBookId() + "}");
    }

    // ================= LIBRARIAN: ADD COPIES =================

    private static void handleAddCopies(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("POST")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();

        String bookIdText = getParameter(query, "bookId");
        String countText = getParameter(query, "count");

        if (bookIdText == null || countText == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing bookId or count\"}");
            return;
        }

        try {

            int bookId = Integer.parseInt(bookIdText);
            int count = Integer.parseInt(countText.trim());

            Book book = library.addCopies(bookId, count);

            sendJson(exchange, 200,
                    "{\"success\":true,\"message\":\"Copies added\","
                    + "\"totalCopies\":" + book.getTotalCopies() + ","
                    + "\"availableCopies\":" + book.getAvailableCopies()
                    + "}");

        } catch (BookNotFoundException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\""
                    + escapeJson(e.getMessage())
                    + "\"}");

        } catch (NumberFormatException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Invalid bookId or count\"}");
        }
    }

    // ================= LIBRARIAN: PENDING REQUESTS =================

    private static void handleRequests(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("GET")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        StringBuilder json = new StringBuilder("[");
        boolean first = true;

        for (BorrowRecord record : library.getPendingRequests()) {

            if (!first) {
                json.append(",");
            }

            int available = 0;
            int total = 0;

            try {
                Book book = library.findBook(record.getBookId());
                available = book.getAvailableCopies();
                total = book.getTotalCopies();
            } catch (BookNotFoundException ignored) {
            }

            json.append("{")
                    .append("\"requestId\":")
                    .append(record.getRequestId()).append(",")
                    .append("\"studentId\":\"")
                    .append(escapeJson(record.getStudentId()))
                    .append("\",")
                    .append("\"bookId\":").append(record.getBookId()).append(",")
                    .append("\"bookTitle\":\"")
                    .append(escapeJson(record.getBookTitle()))
                    .append("\",")
                    .append("\"requestDate\":\"")
                    .append(record.getBorrowDateText())
                    .append("\",")
                    .append("\"availableCopies\":").append(available).append(",")
                    .append("\"totalCopies\":").append(total)
                    .append("}");

            first = false;
        }

        json.append("]");

        sendJson(exchange, 200, json.toString());
    }

    // ================= LIBRARIAN: APPROVE / REJECT =================

    private static void handleApprove(HttpExchange exchange)
            throws IOException {

        handleDecision(exchange, true);
    }

    private static void handleReject(HttpExchange exchange)
            throws IOException {

        handleDecision(exchange, false);
    }

    private static void handleDecision(
            HttpExchange exchange,
            boolean approve) throws IOException {

        if (!exchange.getRequestMethod().equals("POST")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();

        String requestIdText = getParameter(query, "requestId");

        if (requestIdText == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing requestId\"}");
            return;
        }

        try {

            int requestId = Integer.parseInt(requestIdText);

            BorrowRecord record = approve
                    ? library.approveRequest(requestId)
                    : library.rejectRequest(requestId);

            sendJson(exchange, 200,
                    "{\"success\":true,\"message\":\""
                    + (approve ? "Request approved" : "Request rejected")
                    + "\",\"status\":\"" + record.getStatus() + "\"}");

        } catch (BookNotFoundException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\""
                    + escapeJson(e.getMessage())
                    + "\"}");

        } catch (NumberFormatException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Invalid requestId\"}");
        }
    }

    // ================= LIBRARIAN: UPDATE BOOK =================

    private static void handleUpdateBook(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("POST")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();

        String bookIdText = getParameter(query, "bookId");
        String title = getParameter(query, "title");
        String author = getParameter(query, "author");
        String genre = getParameter(query, "genre");
        String isbn = getParameter(query, "isbn");

        if (bookIdText == null || title == null || author == null
                || genre == null || isbn == null) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing fields\"}");
            return;
        }

        try {

            int bookId = Integer.parseInt(bookIdText);

            library.updateBook(bookId, title, author, genre, isbn);

            sendJson(exchange, 200,
                    "{\"success\":true,\"message\":\"Book updated\"}");

        } catch (BookNotFoundException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\""
                    + escapeJson(e.getMessage())
                    + "\"}");

        } catch (NumberFormatException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Invalid bookId\"}");
        }
    }

    // ================= LIBRARIAN: DELETE BOOK =================

    private static void handleDeleteBook(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("POST")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();

        String bookIdText = getParameter(query, "bookId");

        if (bookIdText == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing bookId\"}");
            return;
        }

        try {

            int bookId = Integer.parseInt(bookIdText);

            library.deleteBook(bookId);

            sendJson(exchange, 200,
                    "{\"success\":true,\"message\":\"Book deleted\"}");

        } catch (BookNotFoundException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\""
                    + escapeJson(e.getMessage())
                    + "\"}");

        } catch (NumberFormatException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Invalid bookId\"}");
        }
    }

    // ================= LIBRARIAN: ALL STUDENTS' HISTORY =================

    private static void handleAllHistory(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("GET")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        StringBuilder json = new StringBuilder("[");
        boolean first = true;

        for (BorrowRecord record : library.getBorrowRecords()) {

            if (!first) {
                json.append(",");
            }

            json.append("{")
                    .append("\"requestId\":")
                    .append(record.getRequestId()).append(",")
                    .append("\"studentId\":\"")
                    .append(escapeJson(record.getStudentId()))
                    .append("\",")
                    .append("\"bookId\":").append(record.getBookId()).append(",")
                    .append("\"bookTitle\":\"")
                    .append(escapeJson(record.getBookTitle()))
                    .append("\",")
                    .append("\"status\":\"")
                    .append(record.getStatus())
                    .append("\",")
                    .append("\"borrowDate\":\"")
                    .append(record.getBorrowDateText())
                    .append("\",")
                    .append("\"dueDate\":\"")
                    .append(record.getDueDateText())
                    .append("\",")
                    .append("\"returned\":")
                    .append(record.isReturned())
                    .append(",")
                    .append("\"fine\":")
                    .append(record.calculateFine())
                    .append("}");

            first = false;
        }

        json.append("]");

        sendJson(exchange, 200, json.toString());
    }

    // ================= WAITING LIST (student) =================
    //  GET  /api/waitlist?studentId=X            -> the student's entries
    //  POST /api/waitlist/join?studentId=X&bookId=N
    //  POST /api/waitlist/leave?studentId=X&bookId=N

    private static void handleWaitlist(HttpExchange exchange)
            throws IOException {

        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        String query = exchange.getRequestURI().getRawQuery();

        String studentId = getParameter(query, "studentId");

        if (studentId == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing studentId\"}");
            return;
        }

        if (path.equals("/api/waitlist") && method.equals("GET")) {

            sendJson(exchange, 200,
                    waitlistToJson(library.getStudentWaitlist(studentId)));
            return;
        }

        if (!method.equals("POST")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String bookIdText = getParameter(query, "bookId");

        if (bookIdText == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing bookId\"}");
            return;
        }

        try {

            int bookId = Integer.parseInt(bookIdText);

            if (path.endsWith("/join")) {

                WaitlistEntry entry = library.joinWaitlist(studentId, bookId);

                int position = library.getPosition(entry);

                sendJson(exchange, 200,
                        "{\"success\":true,"
                        + "\"message\":\"You are number " + position
                        + " on the waiting list for "
                        + escapeJson(entry.getBookTitle())
                        + ". You will be notified when a copy is free.\","
                        + "\"position\":" + position + ","
                        + "\"hasContact\":" + Notifier.hasContact(studentId)
                        + "}");

            } else if (path.endsWith("/leave")) {

                library.leaveWaitlist(studentId, bookId);

                sendJson(exchange, 200,
                        "{\"success\":true,"
                        + "\"message\":\"You left the waiting list\"}");

            } else {
                sendResponse(exchange, 404, "404 - Not Found");
            }

        } catch (BookNotFoundException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\""
                    + escapeJson(e.getMessage())
                    + "\"}");

        } catch (NumberFormatException e) {

            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Invalid book ID\"}");
        }
    }

    // ================= LIBRARIAN: WAITING LIST =================

    private static void handleAdminWaitlist(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("GET")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        sendJson(exchange, 200,
                waitlistToJson(library.getAllActiveWaitlist()));
    }

    private static String waitlistToJson(ArrayList<WaitlistEntry> entries) {

        StringBuilder json = new StringBuilder("[");
        boolean first = true;

        for (WaitlistEntry entry : entries) {

            if (!first) {
                json.append(",");
            }

            json.append("{")
                    .append("\"entryId\":")
                    .append(entry.getEntryId()).append(",")
                    .append("\"studentId\":\"")
                    .append(escapeJson(entry.getStudentId()))
                    .append("\",")
                    .append("\"bookId\":")
                    .append(entry.getBookId()).append(",")
                    .append("\"bookTitle\":\"")
                    .append(escapeJson(entry.getBookTitle()))
                    .append("\",")
                    .append("\"status\":\"")
                    .append(entry.getStatus())
                    .append("\",")
                    .append("\"position\":")
                    .append(library.getPosition(entry)).append(",")
                    .append("\"joinedDate\":\"")
                    .append(entry.getJoinedDateText())
                    .append("\",")
                    .append("\"holdUntil\":\"")
                    .append(entry.getHoldUntilText())
                    .append("\"}");

            first = false;
        }

        json.append("]");

        return json.toString();
    }

    // ================= NOTIFICATION SETTINGS (student) =================
    //  GET  /api/contact?studentId=X
    //  POST /api/contact?studentId=X&email=..&phone=..&emailEnabled=..&smsEnabled=..

    private static void handleContact(HttpExchange exchange)
            throws IOException {

        String method = exchange.getRequestMethod();
        String query = exchange.getRequestURI().getRawQuery();

        String studentId = getParameter(query, "studentId");

        if (studentId == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing studentId\"}");
            return;
        }

        if (method.equals("GET")) {

            Contact c = Notifier.getContact(studentId);

            sendJson(exchange, 200,
                    "{"
                    + "\"email\":\""
                    + escapeJson(c == null ? "" : c.getEmail()) + "\","
                    + "\"phone\":\""
                    + escapeJson(c == null ? "" : c.getPhone()) + "\","
                    + "\"emailEnabled\":"
                    + (c == null || c.isEmailEnabled()) + ","
                    + "\"smsEnabled\":"
                    + (c != null && c.isSmsEnabled()) + ","
                    + "\"emailConfigured\":" + Notifier.isEmailConfigured() + ","
                    + "\"smsConfigured\":" + Notifier.isSmsConfigured()
                    + "}");
            return;
        }

        if (!method.equals("POST")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String email = getParameter(query, "email");
        String phone = getParameter(query, "phone");

        email = email == null ? "" : email.trim();
        phone = phone == null ? "" : phone.trim().replaceAll("[\\s-]", "");

        boolean emailOn = "true".equals(getParameter(query, "emailEnabled"));
        boolean smsOn = "true".equals(getParameter(query, "smsEnabled"));

        if (!email.isEmpty() && !email.matches("[^@\\s,]+@[^@\\s,]+\\.[^@\\s,]+")) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Enter a valid email address\"}");
            return;
        }

        if (!phone.isEmpty() && !phone.matches("\\+?\\d{10,15}")) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Enter a valid phone number (10 to 15 digits)\"}");
            return;
        }

        if (emailOn && email.isEmpty()) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Enter an email address or turn off email alerts\"}");
            return;
        }

        if (smsOn && phone.isEmpty()) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Enter a phone number or turn off SMS alerts\"}");
            return;
        }

        Notifier.saveContact(
                new Contact(studentId, email, phone, emailOn, smsOn));

        sendJson(exchange, 200,
                "{\"success\":true,\"message\":\"Notification settings saved\"}");
    }

    // ================= RECENT NOTIFICATIONS (student) =================

    private static void handleNotifications(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equals("GET")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String query = exchange.getRequestURI().getRawQuery();

        String studentId = getParameter(query, "studentId");

        if (studentId == null) {
            sendJson(exchange, 400,
                    "{\"success\":false,\"message\":\"Missing studentId\"}");
            return;
        }

        StringBuilder json = new StringBuilder("[");
        boolean first = true;

        for (String[] n : Notifier.getRecent(studentId, 10)) {

            if (!first) {
                json.append(",");
            }

            json.append("{")
                    .append("\"time\":\"").append(escapeJson(n[0])).append("\",")
                    .append("\"channel\":\"").append(escapeJson(n[1])).append("\",")
                    .append("\"status\":\"").append(escapeJson(n[2])).append("\",")
                    .append("\"subject\":\"").append(escapeJson(n[3])).append("\"")
                    .append("}");

            first = false;
        }

        json.append("]");

        sendJson(exchange, 200, json.toString());
    }

    // ================= HELPER METHODS =================

    // The query must be the RAW (still encoded) query string.
    // Each value is URL-decoded here, so spaces, '&' and non-English
    // characters in titles and names now arrive correctly.
    private static String getParameter(
            String query,
            String parameter) {

        if (query == null) {
            return null;
        }

        String[] parameters = query.split("&");

        for (String param : parameters) {

            String[] pair = param.split("=", 2);

            if (pair.length == 2
                    && pair[0].equals(parameter)) {

                try {
                    return URLDecoder.decode(
                            pair[1],
                            StandardCharsets.UTF_8.name()
                    );
                } catch (UnsupportedEncodingException
                         | IllegalArgumentException e) {
                    return pair[1];
                }
            }
        }

        return null;
    }

    private static void sendJson(
            HttpExchange exchange,
            int statusCode,
            String json) throws IOException {

        byte[] response =
                json.getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type",
                "application/json"
        );

        exchange.getResponseHeaders().set(
                "Access-Control-Allow-Origin",
                "*"
        );

        exchange.sendResponseHeaders(
                statusCode,
                response.length
        );

        OutputStream output =
                exchange.getResponseBody();

        output.write(response);
        output.close();
    }

    private static void sendResponse(
            HttpExchange exchange,
            int statusCode,
            String message) throws IOException {

        byte[] response =
                message.getBytes(StandardCharsets.UTF_8);

        exchange.sendResponseHeaders(
                statusCode,
                response.length
        );

        OutputStream output =
                exchange.getResponseBody();

        output.write(response);
        output.close();
    }

    private static String escapeJson(String text) {

        if (text == null) {
            return "";
        }

        return text
                .replace("\\", "\\\\")
                .replace("\"", "\\\"");
    }

    private static String getContentType(
            String fileName) {

        if (fileName.endsWith(".html")) {
            return "text/html";
        }

        if (fileName.endsWith(".css")) {
            return "text/css";
        }

        if (fileName.endsWith(".js")) {
            return "application/javascript";
        }

        if (fileName.endsWith(".png")) {
            return "image/png";
        }

        if (fileName.endsWith(".jpg")
                || fileName.endsWith(".jpeg")) {
            return "image/jpeg";
        }

        if (fileName.endsWith(".gif")) {
            return "image/gif";
        }

        return "application/octet-stream";
    }

    private static void openBrowser(String url) {

        try {

            if (java.awt.Desktop.isDesktopSupported()) {

                java.awt.Desktop.getDesktop().browse(
                        new URI(url)
                );

            } else {
                Runtime.getRuntime().exec(
                        "cmd /c start " + url
                );
            }

        } catch (Exception e) {

            System.out.println(
                    "Could not open browser automatically."
            );

            System.out.println(
                    "Open manually: " + url
            );
        }
    }
}