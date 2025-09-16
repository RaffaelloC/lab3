package server_run;

import java.net.*;
import java.io.*;
import java.util.TreeMap;
import java.util.regex.Pattern;
import javax.net.ssl.SSLSocket;
import user_utils.*;
import order_book.*;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.regex.Matcher;
import java.util.Comparator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Optional; 
import user_utils.*;
import order_book.*;
import java.util.TreeSet;
import java.util.Iterator;
import java.util.concurrent.*;
import java.util.concurrent.ExecutorService;
import java.lang.reflect.Type;
import com.google.gson.reflect.TypeToken;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

 public class ClientHandler implements Runnable {
        private PrintWriter out;
        private BufferedReader in;
        private static final String greeting = "Welcome to CROSS! An application for cryptocurrency trading! What operation are you willing to do today?\nType help to see the commands";
        private static final String help = "avaliable commands:\nregister\nlogin\nlogout\nupdateCredentials\ninsertlimiorder\ninsertmarketorder\ninsertstoporder\ncancelorder\npricehistory";
        private ArrayList<User> user_list;
        private TreeMap<String, Address> address_list;
        private User logged_user = null;
        private boolean logged = false;
        private Socket client_socket;
        private Object user_db_mutex;
        private OrderBook pending_orders;
        private ServerConfig cfg;
        private Integer port;

        public ClientHandler(ArrayList<User> user_list, Socket client_socket, Object user_mutex, 
            TreeMap<String, Address> ip_list, OrderBook order_list, ServerConfig cfg){          
            this.address_list = ip_list;
            this.client_socket = client_socket;
            this.user_list = user_list;
            this.user_db_mutex = user_mutex;
            this.pending_orders = order_list;
            this.cfg = cfg;
        }
        
        //notifica gli utenti che hanno avuto un match per le loro ordine, come si puo' vedere la funzione non e' sincronizzata poiche non e' condivisa tra i thread 
        //l'array di utenti da notificare e' locale per ogni thread 

        public void notify_users(ArrayList<Order> notify, int udp_port){
            String username;
            Address ip;
            try {
                DatagramSocket udp_socket = new DatagramSocket(udp_port);
                for(int i = notify.size() - 1; i >= 0; i--){
                    username = notify.get(i).get_username();
                    System.out.println("notifying " + username);
                    ip = address_list.get(username);
                    if(ip == null){
                        System.out.println(username + " not online!");
                        notify.remove(i);
                        continue;
                    }
                    else{
                        DatagramPacket notification = new DatagramPacket(notify.get(i).toString().getBytes("UTF-8"),
                            notify.get(i).toString().getBytes("UTF-8").length, ip.get_ip(), ip.get_port());
                        udp_socket.send(notification);
                        notify.remove(i);
                    }
                }
                udp_socket.close();
            }
            catch(Exception e){
                System.out.println(e);
            }
        }

        //funzione per aggiungere nuovo utente nella lista degli utenti loggati

        public synchronized boolean add_user_list(User user_login){
            Optional<User> user = this.user_list.stream().filter(x -> x.get_username().equals(user_login.get_username())).findFirst();
            if(user.isPresent()){
                return false;
            }
            Address user_ip = new Address(user_login.get_username(), this.client_socket.getInetAddress(), port);
            this.address_list.put(user_login.get_username(), user_ip);
            this.user_list.add(user_login);
            return true;
        };
        
               
        //toglie l'utente dalla lista di loggati

        public synchronized boolean remove_user_list(){
            for(int i = 0; i < user_list.size(); i++){
                if(user_list.get(i).get_username() == logged_user.get_username()){
                    user_list.remove(user_list.get(i));
                    logged = false;
                    address_list.remove(logged_user.get_username());
                    return true;
                }
            }
            return false;
        }
        //funzione helper per concatenare e hashare una array di byte
        public byte[] conc_n_hash(String password, String nonce){
            byte hashed[] = new byte[256];
            try{
                MessageDigest hasher = MessageDigest.getInstance("SHA-256");
                ByteArrayOutputStream conc = new ByteArrayOutputStream();
                conc.write(password.getBytes());
                conc.write(nonce.getBytes());
                hasher.update(conc.toByteArray());
                hashed = hasher.digest(conc.toByteArray());
                return hashed;
            }
            catch(Exception e){
                System.out.println(e);
                return hashed;
            }
        }
        //crea un nuovo account
        public int register_user(File user_db_file, String username, String password){
            Pattern user_regex = Pattern.compile("\\w*");
            Matcher valid_usr;
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            ArrayList<User> users = new ArrayList<User>();
            Type type = new TypeToken<ArrayList<User>>(){}.getType();
            try{
                SecureRandom rng = new SecureRandom();
                byte nonce[] = new byte[32];
                rng.nextBytes(nonce);
                byte hashed1[] = new byte[256];
                hashed1 = conc_n_hash(password, new String(nonce, "UTF-8"));
                if(password.length() == 0){
                    out.println("Password not long enough!");
                    return 101;
                }
                else{
                    out.println("Confirmed!");
                }
                valid_usr = user_regex.matcher(username);
                if(username.length() > 0 && username.length() < 37 && valid_usr.matches()){
                    out.println("Valid Username! I just need to check the database...");
                }
                else{
                    out.println("Invalid Username: try a new one!");
                    return 102;
                }
                synchronized(this.user_db_mutex){
                    Reader read = new FileReader(user_db_file);
                    users = gson.fromJson(read, type);
                    if(users == null){
                        users = new ArrayList<User>();
                    }
                    System.out.println(users);
                    boolean in_db = users.stream().anyMatch(w -> w.get_username().equals(username)); 
                    if(!in_db){
                        out.println("Username available!");
                    }
                    else{
                        out.println("Username not available, try a new one!");
                        return 102;
                    }
                    Writer writer = new FileWriter(user_db_file);
                    User user = new User(username, new String(hashed1, "UTF-8"), new String(nonce, "UTF-8"));
                    users.add(user);
                    gson.toJson(users, writer);
                    writer.flush();
                    writer.close();
                    user.get_status();
                }
                return 100;
            }
            catch(Exception e){
                System.out.println(e);
                return 103;
            }
        }
        //funzione di login
        public int login_user(File user_db, String username, String password){
            if(logged){
                return 102;
            };
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            ArrayList<User> users = new ArrayList<User>();
            Type type = new TypeToken<ArrayList<User>>(){}.getType();
            try{
                synchronized(user_db_mutex){
                    Reader read = new FileReader(user_db);
                    users = gson.fromJson(read, type);
                    read.close();
                    Optional<User> user = users.stream().filter(x -> x.get_username().equals(username)).findFirst();
                    if(!user.isPresent()){
                        out.println("Not in database");
                        return 101;
                    }
                    user.get().get_status();
                    byte[] hashed_password = conc_n_hash(password, user.get().get_nonce());
                    if(!new String(hashed_password, "UTF-8").equals(user.get().get_password())){
                        out.println("Wrong password!");
                        return 101;
                    }
                    boolean success = add_user_list(user.get());
                    if(!success){
                        out.println("user is already logged!");
                        return 102;
                    }
                    logged_user = user.get();
                    logged = true;
                }
                return 100;
            }
            catch(Exception e){
                System.out.println(e);
                System.out.println(e.getStackTrace());
                return 103;
            }
        }
       //funzione per cambiare la password, nnon si puo' usare la stessa password 
        public int change_password(File user_db, String username, String password, String new_password){
            if(logged){
                return 104;
            }
            if(new_password == ""){
                return 101;
            }
            ArrayList<User> users = new ArrayList<User>();
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            Type type = new TypeToken<ArrayList<User>>(){}.getType();
            try{
                synchronized(user_db_mutex){
                    Reader read = new FileReader(user_db);
                    users = gson.fromJson(read, type);
                    Optional<User> user = users.stream().filter(x -> x.get_username().equals(username)).findFirst();
                    if(!user.isPresent()){
                        out.println("User not in database");
                        return 102;
                    }
                    out.println("Insert old password");
                    String hashed_password = new String(conc_n_hash(password, user.get().get_nonce())); 
                    if(!user.get().get_password().equals(hashed_password)){
                        out.println("Password is wrong");
                        return 102;
                    }
                    String new_password_old_nonce = new String(conc_n_hash(new_password, user.get().get_nonce())); 
                    if(user.get().get_password().equals(new_password_old_nonce)){
                        out.println("New password equals the other one");
                        return 103;
                    }
                    SecureRandom rng = new SecureRandom();
                    byte nonce[] = new byte[32];
                    rng.nextBytes(nonce);
                    user.get().get_status();
                    user.get().change_password(new String(conc_n_hash(new_password, new String(nonce, "UTF-8"))), new String(nonce, "UTF-8"));
                    user.get().get_status();
                    FileWriter write = new FileWriter(user_db);
                    gson.toJson(users, write);
                    write.flush();
                    write.close();
                    read.close();
                    out.println("Password Updated!");
                }
                return 100;
            }
            catch(Exception e){
                System.out.println(e);
                return 105;
            }
        }

        public int logout(User user, boolean logged){
            if(!logged){
                return 101;
            } 
            remove_user_list();
            return 100;
        }
        //funzione principale del thread 
        //loop che fa il parsing dei commandi del client 
        //toglie il login del client se e' in attesa per troppo tempo (default 1 minuto)
        public void run() {
            try{
                out = new PrintWriter(client_socket.getOutputStream(), true);
                ArrayList<Order> notify = new ArrayList<Order>();
                File user_db_file = new File("user_db.json"); 
                user_db_file.createNewFile();
                in = new BufferedReader(new InputStreamReader(client_socket.getInputStream()));
                port = Integer.parseInt(in.readLine());
                boolean logged = false;
                int return_message;
                out.println(greeting);
                while (true){
                    try{
                        String input = in.readLine();
                        client_socket.setSoTimeout(cfg.time_out_timer * 1000);
                        if(input == null){
                            remove_user_list();
                            logged = false;
                            System.out.println("connection dead, exiting!");
                            break;
                        }
                        String[] commands = input.split("\\s+");
                        switch (commands[0].toLowerCase()) {
                            case "help":
                                out.println(help);
                                break;
                            case "register":
                                if(commands.length != 3){
                                    out.println("command malformated");
                                    out.println("usage: register username password");
                                }
                                else{
                                    return_message = register_user(user_db_file, commands[1], commands[2]);
                                    out.println(return_message);
                                }
                                break;
                            case "login":
                                if(commands.length != 3){
                                    out.println("command malformated");
                                    out.println("usage: login username password");
                                }
                                else{
                                    return_message = login_user(user_db_file, commands[1], commands[2]);
                                    if(return_message == 100){
                                        logged = true;
                                    }
                                    out.println(return_message);
                                }
                                break;
                            case "updatecredentials":
                                if(commands.length != 4){
                                    out.println("command malformated");
                                    out.println("usage: updateCredentials username currentPassword newPassword");
                                }
                                else{
                                    return_message = change_password(user_db_file, commands[1], commands[2], commands[3]);
                                    out.println(return_message);
                                }
                                break;
                            case "insertlimitorder":
                                if(commands.length != 4 || !(commands[1].equals("ask") || commands[1].equals("bid"))){
                                    out.println("command malformated");
                                    out.println("usage: insertLimitOrder ask/bid size price");
                                }
                                else if(!logged){
                                    out.println("must be logged to perform this operation");
                                }
                                else{
                                    Order new_order = new Order(Integer.parseInt(commands[2]), commands[1],
                                    "limit_order", Integer.parseInt(commands[3]), System.currentTimeMillis());
                                    new_order.add_username(logged_user.get_username());
                                    out.println("order id: " + pending_orders.add_limit_order(new_order, notify));
                                    pending_orders.refresh_stop_orders(notify);
                                    notify_users(notify, cfg.udp_port);
                                    pending_orders.print_orders();
                                }
                                break;
                            case "insertstoporder":
                                if(commands.length != 4 || !(commands[1].equals("ask") || commands[1].equals("bid"))){
                                    out.println("command malformated");
                                    out.println("usage: insertStopOrder ask/bid size price");
                                }
                                else if(!logged){
                                    out.println("must be logged to perform this operation");
                                }
                                else{
                                    Order new_order = new Order(Integer.parseInt(commands[2]), commands[1],
                                    "stop_order", Integer.parseInt(commands[3]), System.currentTimeMillis());
                                    new_order.add_username(logged_user.get_username());
                                    out.println("order id: " + pending_orders.add_stop_order(new_order, notify));
                                    pending_orders.refresh_stop_orders(notify);
                                    notify_users(notify, cfg.udp_port);
                                    pending_orders.print_orders();
                                }
                                break;
                            case "insertmarketorder":
                                if(commands.length != 3 || !(commands[1].equals("ask") || commands[1].equals("bid"))){
                                    out.println("command malformated");
                                    out.println("usage: insertMarketOrder ask/bid size");
                                }
                                else if(!logged){
                                    out.println("must be logged to perform this operation");
                                }
                                else{
                                    Order new_order = new Order(Integer.parseInt(commands[2]), commands[1],
                                    "market_order", 0, System.currentTimeMillis());
                                    new_order.add_username(logged_user.get_username());
                                    out.println("order id: " + pending_orders.add_market_order(new_order, notify));
                                    pending_orders.refresh_stop_orders(notify);
                                    notify_users(notify, cfg.udp_port);
                                    pending_orders.print_orders();
                                }
                                break;
                            case "cancelorder":
                                if(commands.length != 2){
                                    out.println("command malformated");
                                    out.println("usage: cancelorder order_id");
                                }
                                else if(!logged){
                                    out.println("must be logged to perform this operation");
                                }
                                else{
                                    int ret = pending_orders.cancel_order(Integer.parseInt(commands[1]), logged_user.get_username());
                                    if(ret == 100){
                                        out.println(ret + " - Order canceled!"); 
                                    }
                                    else{
                                        out.println(ret + "- Order not found or it wasn't made by this user");
                                    }
                                }
                                break;
                            case "logout":
                                if(commands.length != 1){
                                    out.println("command malformated");
                                    out.println("usage: logout username");
                                }
                                else{
                                    return_message = logout(logged_user, logged);
                                    if(return_message == 100){
                                        logged = false; 
                                   }
                                   out.println(return_message);
                                }
                                break;
                            case "pricehistory":
                                if(commands.length != 2){
                                    out.println("command malformated"); 
                                    out.println("usage: pricehistory MMYYYY"); 
                                }
                                else{
                                    int year_month = Integer.parseInt(commands[1]);
                                    int year = year_month % 10000;
                                    int month = (year_month - year)/10000;
                                    int days_in_month = YearMonth.of(year, month).lengthOfMonth();
                                    int ret[][] = pending_orders.get_price_history(month, year); 
                                    out.println("price history for each day of month");
                                    out.println("open price/close price/maximum price/minimum price");
                                    for(int i = 0; i < days_in_month; i++){
                                        out.println("day " + (i+1) +":\t" + ret[0][i] + "/" + ret[1][i]
                                        + "/" + ret[2][i] +"/" + ret[3][i]);
                                    }
                                break;
                                }
                            case "islogged":
                                if(commands.length != 1){
                                    out.println("command malformated"); 
                                    out.println("usage: islogged"); 
                                }
                                else{
                                    if(logged){
                                        out.println("yes\nuser: " + logged_user.get_username());
                                    }
                                    else{
                                        out.println("no");
                                    }
                                }
                                break;
                            default:
                                out.println("not a known command");
                                out.println(help);
                                break;
                        }
                    }
                    catch(SocketTimeoutException e){
                        if(logout(logged_user, logged) == 100){
                            logged = false;
                            out.println("Idle for too long, logging out!");
                        }
                    }
                }
            }
            catch(Exception e){}
        }
    }

