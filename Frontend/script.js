// ================= LOGIN =================

function updateLoginRole() {

    const role = document.querySelector(
        'input[name="loginRole"]:checked'
    ).value;

    const idLabel = document.getElementById("loginIdLabel");
    const idInput = document.getElementById("studentId");

    if (role === "librarian") {
        idLabel.textContent = "Librarian ID";
        idInput.placeholder = "Enter Librarian ID";
    } else {
        idLabel.textContent = "Student ID";
        idInput.placeholder = "Enter Student ID";
    }
}

function login(event) {
    event.preventDefault();

    const roleInput = document.querySelector(
        'input[name="loginRole"]:checked'
    );

    const role = roleInput ? roleInput.value : "student";

    const studentId = document.getElementById("studentId").value.trim();
    const password = document.getElementById("password").value.trim();
    const message = document.getElementById("loginMessage");

    // ===== LIBRARIAN LOGIN =====
    if (role === "librarian") {

        if (studentId === "LIB001" && password === "admin123") {
            localStorage.setItem("studentId", studentId);
            localStorage.setItem("role", "librarian");
            window.location.href = "librarian.html";
            return;
        }

        // Check registered librarian accounts (created via Sign In)
        const librarianUsers =
            JSON.parse(localStorage.getItem("libraryUsers")) || [];

        const matchedLibrarian = librarianUsers.find(
            u => u.studentId === studentId
                && u.password === password
                && u.role === "librarian"
        );

        if (matchedLibrarian) {
            localStorage.setItem("studentId", matchedLibrarian.studentId);
            localStorage.setItem("role", "librarian");
            window.location.href = "librarian.html";
        } else {
            message.textContent = "Invalid Librarian ID or Password";
        }

        return;
    }

    // ===== STUDENT LOGIN =====

    // Demo login always works
    if (studentId === "STU001" && password === "1234") {
        localStorage.setItem("studentId", studentId);
        localStorage.setItem("role", "student");
        window.location.href = "dashboard.html";
        return;
    }

    // Check registered accounts (saved by signIn on signin.html)
    const users = JSON.parse(localStorage.getItem("libraryUsers")) || [];

    const matchedUser = users.find(
        u => u.studentId === studentId
            && u.password === password
            && u.role !== "librarian"
    );

    if (matchedUser) {
        localStorage.setItem("studentId", matchedUser.studentId);
        localStorage.setItem("role", "student");
        window.location.href = "dashboard.html";
    } else {
        message.textContent = "Invalid Student ID or Password";
    }
}


// ================= LOGOUT =================

function logout() {
    localStorage.removeItem("studentId");
    localStorage.removeItem("borrowedBooks");
    localStorage.removeItem("role");

    window.location.href = "index.html";
}


// ================= LOAD BOOKS =================

// Cache of the last loaded books, used by the details modal
let allBooksCache = [];

// Books this student has already requested (waiting for the librarian)
// and books the student currently has. Filled by loadHistory().
let pendingBookIds = new Set();
let activeBookIds = new Set();

// This student's waiting-list entries, keyed by bookId. Filled by loadWaitlist().
let myWaitlist = {};

const BOOK_ICONS = [
    "\ud83d\udcd8", "\ud83d\udcd5", "\ud83d\udcd7", "\ud83d\udcd9",
    "\ud83d\udcd3", "\ud83d\udcd4", "\ud83d\udcd6", "\ud83d\udcda"
];

async function loadBooks() {

    const bookList = document.getElementById("bookList");

    if (!bookList) {
        return;
    }

    try {

        const response = await fetch("/api/books");

        const books = await response.json();

        allBooksCache = books;

        console.log("Books from Java backend:", books);

        renderBookList(books);

    } catch (error) {

        console.error("Error loading books:", error);
    }
}

// Builds the book cards dynamically (title, author, genre,
// rating, Borrow/Borrowed, and View Details)
function renderBookList(books) {

    const bookList = document.getElementById("bookList");

    if (!bookList) {
        return;
    }

    bookList.innerHTML = books.map((book, index) => {

        const icon = BOOK_ICONS[index % BOOK_ICONS.length];

        const stars = renderStars(book.avgRating);

        const ratingText = book.ratingCount > 0
            ? `${stars} (${book.ratingCount})`
            : "No ratings yet";

        let buttonHtml;

        if (activeBookIds.has(book.id)) {

            // The student already has this book
            buttonHtml = `<button class="btn btn-success w-100 mt-2" disabled>
                    &#10003; You have this book
                </button>`;

        } else if (pendingBookIds.has(book.id)) {

            // The student already requested it - waiting for the librarian
            buttonHtml = `<button class="btn btn-warning w-100 mt-2" disabled>
                    &#9203; Requested - waiting for approval
                </button>`;

        } else if (myWaitlist[book.id]
                && myWaitlist[book.id].status === "NOTIFIED") {

            // A copy is being held for this student
            buttonHtml = `<button class="btn btn-success w-100 mt-2"
                    onclick="requestFromWaitlist(${book.id})">
                    &#127881; Reserved for you - Request Borrow
                </button>`;

        } else if (myWaitlist[book.id]) {

            // The student is in the queue
            buttonHtml = `<button class="btn btn-warning w-100 mt-2"
                    onclick="leaveWaitlist(${book.id})">
                    &#9203; On waiting list (#${myWaitlist[book.id].position}) - Leave
                </button>`;

        } else if (book.available
                && (book.availableCopies - (book.reserved || 0)) > 0) {

            buttonHtml = `<button class="btn btn-primary w-100 mt-2"
                    onclick="borrowBook('${escapeHtml(book.title)}')">
                    Request Borrow
                </button>`;

        } else {

            // No free copy: the student can join the waiting list
            buttonHtml = `<button class="btn btn-outline-warning w-100 mt-2"
                    onclick="joinWaitlist(${book.id})">
                    Join Waiting List${book.waiting > 0 ? " (" + book.waiting + " waiting)" : ""}
                </button>`;
        }

        return `
            <div class="col-md-4 mb-4 book-item">
                <div class="card book-card h-100">
                    <div class="card-body">
                        <div class="book-icon">${icon}</div>
                        <h5>${escapeHtml(book.title)}</h5>
                        <p class="text-muted mb-1">${escapeHtml(book.author)}</p>
                        <p class="text-muted small mb-2">${escapeHtml(book.genre)}</p>
                        <p class="mb-2">${ratingText}</p>
                        <span class="badge ${book.available ? "bg-success" : "bg-secondary"}">
                            ${book.available
                                ? "Available: " + book.availableCopies + " of " + book.totalCopies + " copies"
                                : "Not available (0 of " + book.totalCopies + " copies)"}
                        </span>
                        <button class="btn btn-outline-secondary w-100 mt-2"
                                onclick="viewBookDetails(${book.id})">
                            View Details
                        </button>
                        ${buttonHtml}
                    </div>
                </div>
            </div>
        `;

    }).join("");
}

