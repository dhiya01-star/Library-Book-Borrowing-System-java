import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Set;

public class LibraryService {

    private ArrayList<Book> books;
    private ArrayList<BorrowRecord> borrowRecords;
    private ArrayList<WaitlistEntry> waitlist;
    private Set<String> remindersSent;

    public LibraryService() {
        books = FileHandler.loadBooks();
        borrowRecords = FileHandler.loadBorrowRecords();
        waitlist = FileHandler.loadWaitlist();
        remindersSent = FileHandler.loadSentReminders();

        // Add default books if file is empty
        if (books.isEmpty()) {
            books.add(new Book(1, "The Alchemist", "Paulo Coelho",
                    "Fiction", "9780062315007"));
            books.add(new Book(2, "Atomic Habits", "James Clear",
                    "Self-Help", "9780735211292"));
            books.add(new Book(3, "Rich Dad Poor Dad", "Robert Kiyosaki",
                    "Finance", "9781612680194"));
            books.add(new Book(4, "Think and Grow Rich", "Napoleon Hill",
                    "Self-Help", "9781585424337"));
            books.add(new Book(5, "The Psychology of Money", "Morgan Housel",
                    "Finance", "9780857197689"));
            books.add(new Book(6, "Ikigai", "Hector Garcia",
                    "Self-Help", "9780143130727"));
            books.add(new Book(7, "The Power of Habit", "Charles Duhigg",
                    "Self-Help", "9780812981605"));
            books.add(new Book(8, "Sapiens", "Yuval Noah Harari",
                    "History", "9780062316097"));
            books.add(new Book(9, "Deep Work", "Cal Newport",
                    "Productivity", "9781455586691"));
            books.add(new Book(10, "The 7 Habits of Highly Effective People",
                    "Stephen Covey", "Self-Help", "9781982137274"));
            books.add(new Book(11, "Zero to One", "Peter Thiel",
                    "Business", "9780804139298"));
            books.add(new Book(12, "The Lean Startup", "Eric Ries",
                    "Business", "9780307887894"));

            FileHandler.saveBooks(books);
        }
    }

    // ================= BOOK CRUD =================

    // CREATE
    public synchronized void addBook(Book book) {
        books.add(book);
        FileHandler.saveBooks(books);
        System.out.println("Book added successfully.");
    }

    // READ
    public synchronized ArrayList<Book> getBooks() {
        return books;
    }

    // CREATE (auto-generates the next book ID) - 1 copy.
    // Kept so existing callers still work.
    public synchronized Book addNewBook(
            String title,
            String author,
            String genre,
            String isbn) {

        return addNewBook(title, author, genre, isbn, 1);
    }

    // CREATE with a number of copies - used by the Librarian panel
    public synchronized Book addNewBook(
            String title,
            String author,
            String genre,
            String isbn,
            int copies) {

        int newId = 1;

        for (Book existing : books) {
            if (existing.getBookId() >= newId) {
                newId = existing.getBookId() + 1;
            }
        }

        Book book = new Book(newId, title, author, genre, isbn, copies);

        addBook(book);

        return book;
    }

    // UPDATE (original 3-field version)
    public synchronized void updateBook(
            int bookId,
            String title,
            String author) throws BookNotFoundException {

        Book book = findBook(bookId);

        book.setTitle(title);
        book.setAuthor(author);

        FileHandler.saveBooks(books);

        System.out.println("Book updated successfully.");
    }

    // UPDATE (extended version with genre/isbn)
    public synchronized void updateBook(
            int bookId,
            String title,
            String author,
            String genre,
            String isbn) throws BookNotFoundException {

        Book book = findBook(bookId);

        book.setTitle(title);
        book.setAuthor(author);
        book.setGenre(genre);
        book.setIsbn(isbn);

        FileHandler.saveBooks(books);

        System.out.println("Book updated successfully.");
    }

