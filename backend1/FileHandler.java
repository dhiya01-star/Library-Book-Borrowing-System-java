import java.io.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

public class FileHandler {

    private static final String BOOK_FILE = "books.txt";
    private static final String USER_FILE = "users.txt";
    private static final String BORROW_FILE = "borrow_records.txt";

    // Save books to file
    public static void saveBooks(ArrayList<Book> books) {

        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(BOOK_FILE))) {

            for (Book book : books) {
                writer.write(book.toString());
                writer.newLine();
            }

        } catch (IOException e) {
            System.out.println("Error saving books: " + e.getMessage());
        }
    }

    // Load books from file
    // Supports 3 formats:
    //   10 fields - newest (with totalCopies, availableCopies)
    //    8 fields - genre/isbn/rating, 1 copy
    //    4 fields - oldest, 1 copy
    public static ArrayList<Book> loadBooks() {

        ArrayList<Book> books = new ArrayList<>();

        File file = new File(BOOK_FILE);

        if (!file.exists()) {
            return books;
        }

        try (BufferedReader reader = new BufferedReader(
                new FileReader(BOOK_FILE))) {

            String line;

            while ((line = reader.readLine()) != null) {

                if (line.trim().isEmpty()) {
                    continue;
                }

                String[] data = line.split(",", 10);

                if (data.length >= 10) {

                    int id = Integer.parseInt(data[0]);
                    String title = data[1];
                    String author = data[2];
                    String genre = data[4];
                    String isbn = data[5];
                    double ratingTotal = Double.parseDouble(data[6]);
                    int ratingCount = Integer.parseInt(data[7]);
                    int totalCopies = Integer.parseInt(data[8].trim());
                    int availableCopies = Integer.parseInt(data[9].trim());

                    Book book = new Book(id, title, author, genre, isbn);
                    book.setRatingData(ratingTotal, ratingCount);
                    book.setCopies(totalCopies, availableCopies);

                    books.add(book);

                } else if (data.length >= 8) {

                    int id = Integer.parseInt(data[0]);
                    String title = data[1];
                    String author = data[2];
                    boolean available = Boolean.parseBoolean(data[3]);
                    String genre = data[4];
                    String isbn = data[5];
                    double ratingTotal = Double.parseDouble(data[6]);
                    int ratingCount = Integer.parseInt(data[7]);

                    Book book = new Book(id, title, author, genre, isbn);
                    book.setCopies(1, available ? 1 : 0);
                    book.setRatingData(ratingTotal, ratingCount);

                    books.add(book);

                } else if (data.length == 4) {

                    // Old format fallback (no genre/isbn/rating yet)
                    int id = Integer.parseInt(data[0]);
                    String title = data[1];
                    String author = data[2];
                    boolean available = Boolean.parseBoolean(data[3]);

                    Book book = new Book(id, title, author);
                    book.setCopies(1, available ? 1 : 0);

                    books.add(book);
                }
            }

        } catch (IOException | NumberFormatException e) {
            System.out.println("Error loading books: " + e.getMessage());
        }

        return books;
    }

    // Save users to file
    public static void saveUser(User user) {

        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(USER_FILE, true))) {

            writer.write(
                    user.getUserId() + "," +
                    user.getName() + "," +
                    user.getRole()
            );

            writer.newLine();

        } catch (IOException e) {
            System.out.println("Error saving user: " + e.getMessage());
        }
    }

    // Save borrowing record (append one line)
    public static void saveBorrowRecord(BorrowRecord record) {

        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(BORROW_FILE, true))) {

            writer.write(record.toString());
            writer.newLine();

        } catch (IOException e) {
            System.out.println(
                    "Error saving borrow record: " + e.getMessage()
            );
        }
    }

    // Save all borrow records (rewrites the file)
    public static void saveBorrowRecords(
            ArrayList<BorrowRecord> records) {

        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(BORROW_FILE))) {

            for (BorrowRecord record : records) {
                writer.write(record.toString());
                writer.newLine();
            }

        } catch (IOException e) {
            System.out.println(
                    "Error saving borrow records: " + e.getMessage()
            );
        }
    }

    // Load borrow records from file
    // Supports 2 formats:
    //   9 fields - newest (requestId first, status last)
    //   7 fields - old format. These were direct borrows, so they
    //              load as APPROVED (or RETURNED if already returned)
    //              and get a new requestId.
    public static ArrayList<BorrowRecord> loadBorrowRecords() {

        ArrayList<BorrowRecord> records = new ArrayList<>();

        File file = new File(BORROW_FILE);

        if (!file.exists()) {
            return records;
        }

        int highestId = 0;

        try (BufferedReader reader = new BufferedReader(
                new FileReader(BORROW_FILE))) {

            String line;

            while ((line = reader.readLine()) != null) {

                if (line.trim().isEmpty()) {
                    continue;
                }

                String[] data = line.split(",", 9);

                if (data.length == 9) {

                    int requestId = Integer.parseInt(data[0]);
                    String studentId = data[1];
                    int bookId = Integer.parseInt(data[2]);
                    String bookTitle = data[3];

                    records.add(new BorrowRecord(
                            requestId,
                            studentId,
                            bookId,
                            bookTitle,
                            parseDate(data[4]),
                            parseDate(data[5]),
                            parseDate(data[6]),
                            Boolean.parseBoolean(data[7]),
                            data[8].trim()
                    ));

                    if (requestId > highestId) {
                        highestId = requestId;
                    }

                } else if (data.length == 7) {

                    boolean returned = Boolean.parseBoolean(data[6]);

                    records.add(new BorrowRecord(
                            0, // real id is given below
                            data[0],
                            Integer.parseInt(data[1]),
                            data[2],
                            parseDate(data[3]),
                            parseDate(data[4]),
                            parseDate(data[5]),
                            returned,
                            returned
                                    ? BorrowRecord.RETURNED
                                    : BorrowRecord.APPROVED
                    ));
                }
            }

        } catch (IOException | NumberFormatException e) {

            System.out.println(
                    "Error loading borrow records: " + e.getMessage()
            );
        }

        // Give old-format records a unique requestId
        ArrayList<BorrowRecord> fixed = new ArrayList<>();

        for (BorrowRecord r : records) {

            if (r.getRequestId() == 0) {

                highestId++;

                r = new BorrowRecord(
                        highestId,
                        r.getStudentId(),
                        r.getBookId(),
                        r.getBookTitle(),
                        r.getBorrowDate(),
                        r.getDueDate(),
                        r.getReturnDate(),
                        r.isReturned(),
                        r.getStatus()
                );
            }

            fixed.add(r);
        }

        return fixed;
    }

    private static LocalDate parseDate(String text) {

        if (text == null) {
            return null;
        }

        text = text.trim();

        if (text.isEmpty() || text.equals("null")) {
            return null;
        }

        return LocalDate.parse(text);
    }

    // ================= WAITING LIST / CONTACTS / NOTIFICATIONS =================

    private static final String WAITLIST_FILE = "waitlist.txt";
    private static final String CONTACT_FILE = "contacts.txt";
    private static final String NOTIFICATION_FILE = "notifications.txt";
    private static final String REMINDER_FILE = "reminders_sent.txt";

    // Save the whole waiting list (rewrites the file)
    public static synchronized void saveWaitlist(
            ArrayList<WaitlistEntry> entries) {

        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(WAITLIST_FILE))) {

            for (WaitlistEntry entry : entries) {
                writer.write(entry.toString());
                writer.newLine();
            }

        } catch (IOException e) {
            System.out.println("Error saving waiting list: " + e.getMessage());
        }
    }

    // Format: entryId,studentId,bookId,joinedDate,notifiedDate,status,title
    public static synchronized ArrayList<WaitlistEntry> loadWaitlist() {

        ArrayList<WaitlistEntry> entries = new ArrayList<>();

        File file = new File(WAITLIST_FILE);

        if (!file.exists()) {
            return entries;
        }

        try (BufferedReader reader = new BufferedReader(
                new FileReader(WAITLIST_FILE))) {

            String line;

            while ((line = reader.readLine()) != null) {

                if (line.trim().isEmpty()) {
                    continue;
                }

                String[] data = line.split(",", 7);

                if (data.length == 7) {

                    entries.add(new WaitlistEntry(
                            Integer.parseInt(data[0]),
                            data[1],
                            Integer.parseInt(data[2]),
                            data[6],
                            parseDate(data[3]),
                            parseDate(data[4]),
                            data[5].trim()
                    ));
                }
            }

        } catch (IOException | NumberFormatException e) {
            System.out.println("Error loading waiting list: " + e.getMessage());
        }

        return entries;
    }

    // Save all contacts (rewrites the file)
    public static synchronized void saveContacts(ArrayList<Contact> contacts) {

        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(CONTACT_FILE))) {

            for (Contact contact : contacts) {
                writer.write(contact.toString());
                writer.newLine();
            }

        } catch (IOException e) {
            System.out.println("Error saving contacts: " + e.getMessage());
        }
    }

    // Format: studentId,emailEnabled,smsEnabled,phone,email
    public static synchronized ArrayList<Contact> loadContacts() {

        ArrayList<Contact> contacts = new ArrayList<>();

        File file = new File(CONTACT_FILE);

        if (!file.exists()) {
            return contacts;
        }

        try (BufferedReader reader = new BufferedReader(
                new FileReader(CONTACT_FILE))) {

            String line;

            while ((line = reader.readLine()) != null) {

                if (line.trim().isEmpty()) {
                    continue;
                }

                String[] data = line.split(",", 5);

                if (data.length == 5) {

                    contacts.add(new Contact(
                            data[0],
                            data[4],
                            data[3],
                            Boolean.parseBoolean(data[1]),
                            Boolean.parseBoolean(data[2])
                    ));
                }
            }

        } catch (IOException e) {
            System.out.println("Error loading contacts: " + e.getMessage());
        }

        return contacts;
    }

    // Notification log (one line per attempt)
    public static synchronized void appendNotification(String line) {

        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(NOTIFICATION_FILE, true))) {

            writer.write(line);
            writer.newLine();

        } catch (IOException e) {
            System.out.println("Error saving notification: " + e.getMessage());
        }
    }

    public static synchronized ArrayList<String> loadNotificationLines() {

        ArrayList<String> lines = new ArrayList<>();

        File file = new File(NOTIFICATION_FILE);

        if (!file.exists()) {
            return lines;
        }

        try (BufferedReader reader = new BufferedReader(
                new FileReader(NOTIFICATION_FILE))) {

            String line;

            while ((line = reader.readLine()) != null) {
                if (!line.trim().isEmpty()) {
                    lines.add(line);
                }
            }

        } catch (IOException e) {
            System.out.println("Error loading notifications: " + e.getMessage());
        }

        return lines;
    }

    // Reminder keys already sent, so a student gets each reminder only once
    public static synchronized Set<String> loadSentReminders() {

        Set<String> keys = new HashSet<>();

        File file = new File(REMINDER_FILE);

        if (!file.exists()) {
            return keys;
        }

        try (BufferedReader reader = new BufferedReader(
                new FileReader(REMINDER_FILE))) {

            String line;

            while ((line = reader.readLine()) != null) {
                if (!line.trim().isEmpty()) {
                    keys.add(line.trim());
                }
            }

        } catch (IOException e) {
            System.out.println("Error loading reminders: " + e.getMessage());
        }

        return keys;
    }

    public static synchronized void appendSentReminder(String key) {

        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(REMINDER_FILE, true))) {

            writer.write(key);
            writer.newLine();

        } catch (IOException e) {
            System.out.println("Error saving reminder: " + e.getMessage());
        }
    }

}