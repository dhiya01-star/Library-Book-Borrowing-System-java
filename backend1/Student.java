public class Student extends User {

    public Student(String name, String userId) {
        super(name, userId);
    }

    @Override
    public String getRole() {
        return "Student";
    }
}