    // ADD MORE COPIES of an existing book (librarian)
    public synchronized Book addCopies(int bookId, int count)
            throws BookNotFoundException {

        if (count <= 0) {
            throw new BookNotFoundException(
                    "Number of copies must be at least 1."
            );
        }

        Book book = findBook(bookId);

        book.addCopies(count);

        FileHandler.saveBooks(books);

        // New copies may be given to students who are waiting
        processWaitlist(bookId);

        return book;
    }

    // ================= RATING =================

    public synchronized void rateBook(int bookId, int stars)
            throws BookNotFoundException {

        Book book = findBook(bookId);

        book.addRating(stars);

        FileHandler.saveBooks(books);
    }

    // DELETE
    public synchronized void deleteBook(int bookId)
            throws BookNotFoundException {

        Book book = findBook(bookId);

        books.remove(book);

        FileHandler.saveBooks(books);

        for (WaitlistEntry entry : waitlist) {
            if (entry.getBookId() == bookId && entry.isActive()) {
                entry.cancel();
            }
        }

        FileHandler.saveWaitlist(waitlist);

        System.out.println("Book deleted successfully.");
    }

    // ================= BORROW REQUEST (student) =================

    // The student only REQUESTS the book. No copy is taken and no due
    // date is set until the librarian approves.
    public synchronized BorrowRecord requestBorrow(
            String studentId,
            int bookId)
            throws BookNotFoundException,
                   OverdueBookException {

        Book book = findBook(bookId);

        if (!book.isAvailable()) {
            throw new BookNotFoundException(
                    "No copies of this book are available right now."
            );
        }

        // Copies held for students who were notified can only be
        // requested by those students
        WaitlistEntry myEntry = findActiveEntry(studentId, bookId);

        boolean hasHold = myEntry != null && myEntry.isNotified();

        if (!hasHold
                && book.getAvailableCopies() - countNotified(bookId) <= 0) {

            throw new BookNotFoundException(
                    "The remaining copies are reserved for students on "
                    + "the waiting list. Please join the waiting list."
            );
        }

        for (BorrowRecord record : borrowRecords) {

            if (!record.getStudentId().equals(studentId)) {
                continue;
            }

            // Overdue books must be returned first
            if (record.isActive() && record.calculateFine() > 0) {
                throw new OverdueBookException(
                        "You have an overdue book. "
                        + "Please return it first."
                );
            }

            // No second request/copy of the same book
            if (record.getBookId() == bookId
                    && (record.isPending() || record.isActive())) {

                throw new BookNotFoundException(
                        record.isPending()
                                ? "You already requested this book. "
                                  + "Please wait for the librarian."
                                : "You already have this book."
                );
            }
        }

        BorrowRecord record = new BorrowRecord(
                nextRequestId(),
                studentId,
                book.getBookId(),
                book.getTitle()
        );

        borrowRecords.add(record);

        FileHandler.saveBorrowRecords(borrowRecords);

        // The student asked for the book, so the waiting entry is done
        if (myEntry != null) {
            myEntry.fulfil();
            FileHandler.saveWaitlist(waitlist);
        }

        return record;
    }

    // ================= APPROVE / REJECT (librarian) =================

    // Approving takes one copy and starts the 14-day due period
    public synchronized BorrowRecord approveRequest(int requestId)
            throws BookNotFoundException {

        BorrowRecord record = findPendingRequest(requestId);

        Book book = findBook(record.getBookId());

        // Do not take a copy that is held for a waiting student
        if (book.getAvailableCopies()
                - countNotified(record.getBookId()) <= 0) {

            throw new BookNotFoundException(
                    "The remaining copies are reserved for students on "
                    + "the waiting list. Add more copies or reject this request."
            );
        }

        if (!book.borrowCopy()) {
            throw new BookNotFoundException(
                    "No copies left to lend. Add more copies "
                    + "or reject this request."
            );
        }

        record.approve();

        FileHandler.saveBooks(books);
        FileHandler.saveBorrowRecords(borrowRecords);

        Notifier.notifyStudent(
                record.getStudentId(),
                "Borrow request approved",
                "Your request for \"" + record.getBookTitle()
                + "\" was approved. Please return it by "
                + record.getDueDateText() + " to avoid a fine of Rs 5 per day."
        );

        return record;
    }