function renderStars(avgRating) {

    const rounded = Math.round(avgRating);

    let stars = "";

    for (let i = 1; i <= 5; i++) {
        stars += i <= rounded ? "\u2605" : "\u2606";
    }

    return stars;
}

function escapeHtml(text) {

    if (!text) {
        return "";
    }

    const div = document.createElement("div");
    div.textContent = text;

    return div.innerHTML;
}

// ================= BOOK DETAILS MODAL =================

function viewBookDetails(bookId) {

    const book = allBooksCache.find(b => b.id === bookId);

    if (!book) {
        return;
    }

    document.getElementById("detailsTitle").textContent = book.title;
    document.getElementById("detailsAuthor").textContent = book.author;
    document.getElementById("detailsGenre").textContent = book.genre;
    document.getElementById("detailsIsbn").textContent = book.isbn;

    document.getElementById("detailsRating").textContent =
        book.ratingCount > 0
            ? `${renderStars(book.avgRating)}  ${book.avgRating.toFixed(1)} / 5 (${book.ratingCount} ratings)`
            : "No ratings yet";

    document.getElementById("detailsAvailability").textContent =
        book.available
            ? `Available (${book.availableCopies} of ${book.totalCopies} copies)`
            : `Not available (0 of ${book.totalCopies} copies)`;

    const modal = new bootstrap.Modal(
        document.getElementById("bookDetailsModal")
    );

    modal.show();
}


// ================= BORROW BOOK =================

async function borrowBook(bookName) {

    const studentId =
        localStorage.getItem("studentId") || "STU001";

    try {

        // First get books from Java backend
        const response = await fetch("/api/books");

        const books = await response.json();

        const book = books.find(
            b => b.title === bookName
        );

        if (!book) {

            alert("Book not found.");
            return;
        }

        if (pendingBookIds.has(book.id)) {

            alert("You already requested this book. Please wait for the librarian.");
            return;
        }

        if (!book.available) {

            alert("No copies of this book are available right now.");
            return;
        }

        // Send borrow request to Java
        const borrowResponse = await fetch(
            `/api/borrow?studentId=${encodeURIComponent(studentId)}&bookId=${book.id}`,
            {
                method: "POST"
            }
        );

        const result = await borrowResponse.json();

        if (result.success) {

            alert(
                "Request sent to the librarian!\n\n" +
                "Book: " + result.book + "\n" +
                "You can borrow it after the librarian approves.\n" +
                "Check the status in your borrowing history."
            );

            pendingBookIds.add(book.id);
            loadWaitlist();
            renderBookList(allBooksCache);

            loadBooks();
            updateDashboard();
            loadHistory();

        } else {

            alert(result.message);
        }

    } catch (error) {

        console.error("Borrow error:", error);

        alert(
            "Unable to connect to Java backend."
        );
    }
}


// ================= RETURN BOOK =================

async function returnBook(bookId) {

    const studentId =
        localStorage.getItem("studentId") || "STU001";

    try {

        const response = await fetch(
            `/api/return?studentId=${encodeURIComponent(studentId)}&bookId=${bookId}`,
            {
                method: "POST"
            }
        );

        const result = await response.json();

        if (result.success) {

            alert(
                "Book returned successfully!\n\n" +
                "Fine: ₹" + result.fine
            );

            loadBooks();
            updateDashboard();
            loadHistory();

            // Ask the student to rate the book they just returned
            openRatingModal(bookId);

        } else {

            alert(result.message);
        }

    } catch (error) {

        console.error("Return error:", error);

        alert(
            "Unable to connect to Java backend."
        );
    }
}

// ================= RATE BOOK (after return) =================

let pendingRatingBookId = null;
let pendingRatingSelection = 0;

function openRatingModal(bookId) {

    const modalElement = document.getElementById("ratingModal");

    if (!modalElement) {
        return;
    }

    pendingRatingBookId = bookId;
    pendingRatingSelection = 0;

    // Reset stars display
    document.querySelectorAll("#ratingStars .star-btn")
        .forEach(btn => btn.classList.remove("star-selected"));

    const modal = new bootstrap.Modal(modalElement);
    modal.show();
}

function selectRatingStars(stars) {

    document.querySelectorAll("#ratingStars .star-btn")
        .forEach(btn => {

            const value = parseInt(btn.dataset.value, 10);

            if (value <= stars) {
                btn.classList.add("star-selected");
            } else {
                btn.classList.remove("star-selected");
            }
        });

    pendingRatingSelection = stars;
}

