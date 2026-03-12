package org.example;

import java.io.*;
import java.net.*;
import java.util.*;

public class Pop3Server {

    private static final int PORT = 1100;

    public static void main(String[] args) {

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {

            System.out.println("POP3 Server started on port " + PORT);

            while (true) {
                Socket clientSocket = serverSocket.accept();
                new Pop3Session(clientSocket).start();
            }

        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}

class Pop3Session extends Thread {

    private Socket socket;
    private BufferedReader in;
    private PrintWriter out;

    enum State {
        AUTHORIZATION,
        TRANSACTION,
        UPDATE
    }

    private State state = State.AUTHORIZATION;

    private String username;
    private File userDir;

    private List<File> emails = new ArrayList<>();
    private List<Boolean> deletionFlags = new ArrayList<>();

    // simple authentication database
    private static final Map<String,String> USERS = new HashMap<>();

    static {
        USERS.put("user","123");
    }

    public Pop3Session(Socket socket) {
        this.socket = socket;
    }

    public void run() {

        try {

            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            out = new PrintWriter(socket.getOutputStream(), true);

            out.println("+OK POP3 server ready");

            String line;

            while ((line = in.readLine()) != null) {

                String[] parts = line.split(" ",2);
                String command = parts[0].toUpperCase();
                String arg = parts.length>1 ? parts[1] : "";

                switch (command) {

                    case "USER": handleUser(arg); break;
                    case "PASS": handlePass(arg); break;
                    case "STAT": handleStat(); break;
                    case "LIST": handleList(arg); break;
                    case "RETR": handleRetr(arg); break;
                    case "DELE": handleDele(arg); break;
                    case "RSET": handleRset(); break;
                    case "NOOP": out.println("+OK"); break;
                    case "QUIT": handleQuit(); return;

                    default:
                        out.println("-ERR unknown command");
                }
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void handleUser(String arg) {

        if(state != State.AUTHORIZATION){
            out.println("-ERR command not valid now");
            return;
        }

        if(!USERS.containsKey(arg)){
            out.println("-ERR no such user");
            return;
        }

        username = arg;
        userDir = new File("mailserver/"+username);

        if(!userDir.exists()){
            userDir.mkdirs();
        }

        out.println("+OK user accepted");
    }

    private void handlePass(String arg){

        if(state != State.AUTHORIZATION){
            out.println("-ERR command not valid now");
            return;
        }

        if(username == null){
            out.println("-ERR USER required");
            return;
        }

        if(!USERS.get(username).equals(arg)){
            out.println("-ERR invalid login");
            return;
        }

        loadEmails();

        state = State.TRANSACTION;

        out.println("+OK mailbox locked and ready");
    }

    private void loadEmails(){

        File[] files = userDir.listFiles();

        emails = new ArrayList<>();
        deletionFlags = new ArrayList<>();

        if(files != null){

            Arrays.sort(files);

            for(File f : files){
                if(f.isFile()){
                    emails.add(f);
                    deletionFlags.add(false);
                }
            }
        }
    }

    private void handleStat(){

        if(state != State.TRANSACTION){
            out.println("-ERR not authorized");
            return;
        }

        int count=0;
        long size=0;

        for(int i=0;i<emails.size();i++){

            if(!deletionFlags.get(i)){
                count++;
                size += emails.get(i).length();
            }
        }

        out.println("+OK "+count+" "+size);
    }

    private void handleList(String arg){

        if(state != State.TRANSACTION){
            out.println("-ERR not authorized");
            return;
        }

        if(arg.isEmpty()){

            out.println("+OK scan listing follows");

            for(int i=0;i<emails.size();i++){

                if(!deletionFlags.get(i)){
                    out.println((i+1)+" "+emails.get(i).length());
                }
            }

            out.println(".");
        }
        else{

            try{

                int index=Integer.parseInt(arg)-1;

                if(index<0 || index>=emails.size() || deletionFlags.get(index)){
                    out.println("-ERR no such message");
                    return;
                }

                out.println("+OK "+(index+1)+" "+emails.get(index).length());

            }catch(NumberFormatException e){
                out.println("-ERR invalid message number");
            }
        }
    }

    private void handleRetr(String arg){

        if(state != State.TRANSACTION){
            out.println("-ERR not authorized");
            return;
        }

        try{

            int index=Integer.parseInt(arg)-1;

            if(index<0 || index>=emails.size() || deletionFlags.get(index)){
                out.println("-ERR no such message");
                return;
            }

            File f = emails.get(index);

            out.println("+OK message follows");

            BufferedReader r = new BufferedReader(new FileReader(f));

            String l;

            while((l=r.readLine())!=null){
                out.println(l);
            }

            r.close();

            out.println(".");

        }catch(Exception e){
            out.println("-ERR invalid message number");
        }
    }

    private void handleDele(String arg){

        if(state != State.TRANSACTION){
            out.println("-ERR not authorized");
            return;
        }

        try{

            int index=Integer.parseInt(arg)-1;

            if(index<0 || index>=emails.size() || deletionFlags.get(index)){
                out.println("-ERR no such message");
                return;
            }

            deletionFlags.set(index,true);

            out.println("+OK message marked for deletion");

        }catch(NumberFormatException e){
            out.println("-ERR invalid message number");
        }
    }

    private void handleRset(){

        if(state != State.TRANSACTION){
            out.println("-ERR not authorized");
            return;
        }

        for(int i=0;i<deletionFlags.size();i++){
            deletionFlags.set(i,false);
        }

        out.println("+OK reset");
    }

    private void handleQuit(){

        if(state == State.TRANSACTION){

            state = State.UPDATE;

            for(int i=0;i<emails.size();i++){

                if(deletionFlags.get(i)){
                    emails.get(i).delete();
                }
            }
        }

        out.println("+OK POP3 server signing off");

        try{
            socket.close();
        }catch(Exception ignored){}
    }
}