package server_main;
import java.net.*;
import java.io.*;
import java.util.TreeMap;
import java.util.regex.Pattern;
import javax.net.ssl.SSLSocket;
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
import server_run.*;
import order_book.*;
import java.util.TreeSet;
import java.util.Iterator;
import java.util.concurrent.*;
import java.util.concurrent.ExecutorService;
import java.lang.reflect.Type;
import com.google.gson.reflect.TypeToken;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;


//things to add:
//json exchange between client and server 
//market orders get canceled if their size is larger than the orderbook
//better shutdown hook (shutdown instead of shutdown now)
//use periodic function (they are in the slides) instead of sleep
//check if stoporder gets added at the function instead of after

public class ServerMain {
    public static void main(String[] args){
        try{
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            File server_config_file = new File("server_config.json");
            if(!server_config_file.isFile()){
                //crea un server config basico nel caso non si trovino configurazioni presenti
                //rispettivamente: port tcp, port udp, tempo di time out, tempo di aggiornamento, id last order
                server_config_file.createNewFile();
                ServerConfig cfg = new ServerConfig(32, 6667, 6668, 60, 120, 0);
                FileWriter wrt = new FileWriter(server_config_file);
                gson.toJson(cfg, wrt);
                wrt.flush();
                wrt.close();
            }
            FileReader rd_config = new FileReader(server_config_file);
            Type type = new TypeToken<ServerConfig>(){}.getType();
            ServerConfig cfg = gson.fromJson(rd_config, type);
            ExecutorService thread_pool = Executors.newFixedThreadPool(cfg.threadpool_size);
            ServerSocket server_socket = new ServerSocket(cfg.tcp_port);
            ArrayList<User> logged_users = new ArrayList<User>();
            Object user_mutex = new Object();
            TreeMap<String, Address> ip_list = new TreeMap<String, Address>();
            OrderBook order_list = new OrderBook(cfg.last_id);
            
            //thread per aggiornare periodicamente i file JSON utilizzati come database 
            Thread update_periodically = new Thread(){
               public void run(){
                    while(true){
                        try{
                            sleep(cfg.update_db_timer * 1000);
                            order_list.update_periodically();
                            FileWriter wrt = new FileWriter(server_config_file);
                            cfg.last_id = order_list.last_order_id;
                            gson.toJson(cfg, wrt);
                            wrt.flush();
                            wrt.close();
                        }
                        catch(Exception e){}
                    } 
                } 
            };
            update_periodically.start();
            //un shutdown hook cosi' se il server viene chiuso, prima di chiudere salva le ordine in attesa 
            //aggiorna anche l'ultimo Id che e' salvato nel file di configurazione
            Runtime.getRuntime().addShutdownHook(new Thread() {
                public void run(){
                    thread_pool.shutdownNow();
                    order_list.update_database();
                    try{
                        FileWriter wrt = new FileWriter(server_config_file);
                        cfg.last_id = order_list.last_order_id;
                        gson.toJson(cfg, wrt);
                        wrt.flush();
                        wrt.close();
                    }
                    catch(Exception e){
                        System.out.println(e);
                    }
            }
        });
            while(true){
                Socket client_socket = server_socket.accept();
                thread_pool.execute(new ClientHandler(logged_users, client_socket, user_mutex, ip_list, order_list, cfg));
            }
        }
        catch(Exception e){
            System.out.println(e);
        }
    }
}