async function submitRating() {

    if (!pendingRatingBookId || !pendingRatingSelection) {
        alert("Please select a star rating first.");
        return;
    }

    try {

        const response = await fetch(
            `/api/rate?bookId=${pendingRatingBookId}&rating=${pendingRatingSelection}`,
            { method: "POST" }
        );

        const result = await response.json();

        if (result.success) {

            const modalElement = document.getElementById("ratingModal");
            const modal = bootstrap.Modal.getInstance(modalElement);

            if (modal) {
                modal.hide();
            }

            pendingRatingBookId = null;
            pendingRatingSelection = 0;

            loadBooks();

        } else {

            alert(result.message);
        }

    } catch (error) {

        console.error("Rating error:", error);
        alert("Unable to submit rating.");
    }
}


// ================= BORROWING HISTORY =================

async function loadHistory() {

    const studentId =
        localStorage.getItem("studentId") || "STU001";

    const historyTable =
        document.getElementById("historyTable");

    if (!historyTable) {
        return;
    }

    try {

        const response = await fetch(
            `/api/history?studentId=${encodeURIComponent(studentId)}`
        );

        const records = await response.json();

        // Remember which books this student requested / currently has,
        // then redraw the book cards so the buttons show it
        pendingBookIds = new Set(
            (records || [])
                .filter(r => r.status === "PENDING")
                .map(r => r.bookId)
        );

        activeBookIds = new Set(
            (records || [])
                .filter(r => r.status === "APPROVED" && !r.returned)
                .map(r => r.bookId)
        );

        if (allBooksCache.length > 0
                && document.getElementById("bookList")) {

            renderBookList(allBooksCache);
            searchBooks();
        }

        // Update "Books Returned" count for this student
        const returnedElement =
            document.getElementById("returnedCount");

        if (returnedElement) {
            const returnedCount = (records || []).filter(
                record => record.returned
            ).length;

            returnedElement.textContent = returnedCount;
        }

        // This student's currently active (not yet returned) borrows
        const activeRecords = (records || []).filter(
            r => r.status === "APPROVED" && !r.returned
        );

        // Update "Books Borrowed" count for this student
        const borrowedElement =
            document.getElementById("borrowedCount");

        if (borrowedElement) {
            borrowedElement.textContent = activeRecords.length;
        }

        // Update "Due Soon" count (due within 2 days, or overdue)
        const dueElement =
            document.getElementById("dueCount");

        if (dueElement) {

            const today = new Date();
            const msPerDay = 1000 * 60 * 60 * 24;

            const dueSoonCount = activeRecords.filter(r => {
                const daysLeft = Math.ceil(
                    (new Date(r.dueDate) - today) / msPerDay
                );
                return daysLeft <= 2;
            }).length;

            dueElement.textContent = dueSoonCount;
        }

        // Update "Total Fine" - sum of fines on active borrows only
        const fineElement =
            document.getElementById("totalFine");

        if (fineElement) {

            const totalFine = activeRecords.reduce(
                (sum, r) => sum + (r.fine || 0), 0
            );

            fineElement.textContent = "₹" + totalFine;

            // Also show the same total in the "Fine Calculation" box
            const fineAmountElement =
                document.getElementById("fineAmount");

            if (fineAmountElement) {
                fineAmountElement.textContent =
                    "Total Fine: ₹" + totalFine;
            }
        }

        // Update the "Return Books" list - only THIS student's own
        // currently-borrowed books, looked up against the book
        // catalog cache for the author name
        const returnList =
            document.getElementById("returnList");

        if (returnList) {

            if (activeRecords.length === 0) {

                returnList.innerHTML =
                    "<p>No books to return.</p>";

            } else {

                returnList.innerHTML = activeRecords.map(record => {

                    const bookInfo = allBooksCache.find(
                        b => b.id === record.bookId
                    );

                    const author = bookInfo ? bookInfo.author : "";

                    return `
                        <div class="return-book-item">
                            <div>
                                <strong>${escapeHtml(record.bookTitle)}</strong>
                                <br>
                                <small>${escapeHtml(author)}</small>
                            </div>

                            <button
                                class="btn btn-warning"
                                onclick="returnBook(${record.bookId})">
                                Return
                            </button>
                        </div>
                    `;

                }).join("");
            }
        }

        // Update the "Book Tracking" progress steps
        updateTracking(records || []);

        // Due-date alerts (2 days before, and when overdue)
        loadAlerts();

        if (!records || records.length === 0) {

            historyTable.innerHTML = `
                <tr>
                    <td colspan="4" class="text-center text-muted">
                        No borrowing history yet.
                    </td>
                </tr>
            `;

            return;
        }

        historyTable.innerHTML = records.map(record => `
            <tr>
                <td>${escapeHtml(record.bookTitle)}</td>
                <td>${record.status === "PENDING" ? "-" : record.borrowDate}</td>
                <td>${record.dueDate || "-"}</td>
                <td>${statusBadge(record)}</td>
            </tr>
        `).join("");

    } catch (error) {

        console.error("History load error:", error);
    }
}

// ================= BOOK TRACKING (countdown rings) =================

