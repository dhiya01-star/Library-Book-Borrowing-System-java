public class Book {

    private int bookId;
    private String title;
    private String author;

    // ===== COPIES (new) =====
    private int totalCopies;
    private int availableCopies;

    // ===== details + ratings =====
    private String genre;
    private String isbn;
    private double ratingTotal;
    private int ratingCount;

    // Original constructor (kept so nothing that calls it breaks).
    // A new book starts with 1 copy.
    public Book(int bookId, String title, String author) {
        this(bookId, title, author, "General", "N/A");
    }

    // Constructor used when adding books with full details
    public Book(int bookId, String title, String author,
                String genre, String isbn) {
        this(bookId, title, author, genre, isbn, 1);
    }

    // New constructor: choose how many copies the library owns
    public Book(int bookId, String title, String author,
                String genre, String isbn, int copies) {
        this.bookId = bookId;
        this.title = title;
        this.author = author;
        this.genre = genre;
        this.isbn = isbn;
        this.totalCopies = Math.max(1, copies);
        this.availableCopies = this.totalCopies;
        this.ratingTotal = 0;
        this.ratingCount = 0;
    }

    // ================= GETTERS =================

    public int getBookId() {
        return bookId;
    }

    public String getTitle() {
        return title;
    }

    public String getAuthor() {
        return author;
    }

    // A book is available while at least one copy is on the shelf
    public boolean isAvailable() {
        return availableCopies > 0;
    }

    public int getTotalCopies() {
        return totalCopies;
    }

    public int getAvailableCopies() {
        return availableCopies;
    }

    public String getGenre() {
        return genre;
    }

    public String getIsbn() {
        return isbn;
    }

    public double getRatingTotal() {
        return ratingTotal;
    }

    public int getRatingCount() {
        return ratingCount;
    }

    public double getAverageRating() {

        if (ratingCount == 0) {
            return 0;
        }

        return ratingTotal / ratingCount;
    }

    // ================= COPY MANAGEMENT =================

    // Called when the librarian APPROVES a borrow request.
    // Returns false if no copy is left.
    public boolean borrowCopy() {

        if (availableCopies <= 0) {
            return false;
        }

        availableCopies--;
        return true;
    }

    // Called when a student returns a book
    public void returnCopy() {

        if (availableCopies < totalCopies) {
            availableCopies++;
        }
    }

    // Librarian adds more copies of this book
    public void addCopies(int count) {

        if (count <= 0) {
            return;
        }

        totalCopies += count;
        availableCopies += count;
    }

    // Used only when reloading saved copy counts from file
    public void setCopies(int total, int available) {

        this.totalCopies = Math.max(1, total);
        this.availableCopies =
                Math.max(0, Math.min(available, this.totalCopies));
    }

    // ================= SETTERS =================

    public void setTitle(String title) {
        this.title = title;
    }

    public void setAuthor(String author) {
        this.author = author;
    }

    // Kept so existing code still compiles. With 1 copy it behaves
    // exactly like before. Prefer borrowCopy() / returnCopy().
    public void setAvailable(boolean available) {

        if (available) {
            if (availableCopies < totalCopies) {
                availableCopies++;
            }
        } else {
            if (availableCopies > 0) {
                availableCopies--;
            }
        }
    }

    public void setGenre(String genre) {
        this.genre = genre;
    }

    public void setIsbn(String isbn) {
        this.isbn = isbn;
    }

    // Used only when reloading saved rating totals from file
    public void setRatingData(double ratingTotal, int ratingCount) {
        this.ratingTotal = ratingTotal;
        this.ratingCount = ratingCount;
    }

    // Adds one new rating (1-5) from a student
    public void addRating(int stars) {

        if (stars < 1) {
            stars = 1;
        }

        if (stars > 5) {
            stars = 5;
        }

        this.ratingTotal += stars;
        this.ratingCount += 1;
    }

    // The first 8 fields keep the old order, and the two new fields
    // are added at the END, so old books.txt lines can still be read.
    @Override
    public String toString() {
        return bookId + "," + title + "," + author + ","
                + isAvailable() + "," + genre + "," + isbn + ","
                + ratingTotal + "," + ratingCount + ","
                + totalCopies + "," + availableCopies;
    }
}