    public synchronized BorrowRecord rejectRequest(int requestId)
            throws BookNotFoundException {

        BorrowRecord record = findPendingRequest(requestId);

        record.reject();

        FileHandler.saveBorrowRecords(borrowRecords);

        Notifier.notifyStudent(
                record.getStudentId(),
                "Borrow request rejected",
                "Your request for \"" + record.getBookTitle()
                + "\" was rejected by the librarian."
        );

        return record;
    }

    public synchronized ArrayList<BorrowRecord> getPendingRequests() {

        ArrayList<BorrowRecord> pending = new ArrayList<>();

        for (BorrowRecord record : borrowRecords) {
            if (record.isPending()) {
                pending.add(record);
            }
        }

        return pending;
    }

    private BorrowRecord findPendingRequest(int requestId)
            throws BookNotFoundException {

        for (BorrowRecord record : borrowRecords) {

            if (record.getRequestId() == requestId) {

                if (!record.isPending()) {
                    throw new BookNotFoundException(
                            "This request was already handled."
                    );
                }

                return record;
            }
        }

        throw new BookNotFoundException(
                "Request " + requestId + " not found."
        );
    }

    private int nextRequestId() {

        int next = 1;

        for (BorrowRecord record : borrowRecords) {
            if (record.getRequestId() >= next) {
                next = record.getRequestId() + 1;
            }
        }

        return next;
    }

    // ================= RETURN =================

    public synchronized long returnBook(
            String studentId,
            int bookId)
            throws BookNotFoundException {

        for (BorrowRecord record : borrowRecords) {

            if (record.getStudentId().equals(studentId)
                    && record.getBookId() == bookId
                    && record.isActive()) {

                record.returnBook();

                // The book may have been deleted meanwhile
                try {
                    findBook(bookId).returnCopy();
                } catch (BookNotFoundException ignored) {
                }

                FileHandler.saveBooks(books);
                FileHandler.saveBorrowRecords(borrowRecords);

                // Give the returned copy to the next student waiting
                processWaitlist(bookId);

                return record.calculateFine();
            }
        }

        throw new BookNotFoundException(
                "No active borrowing record found."
        );
    }

    // ================= WAITING LIST =================

    private int nextEntryId() {

        int next = 1;

        for (WaitlistEntry entry : waitlist) {
            if (entry.getEntryId() >= next) {
                next = entry.getEntryId() + 1;
            }
        }

        return next;
    }

    // The student's WAITING or NOTIFIED entry for this book (or null)
    private WaitlistEntry findActiveEntry(String studentId, int bookId) {

        for (WaitlistEntry entry : waitlist) {
            if (entry.isActive()
                    && entry.getBookId() == bookId
                    && entry.getStudentId().equals(studentId)) {
                return entry;
            }
        }

        return null;
    }

    // Copies being held for students who were already notified
    public synchronized int countNotified(int bookId) {

        int count = 0;

        for (WaitlistEntry entry : waitlist) {
            if (entry.getBookId() == bookId && entry.isNotified()) {
                count++;
            }
        }

        return count;
    }

    // Students still in the queue for this book
    public synchronized int countWaiting(int bookId) {

        int count = 0;

        for (WaitlistEntry entry : waitlist) {
            if (entry.getBookId() == bookId && entry.isWaiting()) {
                count++;
            }
        }

        return count;
    }

    // Shown to students as "reserved" on the book card
    public synchronized int getReservedCopies(int bookId) {
        return countNotified(bookId);
    }