function updateTracking(records) {

    const container = document.getElementById("trackingRings");

    if (!container) {
        return;
    }

    const activeRecords = (records || []).filter(
        r => r.status === "APPROVED" && !r.returned
    );

    if (activeRecords.length === 0) {

        container.innerHTML = `
            <div class="col-12">
                <p class="text-muted text-center">
                    No books currently borrowed.
                </p>
            </div>
        `;

        return;
    }

    const today = new Date();

    container.innerHTML = activeRecords.map(record => {

        const borrowDate = new Date(record.borrowDate);
        const dueDate = new Date(record.dueDate);

        const msPerDay = 1000 * 60 * 60 * 24;

        const daysLeft = Math.ceil(
            (dueDate - today) / msPerDay
        );

        // How much of the borrow period has elapsed (0 to 1),
        // used to fill the ring as the due date approaches
        const totalDays = (dueDate - borrowDate) / msPerDay || 1;
        const elapsedDays = (today - borrowDate) / msPerDay;

        let fraction = elapsedDays / totalDays;

        if (fraction < 0) fraction = 0;
        if (fraction > 1) fraction = 1;

        let ringColor = "#639922";   // green - plenty of time
        let dayLabel = daysLeft + "d";

        if (daysLeft < 0) {
            ringColor = "#E24B4A";  // red - overdue
            fraction = 1;
        } else if (daysLeft <= 2) {
            ringColor = "#BA7517";  // amber - due soon
        }

        const circumference = 213.6;
        const dashOffset = circumference * (1 - fraction);

        return `
            <div class="col-6 col-md-4">
                <div class="ring-card">
                    <svg width="80" height="80" viewBox="0 0 80 80">
                        <circle cx="40" cy="40" r="34" fill="none"
                            stroke="#dee2e6" stroke-width="8"></circle>
                        <circle cx="40" cy="40" r="34" fill="none"
                            stroke="${ringColor}" stroke-width="8"
                            stroke-dasharray="${circumference}"
                            stroke-dashoffset="${dashOffset}"
                            stroke-linecap="round"
                            transform="rotate(-90 40 40)"></circle>
                        <text x="40" y="45" text-anchor="middle"
                            font-size="14" font-weight="bold">${dayLabel}</text>
                    </svg>
                    <p class="ring-title">${escapeHtml(record.bookTitle)}</p>
                    <p class="ring-subtext">
                        ${daysLeft < 0 ? "Was due " : "Due "}${record.dueDate}
                    </p>
                </div>
            </div>
        `;

    }).join("");
}


// ================= UPDATE BOOK BUTTONS =================

function updateBookButtons(books) {

    books.forEach(book => {

        const buttons =
            document.querySelectorAll(
                `button[onclick="borrowBook('${book.title}')"]`
            );

        buttons.forEach(button => {

            if (!book.available) {

                button.disabled = true;
                button.textContent = "Not Available";

            } else {

                button.disabled = false;
                button.textContent = "Request Borrow";
            }
        });
    });
}


// ================= DASHBOARD =================

async function updateDashboard() {

    try {

        const response = await fetch("/api/books");
        const books = await response.json();

        // Update Borrow buttons (Books Borrowed, Due Soon, Return
        // Books, and Total Fine are now handled in loadHistory(),
        // since those must be scoped to the logged-in student only)
        updateBookButtons(books);

    } catch (error) {

        console.error(
            "Dashboard error:",
            error
        );
    }
}

// ================= SEARCH BOOKS =================

