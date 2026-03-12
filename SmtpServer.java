package org.example;

import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class SmtpServer {

    private static final int PORT = 2525;

    public static void main(String[] args) {

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {

            System.out.println("SMTP Server started on port " + PORT);

            while (true) {

                Socket clientSocket = serverSocket.accept();

                System.out.println("Connection from " + clientSocket.getInetAddress());

                new SmtpSession(clientSocket).start();
            }

        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}

class SmtpSession extends Thread {

    private Socket socket;
    private BufferedReader in;
    private PrintWriter out;

    enum State {
        CONNECTED,
        HELO,
        MAIL,
        RCPT,
        DATA
    }

    private State state = State.CONNECTED;

    private String sender;
    private List<String> recipients = new ArrayList<>();
    private StringBuilder dataBuffer = new StringBuilder();

    public SmtpSession(Socket socket) {
        this.socket = socket;
    }

    public void run() {

        try {

            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            out = new PrintWriter(socket.getOutputStream(), true);

            out.println("220 smtp.example.com Service Ready");

            String line;

            while ((line = in.readLine()) != null) {

                if (state == State.DATA) {

                    if (line.equals(".")) {

                        storeEmail(dataBuffer.toString());

                        dataBuffer.setLength(0);
                        sender = null;
                        recipients.clear();

                        state = State.HELO;

                        out.println("250 OK: Message accepted");

                        continue;
                    }

                    dataBuffer.append(line).append("\r\n");
                    continue;
                }

                String command = getCommand(line);
                String arg = getArgument(line);

                switch (command) {

                    case "HELO":
                        handleHelo(arg);
                        break;

                    case "EHLO":
                        handleEhlo(arg);
                        break;

                    case "MAIL":
                        handleMail(arg);
                        break;

                    case "RCPT":
                        handleRcpt(arg);
                        break;

                    case "DATA":
                        handleData();
                        break;

                    case "NOOP":
                        out.println("250 OK");
                        break;

                    case "RSET":
                        handleRset();
                        break;

                    case "QUIT":
                        out.println("221 Bye");
                        socket.close();
                        return;

                    default:
                        out.println("500 Command unrecognized");
                }
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void handleHelo(String arg) {

        state = State.HELO;

        sender = null;
        recipients.clear();

        out.println("250 Hello " + arg);
    }

    private void handleEhlo(String arg) {

        state = State.HELO;

        sender = null;
        recipients.clear();

        out.println("250-smtp.example.com Hello " + arg);
        out.println("250-SIZE 35882577");
        out.println("250-PIPELINING");
        out.println("250 HELP");
    }

    private void handleMail(String arg) {

        if (state != State.HELO) {
            out.println("503 Bad sequence of commands");
            return;
        }

        if (!arg.toUpperCase().startsWith("FROM:")) {
            out.println("501 Syntax error");
            return;
        }

        String email = extractEmail(arg.substring(5));

        if (email == null) {
            out.println("501 Syntax error");
            return;
        }

        sender = email;

        state = State.MAIL;

        out.println("250 OK");
    }

    private void handleRcpt(String arg) {

        if (state != State.MAIL && state != State.RCPT) {
            out.println("503 Bad sequence of commands");
            return;
        }

        if (!arg.toUpperCase().startsWith("TO:")) {
            out.println("501 Syntax error");
            return;
        }

        String email = extractEmail(arg.substring(3));

        if (email == null) {
            out.println("501 Syntax error");
            return;
        }

        String username = email.split("@")[0];

        File userDir = new File("mailserver/" + username);

        if (!userDir.exists()) {
            userDir.mkdirs();
        }

        recipients.add(email);

        state = State.RCPT;

        out.println("250 OK");
    }

    private void handleData() {

        if (state != State.RCPT || recipients.isEmpty()) {
            out.println("503 Bad sequence of commands");
            return;
        }

        state = State.DATA;

        out.println("354 End data with <CRLF>.<CRLF>");
    }

    private void handleRset() {

        sender = null;
        recipients.clear();
        dataBuffer.setLength(0);

        state = State.HELO;

        out.println("250 OK");
    }

    private String getCommand(String line) {

        int i = line.indexOf(' ');

        if (i == -1) return line.toUpperCase();

        return line.substring(0, i).toUpperCase();
    }

    private String getArgument(String line) {

        int i = line.indexOf(' ');

        if (i == -1) return "";

        return line.substring(i + 1).trim();
    }

    private String extractEmail(String input) {

        input = input.replaceAll("[<>]", "").trim();

        if (input.contains("@")) return input;

        return null;
    }

    private void storeEmail(String data) {

        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());

        for (String recipient : recipients) {

            String username = recipient.split("@")[0];

            File userDir = new File("mailserver/" + username);

            if (!userDir.exists()) userDir.mkdirs();

            File emailFile = new File(userDir, timestamp + ".txt");

            try (PrintWriter writer = new PrintWriter(new FileWriter(emailFile))) {

                writer.println("From: " + sender);
                writer.println("To: " + recipient);
                writer.println("Date: " + new Date());
                writer.println();
                writer.println(data);

                System.out.println("Stored email for " + recipient);

            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }
}