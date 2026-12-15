// How to reach a student: email and/or phone, and which channels are on.
public class Contact {

    private String studentId;
    private String email;
    private String phone;
    private boolean emailEnabled;
    private boolean smsEnabled;

    public Contact(String studentId, String email, String phone,
                   boolean emailEnabled, boolean smsEnabled) {
        this.studentId = studentId;
        this.email = email == null ? "" : email.trim();
        this.phone = phone == null ? "" : phone.trim();
        this.emailEnabled = emailEnabled;
        this.smsEnabled = smsEnabled;
    }

    public String getStudentId() { return studentId; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public boolean isEmailEnabled() { return emailEnabled; }
    public boolean isSmsEnabled() { return smsEnabled; }

    // At least one channel is switched on AND has an address/number
    public boolean hasAnyChannel() {
        return (emailEnabled && !email.isEmpty())
                || (smsEnabled && !phone.isEmpty());
    }

    // studentId,emailEnabled,smsEnabled,phone,email
    @Override
    public String toString() {
        return studentId + "," + emailEnabled + "," + smsEnabled
                + "," + phone + "," + email;
    }
}