function searchBooks() {

    const searchInput =
        document.getElementById("searchInput");
    if (!searchInput) {
        return;
    }
    const searchText =
        searchInput.value.toLowerCase();
    const cards =
        document.querySelectorAll(".book-card");
    cards.forEach(card => {
        const text =
            card.textContent.toLowerCase();
        if (text.includes(searchText)) {
            card.style.display = "";
        } else {
            card.style.display = "none";
        }
    });
}
// ================= FORGOT PASSWORD =================
function openForgotPasswordModal(event) {
    if (event) {
        event.preventDefault();
    }
    const roleInput = document.querySelector(
        'input[name="loginRole"]:checked'
    );
    const role = roleInput ? roleInput.value : "student";
    const idLabel = document.getElementById("resetIdLabel");
    if (idLabel) {
        idLabel.textContent = role === "librarian"
            ? "Librarian ID"
            : "Student ID";
    }
    // Clear old messages/fields each time it's opened
    const messageBox = document.getElementById("resetPasswordMessage");
    if (messageBox) {
        messageBox.innerHTML = "";
    }
    const modalElement = document.getElementById("resetPasswordModal");
    if (!modalElement) {
        return;
    }
    const modal = new bootstrap.Modal(modalElement);
    modal.show();
}
function submitPasswordReset(event) {
    event.preventDefault();
    const id = document.getElementById("resetId").value.trim();
    const email = document.getElementById("resetEmail").value.trim();
    const newPassword = document.getElementById("resetNewPassword").value;
    const confirmPassword = document.getElementById("resetConfirmPassword").value;
    const messageBox = document.getElementById("resetPasswordMessage");
    if (newPassword !== confirmPassword) {
        messageBox.innerHTML =
            `<div class="alert alert-danger mb-0">Passwords do not match.</div>`;
        return;
    }
    if (id === "STU001" || id === "LIB001") {
        messageBox.innerHTML =
            `<div class="alert alert-danger mb-0">
                Demo accounts can't be reset. Please create your own
                account via the Sign In page instead.
            </div>`;
        return;
    }
    const users = JSON.parse(localStorage.getItem("libraryUsers")) || [];
    const userIndex = users.findIndex(
        u => u.studentId === id && u.email === email
    );
    if (userIndex === -1) {
        messageBox.innerHTML =
            `<div class="alert alert-danger mb-0">
                No account found with that ID and email.
            </div>`;
        return;
    }
    users[userIndex].password = newPassword;
    localStorage.setItem("libraryUsers", JSON.stringify(users));
    messageBox.innerHTML =
        `<div class="alert alert-success mb-0">
            Password updated! You can log in with your new password now.
        </div>`;
    setTimeout(() => {
        const modalElement = document.getElementById("resetPasswordModal");
        const modal = bootstrap.Modal.getInstance(modalElement);
        if (modal) {
            modal.hide();
        }
        document.getElementById("resetId").value = "";
        document.getElementById("resetEmail").value = "";
        document.getElementById("resetNewPassword").value = "";
        document.getElementById("resetConfirmPassword").value = "";
    }, 1800);
}
// ================= LIBRARIAN PANEL =================
async function loadAdminBooks() {
    const table = document.getElementById("adminBookTable");
    if (!table) {
        return;
    }
    try {
        const response = await fetch("/api/books");
        const books = await response.json();
        allBooksCache = books;
        table.innerHTML = books.map(book => `
            <tr>
                <td>${book.id}</td>
                <td>${escapeHtml(book.title)}</td>
                <td>${escapeHtml(book.author)}</td>
                <td>${escapeHtml(book.genre)}</td>
                <td>${escapeHtml(book.isbn)}</td>
                <td>${book.availableCopies} / ${book.totalCopies} available</td>
                <td>
                    <button class="btn btn-sm btn-outline-success"
                            onclick="addCopiesAdmin(${book.id})">
                        + Copies
                    </button>
                    <button class="btn btn-sm btn-outline-primary"
                            onclick="editBookAdmin(${book.id})">
                        Edit
                    </button>
                    <button class="btn btn-sm btn-outline-danger"
                            onclick="deleteBookAdmin(${book.id})">
                        Delete
                    </button>
                </td>
            </tr>
        `).join("");
    } catch (error) {
        console.error("Admin book load error:", error);
    }
}
async function addBookAdmin(event) {
    event.preventDefault();
    const title = document.getElementById("adminTitle").value.trim();
    const author = document.getElementById("adminAuthor").value.trim();
    const genre = document.getElementById("adminGenre").value.trim();
    const isbn = document.getElementById("adminIsbn").value.trim();
    const copiesInput = document.getElementById("adminCopies");
    const copies = copiesInput && copiesInput.value
        ? copiesInput.value : "1";
    try {
        const response = await fetch(
            `/api/admin/addBook?title=${encodeURIComponent(title)}` +
            `&author=${encodeURIComponent(author)}` +
            `&genre=${encodeURIComponent(genre)}` +
            `&isbn=${encodeURIComponent(isbn)}` +
            `&copies=${encodeURIComponent(copies)}`,
            { method: "POST" }
        );
        const result = await response.json();
        if (result.success) {
            document.getElementById("addBookForm").reset();
            loadAdminBooks();
        } else {
            alert(result.message);
        }
    } catch (error) {
        console.error("Add book error:", error);
        alert("Unable to add book.");
    }
}
async function editBookAdmin(bookId) {
    const book = allBooksCache.find(b => b.id === bookId);
    if (!book) {
        return;
    }
    const title = prompt("Title:", book.title);
    if (title === null) return;
    const author = prompt("Author:", book.author);
    if (author === null) return;
    const genre = prompt("Genre:", book.genre);
    if (genre === null) return;
    const isbn = prompt("ISBN:", book.isbn);
    if (isbn === null) return;
    try {
        const response = await fetch(
            `/api/admin/updateBook?bookId=${bookId}` +
            `&title=${encodeURIComponent(title)}` +
            `&author=${encodeURIComponent(author)}` +
            `&genre=${encodeURIComponent(genre)}` +
            `&isbn=${encodeURIComponent(isbn)}`,
            { method: "POST" }
        );
        const result = await response.json();
        if (result.success) {
            loadAdminBooks();
        } else {
            alert(result.message);
        }
    } catch (error) {
        console.error("Update book error:", error);
        alert("Unable to update book.");
    }
}
async function deleteBookAdmin(bookId) {
    if (!confirm("Delete this book?")) {
        return;
    }
    try {
        const response = await fetch(
            `/api/admin/deleteBook?bookId=${bookId}`,
            { method: "POST" }
        );
        const result = await response.json();
        if (result.success) {
            loadAdminBooks();
        } else {
            alert(result.message);
        }
    } catch (error) {
        console.error("Delete book error:", error);
        alert("Unable to delete book.");
    }
}
async function loadAllHistory() {
    const table = document.getElementById("allHistoryTable");
    if (!table) {
        return;
    }
    try {
        const response = await fetch("/api/admin/allhistory");
        const records = await response.json();
        if (!records || records.length === 0) {
            table.innerHTML = `
                <tr>
                    <td colspan="6" class="text-center text-muted">
                        No borrowing activity yet.
                    </td>
                </tr>
            `;
            return;
        }
        table.innerHTML = records.map(record => `
            <tr class="${!record.returned && record.fine > 0 ? "table-danger" : ""}">
                <td>${escapeHtml(record.studentId)}</td>
                <td>${escapeHtml(record.bookTitle)}</td>
                <td>${record.status === "PENDING" ? "-" : record.borrowDate}</td>
                <td>${record.dueDate || "-"}</td>
                <td>${statusBadge(record)}</td>
                <td>₹${record.fine}</td>
            </tr>
        `).join("");
    } catch (error) {
        console.error("All history load error:", error);
    }
}

// ================= STATUS LABEL =================

function statusBadge(record) {

    const status = record.status || (record.returned ? "RETURNED" : "APPROVED");

    const labels = {
        PENDING: ["Waiting for librarian", "bg-warning text-dark"],
        APPROVED: ["Borrowed", "bg-primary"],
        REJECTED: ["Rejected", "bg-danger"],
        RETURNED: ["Returned", "bg-success"]
    };

    const item = labels[status] || [status, "bg-secondary"];

    return `<span class="badge ${item[1]}">${item[0]}</span>`;
}

// ================= DUE DATE ALERTS (student) =================
// Shows a banner when a book is due within 2 days (or today)
// and when a due date has been missed.

