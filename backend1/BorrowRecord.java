import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

public class BorrowRecord {

    // Request lifecycle:
    // PENDING  -> student asked, waiting for the librarian
    // APPROVED -> librarian approved, book is with the student
    // REJECTED -> librarian said no
    // RETURNED -> student gave the book back
    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String RETURNED = "RETURNED";

    // Students get an alert when a book is due within this many days
    public static final int ALERT_DAYS_BEFORE_DUE = 2;

    private int requestId;
    private String studentId;
    private int bookId;
    private String bookTitle;
    private LocalDate borrowDate;   // request date until approved, then approval date
    private LocalDate dueDate;      // null until the librarian approves
    private LocalDate returnDate;
    private boolean returned;
    private String status;

    // Used when a student REQUESTS a book (waiting for approval).
    // No due date yet - it is set when the librarian approves.
    public BorrowRecord(int requestId, String studentId,
                        int bookId, String bookTitle) {
        this.requestId = requestId;
        this.studentId = studentId;
        this.bookId = bookId;
        this.bookTitle = bookTitle;
        this.borrowDate = LocalDate.now();
        this.dueDate = null;
        this.returnDate = null;
        this.returned = false;
        this.status = PENDING;
    }

    // Used when RELOADING a saved record from file (keeps original data)
    public BorrowRecord(int requestId, String studentId, int bookId,
                        String bookTitle, LocalDate borrowDate,
                        LocalDate dueDate, LocalDate returnDate,
                        boolean returned, String status) {
        this.requestId = requestId;
        this.studentId = studentId;
        this.bookId = bookId;
        this.bookTitle = bookTitle;
        this.borrowDate = borrowDate;
        this.dueDate = dueDate;
        this.returnDate = returnDate;
        this.returned = returned;
        this.status = status;
    }

    // ================= GETTERS =================

    public int getRequestId() {
        return requestId;
    }

    public String getStudentId() {
        return studentId;
    }

    public int getBookId() {
        return bookId;
    }

    public String getBookTitle() {
        return bookTitle;
    }

    public LocalDate getBorrowDate() {
        return borrowDate;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public LocalDate getReturnDate() {
        return returnDate;
    }

    public boolean isReturned() {
        return returned;
    }

    public String getStatus() {
        return status;
    }

    public boolean isPending() {
        return PENDING.equals(status);
    }

    // The student really has the book right now
    public boolean isActive() {
        return APPROVED.equals(status) && !returned;
    }

    // Date as text for JSON ("" when there is no date yet)
    public String getBorrowDateText() {
        return borrowDate == null ? "" : borrowDate.toString();
    }

    public String getDueDateText() {
        return dueDate == null ? "" : dueDate.toString();
    }

    public String getReturnDateText() {
        return returnDate == null ? "" : returnDate.toString();
    }

    // ================= ACTIONS =================

    // Librarian approves: the borrowing period (14 days) starts today
    public void approve() {
        this.status = APPROVED;
        this.borrowDate = LocalDate.now();
        this.dueDate = borrowDate.plusDays(14);
    }

    public void reject() {
        this.status = REJECTED;
    }

    public void returnBook() {
        this.returnDate = LocalDate.now();
        this.returned = true;
        this.status = RETURNED;
    }

    // ================= DUE DATE CHECKS =================

    // Days until the due date (negative = overdue). Only for active books.
    public long daysLeft() {

        if (!isActive() || dueDate == null) {
            return Long.MAX_VALUE;
        }

        return ChronoUnit.DAYS.between(LocalDate.now(), dueDate);
    }

    public boolean isOverdue() {
        return isActive() && daysLeft() < 0;
    }

    // Due today or within the next 2 days (and not yet overdue)
    public boolean isDueSoon() {
        return isActive()
                && daysLeft() >= 0
                && daysLeft() <= ALERT_DAYS_BEFORE_DUE;
    }

    public long calculateFine() {

        if (dueDate == null) {
            return 0;
        }

        if (!APPROVED.equals(status) && !RETURNED.equals(status)) {
            return 0;
        }

        LocalDate endDate;

        if (returned && returnDate != null) {
            endDate = returnDate;
        } else {
            endDate = LocalDate.now();
        }

        if (endDate.isAfter(dueDate)) {
            long lateDays = ChronoUnit.DAYS.between(dueDate, endDate);
            return lateDays * 5;
        }

        return 0;
    }

    // requestId first, status last. FileHandler reads both this format
    // and the old 7-field format.
    @Override
    public String toString() {
        return requestId + "," +
               studentId + "," +
               bookId + "," +
               bookTitle + "," +
               borrowDate + "," +
               dueDate + "," +
               returnDate + "," +
               returned + "," +
               status;
    }
}
