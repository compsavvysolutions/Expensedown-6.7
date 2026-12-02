import com.compsavvy.expensedown.mail.SmtpClient;
import java.util.*;
public class SmtpTest {
    public static void main(String[] a) throws Exception {
        SmtpClient.Config c = new SmtpClient.Config();
        c.host = "127.0.0.1"; c.port = 2525; c.ssl = false; c.startTls = false; c.user = "me@gmail.com"; c.password = "app-pass-123";
        List<SmtpClient.Attachment> atts = new ArrayList<>();
        atts.add(new SmtpClient.Attachment("today.csv", "text/csv", "Date,Amount\n2026-11-29,300\n.dot line\n".getBytes("UTF-8")));
        SmtpClient.send(c, "me@gmail.com", "me@gmail.com", "ExpenceDown – दैनिक अहवाल ₹300", "Spent ₹300\nडी मार्ट ₹300\n.leading dot\nEnd", atts);
        System.out.println("SENT OK");
    }
}