async function loadAlerts() {

    // Only on pages that show the student dashboard
    if (!document.getElementById("historyTable")) {
        return;
    }

    const studentId =
        localStorage.getItem("studentId") || "STU001";

    try {

        const response = await fetch(
            `/api/alerts?studentId=${encodeURIComponent(studentId)}`
        );

        const data = await response.json();

        let box = document.getElementById("alertBox");

        // If dashboard.html has no #alertBox yet, create one at the top
        if (!box) {

            box = document.createElement("div");
            box.id = "alertBox";
            box.style.margin = "12px auto";
            box.style.maxWidth = "1100px";
            box.style.padding = "0 12px";

            // Put it right above the Home section (not inside the navbar)
            const home = document.getElementById("home");

            if (home && home.parentNode) {
                home.parentNode.insertBefore(box, home);
            } else {
                document.body.insertBefore(box, document.body.firstChild);
            }
        }

        let html = "";

        (data.overdue || []).forEach(item => {

            const lateDays = Math.abs(item.daysLeft);

            html += `
                <div class="alert alert-danger alert-dismissible fade show" role="alert">
                    <strong>Overdue:</strong>
                    "${escapeHtml(item.bookTitle)}" was due on ${item.dueDate}
                    (${lateDays} day${lateDays === 1 ? "" : "s"} late).
                    Fine so far: ₹${item.fine}. Please return it now.
                    <button type="button" class="btn-close" data-bs-dismiss="alert"></button>
                </div>`;
        });

        (data.dueSoon || []).forEach(item => {

            const when = item.daysLeft === 0
                ? "today"
                : item.daysLeft === 1
                    ? "tomorrow"
                    : "in " + item.daysLeft + " days";

            html += `
                <div class="alert alert-warning alert-dismissible fade show" role="alert">
                    <strong>Due soon:</strong>
                    "${escapeHtml(item.bookTitle)}" is due ${when} (${item.dueDate}).
                    Please return it on time to avoid a fine.
                    <button type="button" class="btn-close" data-bs-dismiss="alert"></button>
                </div>`;
        });

        box.innerHTML = html;

    } catch (error) {

        console.error("Alerts load error:", error);
    }
}

// ================= LIBRARIAN: ADD COPIES =================

async function addCopiesAdmin(bookId) {

    const text = prompt("How many copies do you want to add?", "1");

    if (text === null) {
        return;
    }

    const count = parseInt(text, 10);

    if (isNaN(count) || count < 1) {
        alert("Please enter a number of 1 or more.");
        return;
    }

    try {

        const response = await fetch(
            `/api/admin/addCopies?bookId=${bookId}&count=${count}`,
            { method: "POST" }
        );

        const result = await response.json();

        if (result.success) {
            loadAdminBooks();
            loadPendingRequests();
        } else {
            alert(result.message);
        }

    } catch (error) {

        console.error("Add copies error:", error);
        alert("Unable to add copies.");
    }
}

// ================= LIBRARIAN: PENDING BORROW REQUESTS =================

async function loadPendingRequests() {

    // Only on the librarian page
    const bookTable = document.getElementById("adminBookTable");

    if (!bookTable) {
        return;
    }

    let table = document.getElementById("pendingRequestsTable");

    // If librarian.html has no pending-requests table yet, build one
    // just above the book table
    if (!table) {

        const anchor = bookTable.closest("table") || bookTable;

        const wrapper = document.createElement("div");
        wrapper.className = "mb-4";
        wrapper.innerHTML = `
            <h4>Pending Borrow Requests</h4>
            <div class="table-responsive">
                <table class="table table-bordered align-middle">
                    <thead>
                        <tr>
                            <th>Student</th>
                            <th>Book</th>
                            <th>Requested</th>
                            <th>Copies Left</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody id="pendingRequestsTable"></tbody>
                </table>
            </div>`;

        const holder = anchor.closest(".table-responsive") || anchor;

        holder.parentNode.insertBefore(wrapper, holder);

        table = document.getElementById("pendingRequestsTable");
    }

    try {

        const response = await fetch("/api/admin/requests");
        const requests = await response.json();

        if (!requests || requests.length === 0) {

            table.innerHTML = `
                <tr>
                    <td colspan="5" class="text-center text-muted">
                        No pending requests.
                    </td>
                </tr>`;

            return;
        }

        table.innerHTML = requests.map(r => `
            <tr>
                <td>${escapeHtml(r.studentId)}</td>
                <td>${escapeHtml(r.bookTitle)}</td>
                <td>${r.requestDate}</td>
                <td>${r.availableCopies} / ${r.totalCopies}</td>
                <td>
                    <button class="btn btn-sm btn-success"
                            ${r.availableCopies < 1 ? "disabled" : ""}
                            onclick="decideRequest(${r.requestId}, true)">
                        Approve
                    </button>
                    <button class="btn btn-sm btn-outline-danger"
                            onclick="decideRequest(${r.requestId}, false)">
                        Reject
                    </button>
                </td>
            </tr>
        `).join("");

    } catch (error) {

        console.error("Pending requests load error:", error);
    }
}

async function decideRequest(requestId, approve) {

    try {

        const response = await fetch(
            `/api/admin/${approve ? "approve" : "reject"}?requestId=${requestId}`,
            { method: "POST" }
        );

        const result = await response.json();

        if (!result.success) {
            alert(result.message);
        }

        loadPendingRequests();
        loadAdminBooks();
        loadAllHistory();

    } catch (error) {

        console.error("Decision error:", error);
        alert("Unable to update the request.");
    }
}

// ================= PAGE LOAD =================
document.addEventListener(
    "DOMContentLoaded",
    function () {
        const studentId =
            localStorage.getItem("studentId");
        const studentName =
            document.getElementById("studentName");
        if (studentName && studentId) {
            studentName.textContent = studentId;
        }
        loadBooks();
        updateDashboard();
        loadHistory();
        // Librarian panel (only runs if librarian.html elements exist)
        loadAdminBooks();
        loadAllHistory();
        loadPendingRequests();
        // Profile avatar (only runs if dashboard.html elements exist)
        loadAvatar();
    }
);
// ================= PROFILE AVATAR =================
function triggerAvatarUpload() {
    const input = document.getElementById("avatarInput");
    if (input) {
        input.click();
    }
}
function handleAvatarUpload(event) {
    const file = event.target.files[0];
    if (!file) {
        return;
    }
    const studentId = localStorage.getItem("studentId");
    if (!studentId) {
        return;
    }
    const reader = new FileReader();
    reader.onload = function (e) {
        localStorage.setItem("avatar_" + studentId, e.target.result);
        showAvatar(e.target.result);
    };
    reader.readAsDataURL(file);
}
function showAvatar(dataUrl) {
    const img = document.getElementById("studentAvatar");
    const placeholder = document.getElementById("avatarPlaceholder");
    if (!img || !placeholder) {
        return;
    }
    img.src = dataUrl;
    img.style.display = "block";
    placeholder.style.display = "none";
}
function loadAvatar() {
    const studentId = localStorage.getItem("studentId");
    if (!studentId) {
        return;
    }
    const saved = localStorage.getItem("avatar_" + studentId);

    if (saved) {
        showAvatar(saved);
    }
}