    // JOIN: only when no copy is free for this student
    public synchronized WaitlistEntry joinWaitlist(String studentId, int bookId)
            throws BookNotFoundException {

        Book book = findBook(bookId);

        if (findActiveEntry(studentId, bookId) != null) {
            throw new BookNotFoundException(
                    "You are already on the waiting list for this book."
            );
        }

        if (book.getAvailableCopies() - countNotified(bookId) > 0) {
            throw new BookNotFoundException(
                    "A copy is available now. You can request it directly."
            );
        }

        for (BorrowRecord record : borrowRecords) {
            if (record.getStudentId().equals(studentId)
                    && record.getBookId() == bookId
                    && (record.isPending() || record.isActive())) {

                throw new BookNotFoundException(
                        record.isPending()
                                ? "You already requested this book."
                                : "You already have this book."
                );
            }
        }

        WaitlistEntry entry = new WaitlistEntry(
                nextEntryId(), studentId, bookId, book.getTitle());

        waitlist.add(entry);

        FileHandler.saveWaitlist(waitlist);

        return entry;
    }

    // LEAVE: if the student was holding a copy, pass it on
    public synchronized void leaveWaitlist(String studentId, int bookId)
            throws BookNotFoundException {

        WaitlistEntry entry = findActiveEntry(studentId, bookId);

        if (entry == null) {
            throw new BookNotFoundException(
                    "You are not on the waiting list for this book."
            );
        }

        boolean hadHold = entry.isNotified();

        entry.cancel();

        FileHandler.saveWaitlist(waitlist);

        if (hadHold) {
            processWaitlist(bookId);
        }
    }

    // A student's own active entries
    public synchronized ArrayList<WaitlistEntry> getStudentWaitlist(
            String studentId) {

        ArrayList<WaitlistEntry> list = new ArrayList<>();

        for (WaitlistEntry entry : waitlist) {
            if (entry.isActive()
                    && entry.getStudentId().equals(studentId)) {
                list.add(entry);
            }
        }

        return list;
    }

    // Everybody's active entries (librarian view)
    public synchronized ArrayList<WaitlistEntry> getAllActiveWaitlist() {

        ArrayList<WaitlistEntry> list = new ArrayList<>();

        for (WaitlistEntry entry : waitlist) {
            if (entry.isActive()) {
                list.add(entry);
            }
        }

        return list;
    }

    // Place in the queue (1 = next). 0 for a student holding a copy.
    public synchronized int getPosition(WaitlistEntry entry) {

        if (!entry.isWaiting()) {
            return 0;
        }

        int position = 0;

        for (WaitlistEntry other : waitlist) {
            if (other.getBookId() == entry.getBookId()
                    && other.isWaiting()
                    && other.getEntryId() <= entry.getEntryId()) {
                position++;
            }
        }

        return position;
    }

    // 1) Holds that ran out are cancelled and the student is told.
    // 2) Free copies are given to the first students in the queue, who
    //    are told by email/SMS. A copy is held for them HOLD_DAYS days.
    public synchronized void processWaitlist(int bookId) {

        boolean changed = false;

        for (WaitlistEntry entry : waitlist) {

            if (entry.getBookId() == bookId && entry.isHoldExpired()) {

                entry.expire();
                changed = true;

                Notifier.notifyStudent(
                        entry.getStudentId(),
                        "Reservation expired",
                        "Your reservation for \"" + entry.getBookTitle()
                        + "\" expired because it was not requested in time. "
                        + "You can join the waiting list again."
                );
            }
        }

        Book book;

        try {
            book = findBook(bookId);
        } catch (BookNotFoundException e) {
            if (changed) {
                FileHandler.saveWaitlist(waitlist);
            }
            return;
        }

        int free = book.getAvailableCopies() - countNotified(bookId);

        for (WaitlistEntry entry : waitlist) {

            if (free <= 0) {
                break;
            }

            if (entry.getBookId() == bookId && entry.isWaiting()) {

                entry.markNotified();
                free--;
                changed = true;

                Notifier.notifyStudent(
                        entry.getStudentId(),
                        "Your book is available",
                        "Good news! \"" + entry.getBookTitle()
                        + "\" is now available. It is reserved for you until "
                        + entry.getHoldUntilText()
                        + ". Please log in and send a borrow request."
                );
            }
        }

        if (changed) {
            FileHandler.saveWaitlist(waitlist);
        }
    }

