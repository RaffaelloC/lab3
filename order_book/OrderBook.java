package order_book;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.net.*;
import java.io.*;
import user_utils.*;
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
import java.util.TreeSet;
import java.util.Iterator;
import java.util.concurrent.*;
import java.util.concurrent.ExecutorService;
import java.lang.reflect.Type;

    public class OrderBook{
        private TreeSet<Order> bid_orders = new TreeSet<Order>(new Comparator<Order>(){
                public int compare(Order o1, Order o2){
                    if(o1.get_price() != o2.get_price()){
                        return Integer.compare(o2.get_price(), o1.get_price());
                    }
                    else{
                        return Long.compare(o1.get_time(), o2.get_time());
                    }
                }
            });

        private TreeSet<Order> ask_orders = new TreeSet<Order>(new Comparator<Order>(){
                public int compare(Order o1, Order o2){
                    if(o1.get_price() != o2.get_price()){
                        return Integer.compare(o1.get_price(), o2.get_price());
                    }
                    else{
                        return Long.compare(o1.get_time(), o2.get_time());
                    }
                }
            });

        public Integer last_order_id;
        private Object order_mutex = new Object();
        private TreeSet<Order> stop_bid_orders = new TreeSet<Order>(new Comparator<Order>(){
                public int compare(Order o1, Order o2){
                    if(o1.get_price() != o2.get_price()){
                        return Integer.compare(o2.get_price(), o1.get_price());
                    }
                    else{
                        return Long.compare(o1.get_time(), o2.get_time());
                    }
                }
            });

        private TreeSet<Order> stop_ask_orders = new TreeSet<Order>(new Comparator<Order>(){
                public int compare(Order o1, Order o2){
                    if(o1.get_price() != o2.get_price()){
                        return Integer.compare(o1.get_price(), o2.get_price());
                    }
                    else{
                        return Long.compare(o1.get_time(), o2.get_time());
                    }
                }
            });
        private ArrayList<Order> order_history = new ArrayList<Order>();

       //funzione per calcolare lo storico delle ordini 
        //non c'e' necessita' di esser logato per vederlo
        //prende il mese e l'anno dello storico e ritorna un'array di array 
        //che contiene il prezzo di apertura, chiusura, massimo e minimo di ogni anno 
        //ha una lunghezza fissa di 31 giorni, come su java le array vengono inizializzate a 0
        //non c'e' problema con memoria allocata ma non usata
        public int[][] get_price_history(int month, int year){
            int[][] ret = new int[4][31];
            ArrayList<Order> orders_of_month = new ArrayList<Order>();
            for(int i = 0; i < order_history.size(); i++){
                Instant instant = Instant.ofEpochSecond(order_history.get(i).get_time());
                LocalDateTime ldt = LocalDateTime.ofInstant(instant, ZoneId.of("UTC"));
                System.out.println(ldt);
                System.out.println(order_history.get(i).get_time());
                if(ldt.getYear() == year && ldt.getMonthValue() == month){
                    orders_of_month.add(order_history.get(i));
                }
            }
            orders_of_month.sort(new Comparator<Order>(){
                public int compare(Order o1, Order o2){
                    return Long.compare(o1.get_time(), o2.get_time());
                }
            });
            for(int i = 0; i < orders_of_month.size(); i++){
                Instant instant = Instant.ofEpochSecond(orders_of_month.get(i).get_time());
                LocalDateTime ldt = LocalDateTime.ofInstant(instant, ZoneId.of("UTC"));
                int day = ldt.getDayOfMonth() - 1;
                if(ret[0][day] == 0){
                    ret[0][day] = orders_of_month.get(i).get_price();
                    ret[1][day] = orders_of_month.get(i).get_price();
                    ret[2][day] = orders_of_month.get(i).get_price();
                    ret[3][day] = orders_of_month.get(i).get_price();
                    if(i != 0){
                        Instant inst = Instant.ofEpochSecond(orders_of_month.get(i-1).get_time());
                        LocalDateTime ldt2 = LocalDateTime.ofInstant(inst, ZoneId.of("UTC"));
                        ret[1][ldt2.getDayOfMonth() - 1] = orders_of_month.get(i-1).get_price();
                    }
                }
                else if(i+1 == orders_of_month.size()){
                    Instant inst = Instant.ofEpochMilli(orders_of_month.get(i).get_time());
                    LocalDateTime ldt2 = LocalDateTime.ofInstant(inst, ZoneId.of("UTC"));
                    ret[1][ldt2.getDayOfMonth() - 1] = orders_of_month.get(i).get_price();
                }
                ret[2][day] = orders_of_month.get(i).get_price() > ret[2][day] ? orders_of_month.get(i).get_price() : ret[2][day];
                ret[3][day] = orders_of_month.get(i).get_price() < ret[3][day] ? orders_of_month.get(i).get_price() : ret[3][day];
            }
            
            return ret;
        }
        //aggiorna la base di dati, qui vengono aggiornate tutti i tipi di ordini in attesa e lo storico 
        //i file esistono sempre perche' vengono inizializzati con l'esecuzione del programma
        public void update_database(){
            try{
                FileWriter write = new FileWriter(new File("ask_orders.json"));
                Gson gson = new GsonBuilder().setPrettyPrinting().create();
                gson.toJson(ask_orders, write);
                write.flush();
                write.close();
                write = new FileWriter(new File("bid_orders.json"));
                gson.toJson(bid_orders, write);
                write.flush();
                write.close();
                write = new FileWriter(new File("stop_bid_orders.json"));
                gson.toJson(stop_bid_orders, write);
                write.flush();
                write.close();
                write = new FileWriter(new File("stop_ask_orders.json"));
                gson.toJson(stop_ask_orders, write);
                write.flush();
                write.close();
                write = new FileWriter(new File("order_history.json"));
                gson.toJson(order_history, write);
                write.flush();
                write.close();
                }
            catch(Exception e){
                System.out.println(e);
            }
        }
        
        //wrapper con la mutex per evitare race conditions 
        //l'utilizzo della funzione pura e' solo nella chiusura del programma, cosi' quando il programma viene chiuso
        //tutte le ordine in attesa sono salvate nella chiusura 
        //il wrapper e' solo utilizzato nel thread periodico che puo' essere configurato tramite il file di configurazione, il default sono 2 minuti
        public void update_periodically(){
            synchronized(order_mutex){
                update_database();
            }
        }

        public synchronized int get_id(){
            return ++last_order_id;
        }
        
        //inizializzazione dell'oggetto
        //se e' la prima volta che viene eseguita l'applicazione, crea i file JSON che vengono utilizzati come database
        public OrderBook(int last_order_id){
            Gson gson = new GsonBuilder().setPrettyPrinting().create(); 
            try {
                Reader read = new FileReader("ask_orders.json");
                Type type = new TypeToken<ArrayList<Order>>(){}.getType();
                ArrayList<Order> ask_orders_db = gson.fromJson(read, type);
                for(int i = 0; i < ask_orders_db.size(); i++){
                    System.out.println(ask_orders_db.get(i));
                    this.ask_orders.add(ask_orders_db.get(i)); 
                }
                read.close();
            } 
            catch (Exception e){
                System.out.println("ask_orders database not found, starting a new one"); 
            }
            try {
                Reader read = new FileReader("bid_orders.json");
                Type type = new TypeToken<ArrayList<Order>>(){}.getType();
                ArrayList<Order> bid_orders_db = gson.fromJson(read, type);
                for(int i = 0; i < bid_orders_db.size(); i++){
                    this.bid_orders.add(bid_orders_db.get(i)); 
                }
                read.close();
            } 
            catch (Exception e){
                System.out.println("bid_orders database not found, starting a new one or couldnt close"); 
            }
            try {
                Reader read = new FileReader("stop_ask_orders.json");
                Type type = new TypeToken<ArrayList<Order>>(){}.getType();
                ArrayList<Order> stop_ask_orders_db = gson.fromJson(read, type);
                for(int i = 0; i < stop_ask_orders_db.size(); i++){
                    this.stop_ask_orders.add(stop_ask_orders_db.get(i)); 
                }
                read.close();
            } 
            catch (Exception e){
                System.out.println("stop_ask_orders database not found, starting a new one"); 
            }
            try {
                Reader read = new FileReader("stop_bid_orders.json");
                Type type = new TypeToken<ArrayList<Order>>(){}.getType();
                ArrayList<Order> stop_bid_orders_db = gson.fromJson(read, type);
                for(int i = 0; i < stop_bid_orders_db.size(); i++){
                    this.stop_bid_orders.add(stop_bid_orders_db.get(i)); 
                }
                read.close();
            } 
            catch (Exception e){
                System.out.println("stop_bid_orders database not found, starting a new one"); 
            }
            this.last_order_id = last_order_id;
            try {
                Reader read = new FileReader("order_history.json");
                Type type = new TypeToken<ArrayList<Order>>(){}.getType();
                ArrayList<Order> order_history_db = gson.fromJson(read, type);
                for(int i = 0; i < order_history_db.size(); i++){
                    this.order_history.add(order_history_db.get(i)); 
                    System.out.println(this.order_history.get(i));
                }
                read.close();
            } 
            catch (Exception e){
                System.out.println("order_history database not found, starting a new one"); 
            }
            this.last_order_id = last_order_id;
        }
        //funzione per cancelare l'ordine gia' effettuato, ritorna 100 se viene conclusa bene, 101 se l'id non e' trovato
        //solo l'utente che effettua l'operazione puo' cancelare l'ordine
        public int cancel_order(int id, String username){
            Iterator<Order> it = ask_orders.iterator();
            while(it.hasNext()){
                Order tmp = it.next();
                System.out.println(tmp);
                if(tmp.get_id() == id && tmp.get_username().equals(username)){
                    it.remove();
                    return 100;
                }
                else if(tmp.get_id() == id && !tmp.get_username().equals(username)){
                    return 101;
                }
            }
            it = bid_orders.iterator();
            while(it.hasNext()){
                Order tmp = it.next();
                if(tmp.get_id() == id && tmp.get_username().equals(username)){
                    it.remove();
                    return 100;
                }
                else if(tmp.get_id() == id && !tmp.get_username().equals(username)){
                    return 101;
                }
            }
            it = stop_ask_orders.iterator();
            while(it.hasNext()){
                Order tmp = it.next();
                if(tmp.get_id() == id && tmp.get_username().equals(username)){
                    it.remove();
                    return 100;
                }
                else if(tmp.get_id() == id && !tmp.get_username().equals(username)){
                    return 101;
                }
            }
            it = stop_bid_orders.iterator();
            while(it.hasNext()){
                Order tmp = it.next();
                if(tmp.get_id() == id && tmp.get_username().equals(username)){
                    it.remove();
                    return 100;
                }
                else if(tmp.get_id() == id && !tmp.get_username().equals(username)){
                    return 101;
                }
            }
            return 101;
        }
        //funzione per aggiungere l'ordine agli ordini attesi, e' uttilizzata da ogni tipo di ordine (market, limit, stop)
        //confronta il size per creare delle nuove ordine di misure minore se l'ordine aggiunta non e' della stessa lunghezza 
        //nel caso minore viene aggiunta una nuova ordine nella database con il resto dell'ordine che non fu venduta/comprata 
        //nel caso uguale o maggiore, l'ordine comprata/venduta viene rimossa dall'array di ordine attese e si ritorna la misura

        private int add_order(Order order, int size, TreeSet<Order> order_tree, ArrayList<Order> notify){
            Order new_order = new Order(size, order.get_type(), order.get_order_type(),
                    order_tree.getFirst().get_price(), order.get_time());
            new_order.add_username(order.get_username());
            new_order.add_id(order.get_id());
            if(size < order_tree.first().get_size()){
                Order removing_order = order_tree.pollFirst();
                Order updated_order = new Order(removing_order.get_size() - size, removing_order.get_type(), removing_order.get_order_type(), removing_order.get_price(), removing_order.get_time());
                updated_order.add_username(removing_order.get_username());
                updated_order.add_id(removing_order.get_id());
                notify.add(new_order);
                notify.add(removing_order);
                order_history.add(new_order);
                order_history.add(removing_order);
                order_tree.add(updated_order);
                size = size - removing_order.get_size();
                return size;
            }
            else{
                Order tmp = order_tree.pollFirst();
                size = size - tmp.get_size();
                notify.add(new_order);
                notify.add(tmp);
                order_history.add(new_order);
                order_history.add(tmp);
                return size;
            }
        }
        //aggiunge una market order, itera agigungendo ordine finche size e' minore o uguale a 0
        //utilizza arraay diversi dipendendo se e' un'ordine di compra o vendita

        public int add_market_order(Order order, ArrayList<Order> notify){
            int size = order.get_size();
            order.add_id(get_id());
            System.out.println(size);
            synchronized(order_mutex){
                if(order.get_type().equals("ask")){
                    while(size > 0 && !bid_orders.isEmpty()){
                        size = add_order(order, size, bid_orders, notify);
                    }
                }
                else{
                    while(size > 0 && !ask_orders.isEmpty()){
                        size = add_order(order, size, ask_orders, notify);
                    }
                }
                if(size > 0){
                    return -1;
                }
            }
            return order.get_id();
        }
        
        //aggiunge un'ordine limit nella tree, compra nel caso di match, altrimenti solo aggiunge alla lista di ordine in attesa

        public int add_limit_order(Order order, ArrayList<Order> notify){
            int size = order.get_size();
            order.add_id(get_id());
            synchronized(order_mutex){
                if(order.get_type().equals("ask")){
                    while(!bid_orders.isEmpty() && (size > 0 && order.get_price() <= bid_orders.getFirst().get_price())){
                        size = add_order(order, size, bid_orders, notify);
                    }
                    if(size > 0){
                        Order adding_order = new Order(size, order.get_type(),
                            order.get_order_type(), order.get_price(), order.get_time());
                        adding_order.add_username(order.get_username());
                        adding_order.add_id(order.get_id());
                        ask_orders.add(adding_order);
                    }
                    return order.get_id();
                }
                else{
                    while(!ask_orders.isEmpty() && (size > 0 && order.get_price() >= ask_orders.getFirst().get_price())){
                        size = add_order(order, size, ask_orders, notify);
                        System.out.println(size); 
                    }
                    if(size > 0){
                        
                        Order adding_order = new Order(size, order.get_type(),
                            order.get_order_type(), order.get_price(), order.get_time());
                        adding_order.add_username(order.get_username());
                        adding_order.add_id(order.get_id());
                        bid_orders.add(adding_order);
                    }
                    return order.get_id();
                }
            }
        }
        //checka se una stop order diventa una market order, viene eseguita dopo ogni nnuovo ordine
        public void refresh_stop_orders(ArrayList<Order> notify){
            synchronized(order_mutex){
                while(!stop_ask_orders.isEmpty() && !bid_orders.isEmpty() &&
                    stop_ask_orders.getFirst().get_price() >= bid_orders.getFirst().get_price()){
                    int size = stop_ask_orders.getFirst().get_size();
                    add_order(stop_ask_orders.pollFirst(), size, bid_orders, notify);
                }
                while(!stop_bid_orders.isEmpty() && !ask_orders.isEmpty() && 
                stop_bid_orders.getFirst().get_price() <= ask_orders.getFirst().get_price()){
                    int size = stop_bid_orders.getFirst().get_price();
                    add_order(stop_bid_orders.pollFirst(), size, ask_orders, notify);
                }
            }   
        }
        //aggiunge stop order nei suoi rispettivi alberi dipendendo dal tipo
        public int add_stop_order(Order order, ArrayList<Order> notify){
            synchronized(order_mutex){
                if(order.get_type().equals("ask")){
                    stop_ask_orders.add(order);
                } 
                else{
                    stop_bid_orders.add(order);
                }
                order.add_id(get_id());
            }
            return order.get_id();
        }
        //stampa le ordini in attesa, usato piu per debugging
        public void print_orders(){
            System.out.println("**********************************");
            System.out.println("bid orders:");
            Iterator<Order> it = bid_orders.iterator();
            while(it.hasNext()){
                System.out.println(it.next());
            }
            System.out.println("ask orders size: " + ask_orders.size());
            System.out.println("ask orders:");
            Iterator<Order> it2 = ask_orders.iterator();
            while(it2.hasNext()){
                System.out.println(it2.next());
            }
            System.out.println("**********************************");
        }
        
    }