function viewAvatar() {

    const studentId = localStorage.getItem("studentId");

    const modalElement = document.getElementById("avatarViewModal");
    const viewImage = document.getElementById("avatarViewImage");
    const viewEmpty = document.getElementById("avatarViewEmpty");

    if (!modalElement || !viewImage || !viewEmpty) {
        return;
    }

    const saved = studentId
        ? localStorage.getItem("avatar_" + studentId)
        : null;

    if (saved) {
        viewImage.src = saved;
        viewImage.style.display = "block";
        viewEmpty.style.display = "none";
    } else {
        viewImage.style.display = "none";
        viewEmpty.style.display = "block";
    }

    const modal = new bootstrap.Modal(modalElement);
    modal.show();
}

// ================= DARK MODE =================

// Applies "light" or "dark" to the whole page (Bootstrap 5.3 theming)
function applyTheme(theme) {

    document.documentElement.setAttribute("data-bs-theme", theme);

    const button = document.getElementById("themeToggle");

    if (button) {
        button.textContent = theme === "dark" ? "\u2600\uFE0F" : "\uD83C\uDF19";
        button.title = theme === "dark"
            ? "Switch to light mode"
            : "Switch to dark mode";
    }
}

function toggleTheme() {

    const current =
        document.documentElement.getAttribute("data-bs-theme") === "dark"
            ? "dark"
            : "light";

    const next = current === "dark" ? "light" : "dark";

    localStorage.setItem("theme", next);

    applyTheme(next);
}

// Adds the floating toggle button to every page
document.addEventListener("DOMContentLoaded", function () {

    const button = document.createElement("button");

    button.id = "themeToggle";
    button.type = "button";
    button.className = "theme-toggle";
    button.onclick = toggleTheme;

    document.body.appendChild(button);

    applyTheme(localStorage.getItem("theme") || "light");
});


// ================= WAITING LIST (student) =================

function requestFromWaitlist(bookId) {

    const book = allBooksCache.find(b => b.id === bookId);

    if (book) {
        borrowBook(book.title);
    }
}