    // Run by the timer: expire old holds and pass copies on
    public synchronized void processAllWaitlists() {

        ArrayList<Integer> bookIds = new ArrayList<>();

        for (WaitlistEntry entry : waitlist) {
            if (entry.isActive() && !bookIds.contains(entry.getBookId())) {
                bookIds.add(entry.getBookId());
            }
        }

        for (int bookId : bookIds) {
            processWaitlist(bookId);
        }
    }

    // ================= DUE-DATE REMINDERS (email / SMS) =================

    // Run by the timer. A reminder is sent once per due date, and the
    // overdue reminder once per day. Students with no contact details
    // are skipped (they get the reminder after they add them).
    public synchronized void sendDueReminders() {

        LocalDate today = LocalDate.now();

        for (BorrowRecord record : new ArrayList<>(borrowRecords)) {

            if (!record.isActive()
                    || !Notifier.hasContact(record.getStudentId())) {
                continue;
            }

            String key;
            String subject;
            String message;

            if (record.isOverdue()) {

                key = record.getRequestId() + ":OVERDUE:" + today;
                subject = "Book overdue";
                message = "\"" + record.getBookTitle() + "\" was due on "
                        + record.getDueDateText() + ". Current fine: Rs "
                        + record.calculateFine()
                        + ". Please return it as soon as possible.";

            } else if (record.isDueSoon()) {

                key = record.getRequestId() + ":DUE:" + record.getDueDateText();
                subject = "Book due soon";
                message = "\"" + record.getBookTitle() + "\" is due on "
                        + record.getDueDateText()
                        + ". Please return it on time to avoid a fine.";

            } else {
                continue;
            }

            if (remindersSent.add(key)) {

                FileHandler.appendSentReminder(key);

                Notifier.notifyStudent(
                        record.getStudentId(), subject, message);
            }
        }
    }

    // ================= ALERTS (student) =================

    // Books due within 2 days (including today)
    public synchronized ArrayList<BorrowRecord> getDueSoon(String studentId) {

        ArrayList<BorrowRecord> list = new ArrayList<>();

        for (BorrowRecord record : borrowRecords) {
            if (record.getStudentId().equals(studentId)
                    && record.isDueSoon()) {
                list.add(record);
            }
        }

        return list;
    }

    // Books whose due date was missed
    public synchronized ArrayList<BorrowRecord> getOverdue(String studentId) {

        ArrayList<BorrowRecord> list = new ArrayList<>();

        for (BorrowRecord record : borrowRecords) {
            if (record.getStudentId().equals(studentId)
                    && record.isOverdue()) {
                list.add(record);
            }
        }

        return list;
    }

    // ================= SEARCH =================

    public synchronized Book findBook(int bookId)
            throws BookNotFoundException {

        for (Book book : books) {

            if (book.getBookId() == bookId) {
                return book;
            }
        }

        throw new BookNotFoundException(
                "Book with ID " + bookId + " not found."
        );
    }

    // ================= DISPLAY =================

    public synchronized void displayBooks() {

        System.out.println("\n========== BOOKS ==========");

        for (Book book : books) {

            System.out.println(
                    "ID: " + book.getBookId()
                    + " | Title: " + book.getTitle()
                    + " | Author: " + book.getAuthor()
                    + " | Available: " + book.getAvailableCopies()
                    + "/" + book.getTotalCopies()
            );
        }

        System.out.println("============================");
    }

    // Get borrowing history
    public synchronized ArrayList<BorrowRecord> getBorrowRecords() {
        return borrowRecords;
    }
}