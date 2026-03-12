package org.example;

import java.io.*;
import java.net.*;
import java.util.*;

public class ImapServer {

    private static final int PORT = 14300;

    enum State {
        NOT_AUTHENTICATED,
        AUTHENTICATED,
        SELECTED,
        LOGOUT
    }

    static class Message {
        int id;
        String from;
        String subject;
        String body;
        boolean seen = false;

        Message(int id, String from, String subject, String body) {
            this.id = id;
            this.from = from;
            this.subject = subject;
            this.body = body;
        }
    }

    public static void main(String[] args) throws Exception {

        ServerSocket serverSocket = new ServerSocket(PORT);
        System.out.println("IMAP Server started on port " + PORT);

        while (true) {
            Socket client = serverSocket.accept();
            new Thread(new ClientHandler(client)).start();
        }
    }

    static class ClientHandler implements Runnable {

        Socket socket;
        BufferedReader in;
        PrintWriter out;

        State state = State.NOT_AUTHENTICATED;

        List<Message> inbox = new ArrayList<>();

        ClientHandler(Socket socket) throws IOException {
            this.socket = socket;
            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            out = new PrintWriter(socket.getOutputStream(), true);

            inbox.add(new Message(1, "alice@mail.com", "Test message", "Hello from IMAP server"));
            inbox.add(new Message(2, "bob@mail.com", "Meeting", "Meeting tomorrow"));
        }

        public void run() {

            try {

                out.println("* OK IMAP4rev1 Service Ready");

                String line;

                while ((line = in.readLine()) != null) {

                    System.out.println("Client: " + line);

                    String[] parts = line.split(" ", 3);
                    String tag = parts[0];
                    String command = parts[1].toUpperCase();

                    switch (command) {

                        case "LOGIN":
                            handleLogin(tag, parts);
                            break;

                        case "SELECT":
                            handleSelect(tag, parts);
                            break;

                        case "FETCH":
                            handleFetch(tag, parts);
                            break;

                        case "STORE":
                            handleStore(tag, parts);
                            break;

                        case "SEARCH":
                            handleSearch(tag, parts);
                            break;

                        case "LOGOUT":
                            out.println("* BYE IMAP server logging out");
                            out.println(tag + " OK LOGOUT completed");
                            state = State.LOGOUT;
                            socket.close();
                            return;

                        default:
                            out.println(tag + " BAD Unknown command");
                    }

                }

            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        void handleLogin(String tag, String[] parts) {

            if (state != State.NOT_AUTHENTICATED) {
                out.println(tag + " BAD Already authenticated");
                return;
            }

            state = State.AUTHENTICATED;
            out.println(tag + " OK LOGIN completed");
        }

        void handleSelect(String tag, String[] parts) {

            if (state != State.AUTHENTICATED) {
                out.println(tag + " BAD Must login first");
                return;
            }

            if (!parts[2].equalsIgnoreCase("INBOX")) {
                out.println(tag + " NO Mailbox does not exist");
                return;
            }

            state = State.SELECTED;

            out.println("* " + inbox.size() + " EXISTS");
            out.println(tag + " OK SELECT completed");
        }

        void handleFetch(String tag, String[] parts) {

            if (state != State.SELECTED) {
                out.println(tag + " BAD Must SELECT mailbox first");
                return;
            }

            int id = Integer.parseInt(parts[2].split(" ")[0]);

            Message msg = inbox.get(id - 1);

            out.println("* " + id + " FETCH (BODY[HEADER] {");
            out.println("From: " + msg.from);
            out.println("Subject: " + msg.subject);
            out.println("}");
            out.println(tag + " OK FETCH completed");

            msg.seen = true;
        }

        void handleStore(String tag, String[] parts) {

            if (state != State.SELECTED) {
                out.println(tag + " BAD Must SELECT mailbox first");
                return;
            }

            int id = Integer.parseInt(parts[2].split(" ")[0]);

            Message msg = inbox.get(id - 1);

            msg.seen = true;

            out.println(tag + " OK STORE completed");
        }

        void handleSearch(String tag, String[] parts) {

            if (state != State.SELECTED) {
                out.println(tag + " BAD Must SELECT mailbox first");
                return;
            }

            List<Integer> result = new ArrayList<>();

            for (Message m : inbox) {
                if (m.from.contains("alice")) {
                    result.add(m.id);
                }
            }

            out.print("* SEARCH ");
            for (int r : result) {
                out.print(r + " ");
            }
            out.println();

            out.println(tag + " OK SEARCH completed");
        }
    }
}