async function loadWaitlist() {

    const table = document.getElementById("waitlistTable");

    // Only on the student dashboard
    if (!table) {
        return;
    }

    const studentId =
        localStorage.getItem("studentId") || "STU001";

    try {

        const response = await fetch(
            `/api/waitlist?studentId=${encodeURIComponent(studentId)}`
        );

        const entries = await response.json();

        myWaitlist = {};

        (entries || []).forEach(e => {
            myWaitlist[e.bookId] = e;
        });

        if (!entries || entries.length === 0) {

            table.innerHTML = `
                <tr>
                    <td colspan="4" class="text-center text-muted">
                        You are not on any waiting list.
                    </td>
                </tr>`;

        } else {

            table.innerHTML = entries.map(e => `
                <tr>
                    <td>${escapeHtml(e.bookTitle)}</td>
                    <td>${e.joinedDate}</td>
                    <td>${e.status === "NOTIFIED"
                        ? `<span class="badge bg-success">Available - reserved for you until ${e.holdUntil}</span>`
                        : `<span class="badge bg-warning text-dark">Waiting - position #${e.position}</span>`}
                    </td>
                    <td>
                        ${e.status === "NOTIFIED"
                            ? `<button class="btn btn-sm btn-success me-1"
                                       onclick="requestFromWaitlist(${e.bookId})">Request</button>`
                            : ""}
                        <button class="btn btn-sm btn-outline-danger"
                                onclick="leaveWaitlist(${e.bookId})">Leave</button>
                    </td>
                </tr>
            `).join("");
        }

        // Banner for every book that is now waiting for this student
        const box = document.getElementById("waitlistAlertBox");

        if (box) {

            box.innerHTML = (entries || [])
                .filter(e => e.status === "NOTIFIED")
                .map(e => `
                    <div class="alert alert-success alert-dismissible fade show" role="alert">
                        <strong>Good news:</strong>
                        "${escapeHtml(e.bookTitle)}" is available and reserved for you
                        until ${e.holdUntil}.
                        <button type="button" class="btn btn-sm btn-success ms-2"
                                onclick="requestFromWaitlist(${e.bookId})">
                            Request now
                        </button>
                        <button type="button" class="btn-close" data-bs-dismiss="alert"></button>
                    </div>`)
                .join("");
        }

        // Redraw the book cards so their buttons match
        if (allBooksCache.length > 0
                && document.getElementById("bookList")) {

            renderBookList(allBooksCache);
            searchBooks();
        }

    } catch (error) {

        console.error("Waiting list load error:", error);
    }
}

async function joinWaitlist(bookId) {

    const studentId =
        localStorage.getItem("studentId") || "STU001";

    try {

        const response = await fetch(
            `/api/waitlist/join?studentId=${encodeURIComponent(studentId)}&bookId=${bookId}`,
            { method: "POST" }
        );

        const result = await response.json();

        if (result.success) {

            alert(
                result.message
                + (result.hasContact
                    ? ""
                    : "\n\nTip: add your email or phone under "
                      + "Notification Settings to get alerts.")
            );

            loadWaitlist();
            loadBooks();

        } else {

            alert(result.message);
        }

    } catch (error) {

        console.error("Join waiting list error:", error);
        alert("Unable to connect to Java backend.");
    }
}

async function leaveWaitlist(bookId) {

    if (!confirm("Leave the waiting list for this book?")) {
        return;
    }

    const studentId =
        localStorage.getItem("studentId") || "STU001";

    try {

        const response = await fetch(
            `/api/waitlist/leave?studentId=${encodeURIComponent(studentId)}&bookId=${bookId}`,
            { method: "POST" }
        );

        const result = await response.json();

        if (!result.success) {
            alert(result.message);
        }

        loadWaitlist();
        loadBooks();

    } catch (error) {

        console.error("Leave waiting list error:", error);
        alert("Unable to connect to Java backend.");
    }
}


// ================= NOTIFICATION SETTINGS (email / SMS) =================

async function loadContactSettings() {

    const form = document.getElementById("contactForm");

    if (!form) {
        return;
    }

    const studentId =
        localStorage.getItem("studentId") || "STU001";

    try {

        const response = await fetch(
            `/api/contact?studentId=${encodeURIComponent(studentId)}`
        );

        const c = await response.json();

        let email = c.email;

        // First time: use the email the student gave when creating the account
        if (!email) {

            try {

                const users =
                    JSON.parse(localStorage.getItem("libraryUsers")) || [];

                const me = users.find(u => u.studentId === studentId);

                if (me && me.email) {
                    email = me.email;
                }

            } catch (ignored) {
            }
        }

        document.getElementById("contactEmail").value = email || "";
        document.getElementById("contactPhone").value = c.phone || "";
        document.getElementById("contactEmailOn").checked = c.emailEnabled;
        document.getElementById("contactSmsOn").checked = c.smsEnabled;

        const note = document.getElementById("contactModeNote");

        if (note) {
            note.textContent =
                "Email: " + (c.emailConfigured ? "live" : "demo mode (logged only)")
                + "  |  SMS: " + (c.smsConfigured ? "live" : "demo mode (logged only)");
        }

    } catch (error) {

        console.error("Contact settings load error:", error);
    }
}

async function saveContactSettings(event) {

    event.preventDefault();

    const studentId =
        localStorage.getItem("studentId") || "STU001";

    const email = document.getElementById("contactEmail").value;
    const phone = document.getElementById("contactPhone").value;
    const emailOn = document.getElementById("contactEmailOn").checked;
    const smsOn = document.getElementById("contactSmsOn").checked;

    const message = document.getElementById("contactMessage");

    try {

        const response = await fetch(
            `/api/contact?studentId=${encodeURIComponent(studentId)}`
            + `&email=${encodeURIComponent(email)}`
            + `&phone=${encodeURIComponent(phone)}`
            + `&emailEnabled=${emailOn}&smsEnabled=${smsOn}`,
            { method: "POST" }
        );

        const result = await response.json();

        message.innerHTML = `
            <div class="alert alert-${result.success ? "success" : "danger"} mt-3 mb-0">
                ${escapeHtml(result.message)}
            </div>`;

    } catch (error) {

        console.error("Contact settings save error:", error);

        message.innerHTML = `
            <div class="alert alert-danger mt-3 mb-0">
                Unable to connect to Java backend.
            </div>`;
    }
}

async function loadNotifications() {

    const table = document.getElementById("notificationTable");

    if (!table) {
        return;
    }

    const studentId =
        localStorage.getItem("studentId") || "STU001";

    try {

        const response = await fetch(
            `/api/notifications?studentId=${encodeURIComponent(studentId)}`
        );

        const list = await response.json();

        if (!list || list.length === 0) {

            table.innerHTML = `
                <tr>
                    <td colspan="4" class="text-center text-muted">
                        No notifications yet.
                    </td>
                </tr>`;

            return;
        }

        table.innerHTML = list.map(n => `
            <tr>
                <td>${escapeHtml(n.time)}</td>
                <td>${escapeHtml(n.channel)}</td>
                <td>${escapeHtml(n.subject)}</td>
                <td>
                    <span class="badge ${n.status === "SENT" ? "bg-success"
                        : n.status === "SIMULATED" ? "bg-info text-dark"
                        : n.status === "NO_CONTACT" ? "bg-secondary"
                        : "bg-danger"}">
                        ${escapeHtml(n.status === "NO_CONTACT"
                            ? "no contact saved" : n.status.toLowerCase())}
                    </span>
                </td>
            </tr>
        `).join("");

    } catch (error) {

        console.error("Notifications load error:", error);
    }
}


// ================= LIBRARIAN: WAITING LIST =================

async function loadWaitlistAdmin() {

    const table = document.getElementById("adminWaitlistTable");

    // Only on the librarian page
    if (!table) {
        return;
    }

    try {

        const response = await fetch("/api/admin/waitlist");
        const entries = await response.json();

        if (!entries || entries.length === 0) {

            table.innerHTML = `
                <tr>
                    <td colspan="5" class="text-center text-muted">
                        Nobody is waiting for a book.
                    </td>
                </tr>`;

            return;
        }

        table.innerHTML = entries.map(e => `
            <tr>
                <td>${escapeHtml(e.studentId)}</td>
                <td>${escapeHtml(e.bookTitle)}</td>
                <td>${e.joinedDate}</td>
                <td>${e.status === "NOTIFIED"
                    ? `<span class="badge bg-success">Copy held until ${e.holdUntil}</span>`
                    : `<span class="badge bg-warning text-dark">Waiting</span>`}
                </td>
                <td>${e.status === "NOTIFIED" ? "-" : "#" + e.position}</td>
            </tr>
        `).join("");

    } catch (error) {

        console.error("Waiting list (admin) load error:", error);
    }
}

document.addEventListener("DOMContentLoaded", function () {

    loadWaitlist();
    loadContactSettings();
    loadNotifications();
    loadWaitlistAdmin();

    // Keep the librarian's waiting list fresh
    if (document.getElementById("adminWaitlistTable")) {
        setInterval(loadWaitlistAdmin, 30000);
    }
});