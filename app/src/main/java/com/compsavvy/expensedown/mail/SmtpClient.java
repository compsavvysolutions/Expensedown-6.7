package com.compsavvy.expensedown.mail;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Minimal SMTP client (no external library, no API key): sends one e-mail with optional attachments using the
 * user's own mailbox and an app password. Supports implicit TLS (port 465) and STARTTLS (port 587).
 * Must be called off the main thread.
 */
public final class SmtpClient {

    public static final class Attachment {
        public final String name;
        public final String mime;
        public final byte[] data;

        public Attachment(String name, String mime, byte[] data) {
            this.name = name;
            this.mime = mime;
            this.data = data;
        }
    }

    public static final class Config {
        public String host;
        public int port = 465;
        public boolean ssl = true;        // implicit TLS
        public boolean startTls = false;  // upgrade after EHLO (port 587)
        public String user;
        public String password;
        public int timeoutMs = 20000;
    }

    private Socket socket;
    private BufferedReader in;
    private OutputStream out;

    private SmtpClient() { }

    public static void send(Config cfg, String from, String to, String subject, String textBody, List<Attachment> attachments)
            throws IOException {
        new SmtpClient().run(cfg, from, to, subject, textBody, attachments == null ? new ArrayList<Attachment>() : attachments);
    }

    private void run(Config cfg, String from, String to, String subject, String body, List<Attachment> atts) throws IOException {
        try {
            if (cfg.ssl) {
                SSLSocket s = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket();
                s.connect(new InetSocketAddress(cfg.host, cfg.port), cfg.timeoutMs);
                socket = s;
            } else {
                socket = new Socket();
                socket.connect(new InetSocketAddress(cfg.host, cfg.port), cfg.timeoutMs);
            }
            socket.setSoTimeout(cfg.timeoutMs);
            open();
            expect(readReply(), 220);
            expect(command("EHLO expencedown.local"), 250);
            if (cfg.startTls && !cfg.ssl) {
                expect(command("STARTTLS"), 220);
                SSLSocket s = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(socket, cfg.host, cfg.port, true);
                s.startHandshake();
                socket = s;
                open();
                expect(command("EHLO expencedown.local"), 250);
            }
            if (cfg.user != null && !cfg.user.isEmpty()) {
                expect(command("AUTH LOGIN"), 334);
                expect(command(b64(cfg.user)), 334);
                expect(command(b64(cfg.password)), 235);
            }
            expect(command("MAIL FROM:<" + clean(from) + ">"), 250);
            expect(command("RCPT TO:<" + clean(to) + ">"), 250, 251);
            expect(command("DATA"), 354);
            write(dotStuff(buildMessage(from, to, subject, body, atts)));
            write("\r\n.\r\n");
            expect(readReply(), 250);
            try {
                command("QUIT");
            } catch (IOException ignored) {
                // server may close at once
            }
        } finally {
            try {
                if (socket != null) socket.close();
            } catch (IOException ignored) {
                // nothing to do
            }
        }
    }

    private void open() throws IOException {
        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        out = socket.getOutputStream();
    }

    private String command(String line) throws IOException {
        write(line + "\r\n");
        return readReply();
    }

    private void write(String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /** Reads a (possibly multi-line) reply and returns it; the last line starts with "NNN " (no dash). */
    private String readReply() throws IOException {
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = in.readLine()) != null) {
            sb.append(line).append('\n');
            if (line.length() < 4 || line.charAt(3) != '-') break;
        }
        if (sb.length() == 0) throw new IOException("Connection closed by mail server");
        return sb.toString();
    }

    private static void expect(String reply, int... codes) throws IOException {
        int code;
        try {
            code = Integer.parseInt(reply.substring(0, 3));
        } catch (Exception e) {
            throw new IOException("Unexpected mail server reply: " + reply);
        }
        for (int c : codes) if (c == code) return;
        throw new IOException("Mail server said: " + reply.trim());
    }

    private static String clean(String addr) {
        return addr.replace("<", "").replace(">", "").replace("\r", "").replace("\n", "").trim();
    }

    private static String b64(String s) {
        return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String wrap76(byte[] data) {
        String enc = Base64.getEncoder().encodeToString(data);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < enc.length(); i += 76) {
            sb.append(enc, i, Math.min(enc.length(), i + 76)).append("\r\n");
        }
        return sb.toString();
    }

    /** RFC 2047 encoded-word for non-ASCII header text. */
    static String encodeHeader(String s) {
        boolean ascii = true;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 126 || s.charAt(i) < 32) ascii = false;
        if (ascii) return s;
        return "=?UTF-8?B?" + Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8)) + "?=";
    }

    static String buildMessage(String from, String to, String subject, String body, List<Attachment> atts) {
        String boundary = "=_ExpenceDown_" + UUID.randomUUID().toString().replace("-", "");
        StringBuilder m = new StringBuilder();
        m.append("From: ").append(clean(from)).append("\r\n");
        m.append("To: ").append(clean(to)).append("\r\n");
        m.append("Subject: ").append(encodeHeader(subject.replace("\r", " ").replace("\n", " "))).append("\r\n");
        m.append("MIME-Version: 1.0\r\n");
        m.append("Date: ").append(new java.text.SimpleDateFormat("EEE, d MMM yyyy HH:mm:ss Z", java.util.Locale.US)
                .format(new java.util.Date())).append("\r\n");
        if (atts.isEmpty()) {
            m.append("Content-Type: text/plain; charset=UTF-8\r\n");
            m.append("Content-Transfer-Encoding: base64\r\n\r\n");
            m.append(wrap76(body.getBytes(StandardCharsets.UTF_8)));
        } else {
            m.append("Content-Type: multipart/mixed; boundary=\"").append(boundary).append("\"\r\n\r\n");
            m.append("--").append(boundary).append("\r\n");
            m.append("Content-Type: text/plain; charset=UTF-8\r\n");
            m.append("Content-Transfer-Encoding: base64\r\n\r\n");
            m.append(wrap76(body.getBytes(StandardCharsets.UTF_8)));
            for (Attachment a : atts) {
                m.append("--").append(boundary).append("\r\n");
                m.append("Content-Type: ").append(a.mime).append("; name=\"").append(a.name).append("\"\r\n");
                m.append("Content-Transfer-Encoding: base64\r\n");
                m.append("Content-Disposition: attachment; filename=\"").append(a.name).append("\"\r\n\r\n");
                m.append(wrap76(a.data));
            }
            m.append("--").append(boundary).append("--\r\n");
        }
        return m.toString();
    }

    /** SMTP transparency: a line starting with "." gets a second ".". */
    static String dotStuff(String msg) {
        String s = msg.replace("\r\n.", "\r\n..");
        return s.startsWith(".") ? "." + s : s;
    }

    static byte[] readAll(java.io.InputStream is) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toByteArray();
    }
}
