import java.time.LocalDate;

// One student waiting for one book that has no free copy.
//
// WAITING   -> in the queue
// NOTIFIED  -> a copy is free and held for this student (HOLD_DAYS days)
// FULFILLED -> the student requested the book
// CANCELLED -> the student left the list (or the book was deleted)
// EXPIRED   -> the student did not request in time, so the next student is told
public class WaitlistEntry {

    public static final String WAITING = "WAITING";
    public static final String NOTIFIED = "NOTIFIED";
    public static final String FULFILLED = "FULFILLED";
    public static final String CANCELLED = "CANCELLED";
    public static final String EXPIRED = "EXPIRED";

    // How long a free copy is held for the student who was notified
    public static final int HOLD_DAYS = 2;

    private int entryId;
    private String studentId;
    private int bookId;
    private String bookTitle;
    private LocalDate joinedDate;
    private LocalDate notifiedDate;   // null until NOTIFIED
    private String status;

    // New entry: the student joins the queue today
    public WaitlistEntry(int entryId, String studentId,
                         int bookId, String bookTitle) {
        this.entryId = entryId;
        this.studentId = studentId;
        this.bookId = bookId;
        this.bookTitle = bookTitle;
        this.joinedDate = LocalDate.now();
        this.notifiedDate = null;
        this.status = WAITING;
    }

    // Used when RELOADING a saved entry from file
    public WaitlistEntry(int entryId, String studentId, int bookId,
                         String bookTitle, LocalDate joinedDate,
                         LocalDate notifiedDate, String status) {
        this.entryId = entryId;
        this.studentId = studentId;
        this.bookId = bookId;
        this.bookTitle = bookTitle;
        this.joinedDate = joinedDate;
        this.notifiedDate = notifiedDate;
        this.status = status;
    }

    public int getEntryId() { return entryId; }
    public String getStudentId() { return studentId; }
    public int getBookId() { return bookId; }
    public String getBookTitle() { return bookTitle; }
    public LocalDate getJoinedDate() { return joinedDate; }
    public LocalDate getNotifiedDate() { return notifiedDate; }
    public String getStatus() { return status; }

    public boolean isWaiting() { return WAITING.equals(status); }

    public boolean isNotified() { return NOTIFIED.equals(status); }

    // Still in the system (waiting or holding a copy)
    public boolean isActive() { return isWaiting() || isNotified(); }

    public LocalDate getHoldUntil() {
        return notifiedDate == null ? null : notifiedDate.plusDays(HOLD_DAYS);
    }

    public boolean isHoldExpired() {
        return isNotified() && getHoldUntil() != null
                && LocalDate.now().isAfter(getHoldUntil());
    }

    public String getJoinedDateText() {
        return joinedDate == null ? "" : joinedDate.toString();
    }

    public String getHoldUntilText() {
        return getHoldUntil() == null ? "" : getHoldUntil().toString();
    }

    public void markNotified() {
        this.status = NOTIFIED;
        this.notifiedDate = LocalDate.now();
    }

    public void fulfil() { this.status = FULFILLED; }

    public void cancel() { this.status = CANCELLED; }

    public void expire() { this.status = EXPIRED; }

    // The title is the LAST field, so a comma inside it cannot break loading
    @Override
    public String toString() {
        return entryId + "," +
               studentId + "," +
               bookId + "," +
               joinedDate + "," +
               notifiedDate + "," +
               status + "," +
               bookTitle;
    }
}