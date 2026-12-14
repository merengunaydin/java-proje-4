package com.campusfood.tools;

import com.campusfood.CommandLineOptions;
import com.campusfood.client.net.FoodClient;
import com.campusfood.model.FoodCategory;
import com.campusfood.model.FoodItem;
import com.campusfood.model.Role;
import com.campusfood.network.NetworkConfig;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Demonstrates that simultaneous reservation requests are processed correctly.
 * <p>
 * A staff account publishes an item with P portions; then N student clients, each
 * with its own socket connection and its own thread, all press "reserve" at exactly
 * the same moment (released together by a {@link CountDownLatch}). With N &gt; P,
 * exactly P requests must succeed and the rest must be rejected: no portion is
 * handed out twice.
 * <pre>
 *   java -jar campus-food.jar simulate --clients 50 --portions 20
 * </pre>
 * The server must be running.
 */
public final class LoadSimulator {

    private LoadSimulator() {
    }

    public static void main(String[] args) throws Exception {
        String host;
        int port;
        int clients;
        int portions;
        String staffUser;
        String staffPassword;
        try {
            CommandLineOptions o = CommandLineOptions.parse(args,
                    "host", "port", "clients", "portions", "staff", "staff-password");
            host = o.get("host", NetworkConfig.DEFAULT_HOST);
            port = o.getInt("port", NetworkConfig.DEFAULT_PORT, 1, 65535);
            clients = o.getInt("clients", 30, 1, 5000);
            portions = o.getInt("portions", 10, 1, 500);
            staffUser = o.get("staff", "mainstaff");
            staffPassword = o.get("staff-password", "staff123");
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            System.err.println("Usage: java -jar campus-food.jar simulate [--clients 30] [--portions 10]"
                    + " [--host localhost] [--port 5555] [--staff mainstaff] [--staff-password staff123]");
            System.exit(2);
            return;
        }
        Result r;
        try {
            r = run(host, port, clients, portions, staffUser, staffPassword);
        } catch (java.io.IOException e) {
            System.err.println("Error: cannot reach the server at " + host + ":" + port
                    + " (" + FoodClient.connectionFailureReason(e) + ")");
            System.exit(1);
            return;
        }
        System.exit(r.consistent() ? 0 : 1);
    }

    /** Outcome of one simulation run. */
    public record Result(int clients, int portions, int succeeded, int rejected, int portionsLeft,
                         Map<String, Integer> rejectionReasons, long millis) {
        public boolean consistent() {
            return succeeded == Math.min(clients, portions) && portionsLeft == portions - succeeded;
        }
    }

    public static Result run(String host, int port, int clientCount, int portions,
                             String staffUser, String staffPassword) throws Exception {
        System.out.printf("Load test: %d clients compete for %d portions on %s:%d%n",
                clientCount, portions, host, port);

        // 1) staff publishes the test item
        FoodItem item;
        try (FoodClient staff = FoodClient.connect(host, port)) {
            staff.login(staffUser, staffPassword).get(10, TimeUnit.SECONDS);
            item = staff.addFood("Load Test Soup", "Created by the load simulator", FoodCategory.SOUP,
                    portions, LocalDateTime.now().plusHours(1)).get(10, TimeUnit.SECONDS);
        }
        System.out.println("Published item #" + item.getId() + " with " + portions + " portions");

        // 2) connect and log in all simulated students
        String runId = String.format("%05d", System.currentTimeMillis() % 100_000);
        List<FoodClient> students = new ArrayList<>();
        try {
            for (int i = 0; i < clientCount; i++) {
                FoodClient c = FoodClient.connect(host, port);
                students.add(c);
                String user = "sim" + runId + "_" + i;
                c.register(user, "sim12345", "Simulated Student " + i, Role.STUDENT,
                        String.format("9%s%04d", runId, i), null, null).get(10, TimeUnit.SECONDS);
                c.login(user, "sim12345").get(10, TimeUnit.SECONDS);
            }
            System.out.println(clientCount + " student clients connected and logged in");

            // 3) everybody reserves at the same moment
            CountDownLatch ready = new CountDownLatch(clientCount);
            CountDownLatch go = new CountDownLatch(1);
            AtomicInteger ok = new AtomicInteger();
            AtomicInteger rejected = new AtomicInteger();
            Map<String, Integer> reasons = new ConcurrentHashMap<>();
            ExecutorService pool = Executors.newFixedThreadPool(clientCount);
            for (FoodClient c : students) {
                pool.execute(() -> {
                    ready.countDown();
                    try {
                        go.await();
                        c.reserve(item.getId(), 1).get(15, TimeUnit.SECONDS);
                        ok.incrementAndGet();
                    } catch (Exception e) {
                        rejected.incrementAndGet();
                        reasons.merge(FoodClient.errorMessage(e), 1, Integer::sum);
                    }
                });
            }
            ready.await();
            long start = System.nanoTime();
            go.countDown();
            pool.shutdown();
            pool.awaitTermination(60, TimeUnit.SECONDS);
            long millis = (System.nanoTime() - start) / 1_000_000;

            // 4) check the final state on the server
            int left;
            try (FoodClient staff = FoodClient.connect(host, port)) {
                staff.login(staffUser, staffPassword).get(10, TimeUnit.SECONDS);
                left = staff.myFoodItems().get(10, TimeUnit.SECONDS).stream()
                        .filter(f -> f.getId() == item.getId())
                        .mapToInt(FoodItem::getAvailableQuantity).findFirst().orElse(-1);
            }
            Result result = new Result(clientCount, portions, ok.get(), rejected.get(), left, reasons, millis);
            System.out.printf("Finished in %d ms: %d reservations succeeded, %d rejected, %d portions left%n",
                    millis, result.succeeded(), result.rejected(), left);
            reasons.forEach((msg, n) -> System.out.println("   rejected x" + n + ": " + msg));
            System.out.println(result.consistent()
                    ? "RESULT: OK - no portion was reserved twice"
                    : "RESULT: INCONSISTENT - check the server!");
            return result;
        } finally {
            students.forEach(FoodClient::close);
        }
    }
}
