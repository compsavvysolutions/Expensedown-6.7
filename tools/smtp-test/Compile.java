import javax.tools.*;
public class Compile { public static void main(String[] a) throws Exception {
  JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
  int r = jc.run(null,null,null,"-d","/tmp/smtpout","/home/claude/ExpenceDown/app/src/main/java/com/compsavvy/expensedown/mail/SmtpClient.java","/home/claude/proto/mail/SmtpTest.java");
  System.out.println("javac exit "+r); } }
