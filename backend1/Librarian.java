public class Librarian extends User {

    public Librarian(String name, String userId) {
        super(name, userId);
    }

    @Override
    public String getRole() {
        return "Librarian";
    }
}