package com.campusfood.integration;

import com.campusfood.client.net.FoodClient;
import com.campusfood.model.CafeteriaStaff;
import com.campusfood.model.FoodCategory;
import com.campusfood.model.FoodItem;
import com.campusfood.model.FoodStatus;
import com.campusfood.model.Reservation;
import com.campusfood.model.ReservationStatus;
import com.campusfood.model.Role;
import com.campusfood.model.SharingStats;
import com.campusfood.model.User;
import com.campusfood.network.EventType;
import com.campusfood.network.Request;
import com.campusfood.network.RequestType;
import com.campusfood.network.ServerEvent;
import com.campusfood.server.DemoDataSeeder;
import com.campusfood.server.FoodServer;
import com.campusfood.server.FoodService;
import com.campusfood.server.db.DatabaseManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ObjectOutputStream;
import java.net.Socket;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Black-box scenarios against a real server over real sockets, through {@link FoodClient}:
 * access control, input validation, reservation rules, expiration, concurrency,
 * connection handling, statistics and protection against oversized messages.
 */
class ExtraScenarioTest {

    @TempDir
    Path tmp;

    DatabaseManager db;
    FoodService service;
    FoodServer server;
    int port;
    final List<FoodClient> open = new ArrayList<>();

    @BeforeEach
    void start() throws Exception {
        db = new DatabaseManager(tmp.resolve("x.db").toString());
        service = new FoodService(db, "CODE");
        DemoDataSeeder.seedIfEmpty(db, service, "CODE");
        server = new FoodServer(0, service, Duration.ofHours(1));
        server.start();
        port = server.getPort();
    }

    @AfterEach
    void stop() throws Exception {
        open.forEach(FoodClient::close);
        server.stop();
        db.close();
    }

    // ------------------------------------------------------------ helpers

    FoodClient connect() throws Exception {
        FoodClient c = FoodClient.connect("localhost", port);
        open.add(c);
        return c;
    }

    FoodClient login(String u, String p) throws Exception {
        FoodClient c = connect();
        ok(c.login(u, p));
        return c;
    }

    static <T> T ok(CompletableFuture<T> f) throws Exception {
        return f.get(10, TimeUnit.SECONDS);
    }

    /** Asserts that the call fails and returns the server's message. */
    static String err(CompletableFuture<?> f) {
        ExecutionException e = assertThrows(ExecutionException.class, () -> f.get(10, TimeUnit.SECONDS));
        return FoodClient.errorMessage(e);
    }

    static FoodItem byName(List<FoodItem> list, String name) {
        return list.stream().filter(f -> f.getName().equals(name)).findFirst().orElseThrow();
    }

    LocalDateTime inHours(int h) {
        return LocalDateTime.now().plusHours(h);
    }

    // ------------------------------------------------------------ access control

    @Test
    void requestsWithoutLoginAreRejected() throws Exception {
        FoodClient c = connect();
        assertEquals("Please log in first", err(c.listAvailableFood()));
        assertEquals("Please log in first", err(c.getStats()));
        assertEquals("Please log in first", err(c.reserve(1, 1)));
        assertEquals("Please log in first", err(c.myReservations()));
        assertEquals("Please log in first", err(c.addFood("X", "", FoodCategory.OTHER, 1, inHours(1))));
        assertEquals("Please log in first", err(c.removeFood(1)));
        assertEquals("Please log in first", err(c.markCollected(1)));
        // after logout the session is gone as well
        ok(c.login("student1", "student123"));
        ok(c.listAvailableFood());
        ok(c.logout());
        assertEquals("Please log in first", err(c.listAvailableFood()));
    }

    @Test
    void wrongPasswordAndUnknownUserGiveTheSameMessage() throws Exception {
        FoodClient c = connect();
        assertEquals("Invalid username or password", err(c.login("student1", "wrong!!")));
        assertEquals("Invalid username or password", err(c.login("nobody", "student123")));
        assertEquals("Invalid username or password", err(c.login("student1", "")));
        assertEquals("Invalid username or password", err(c.login(null, null)));
        // the connection still works after failed logins
        assertNotNull(ok(c.login("student1", "student123")));
    }

    @Test
    void studentCannotUseStaffFunctionsAndViceVersa() throws Exception {
        FoodClient s = login("student1", "student123");
        assertEquals("Only cafeteria staff can do this", err(s.addFood("X", "", FoodCategory.OTHER, 1, inHours(1))));
        assertEquals("Only cafeteria staff can do this", err(s.updateQuantity(1, 3)));
        assertEquals("Only cafeteria staff can do this", err(s.removeFood(1)));
        assertEquals("Only cafeteria staff can do this", err(s.myFoodItems()));
        assertEquals("Only cafeteria staff can do this", err(s.cafeteriaReservations()));
        assertEquals("Only cafeteria staff can do this", err(s.markCollected(1)));

        FoodClient st = login("mainstaff", "staff123");
        assertEquals("Only students can reserve food", err(st.reserve(1, 1)));
        assertEquals("Only students can reserve food", err(st.myReservations()));
    }

    @Test
    void staffCannotTouchAnotherCafeteriasFoodOrReservations() throws Exception {
        FoodClient main = login("mainstaff", "staff123");
        FoodClient eng = login("engstaff", "staff123");
        FoodClient s = login("student1", "student123");
        FoodItem soup = byName(ok(main.myFoodItems()), "Lentil Soup");
        assertEquals("This item belongs to another cafeteria", err(eng.updateQuantity(soup.getId(), 1)));
        assertEquals("This item belongs to another cafeteria", err(eng.removeFood(soup.getId())));
        assertTrue(ok(eng.myFoodItems()).stream().noneMatch(f -> f.getId() == soup.getId()));

        Reservation r = ok(s.reserve(soup.getId(), 1));
        assertEquals("This reservation belongs to another cafeteria", err(eng.markCollected(r.getId())));
        assertTrue(ok(eng.cafeteriaReservations()).stream().noneMatch(x -> x.getId() == r.getId()));
        // the item is unchanged
        assertEquals(19, byName(ok(main.myFoodItems()), "Lentil Soup").getAvailableQuantity());
    }

    // ------------------------------------------------------------ validation

    @Test
    void quantityLimitsOnAddAndUpdate() throws Exception {
        FoodClient st = login("mainstaff", "staff123");
        String msg = "Quantity must be between 1 and 500";
        assertEquals(msg, err(st.addFood("Pasta", "", FoodCategory.MAIN_DISH, 0, inHours(1))));
        assertEquals(msg, err(st.addFood("Pasta", "", FoodCategory.MAIN_DISH, -5, inHours(1))));
        assertEquals(msg, err(st.addFood("Pasta", "", FoodCategory.MAIN_DISH, 501, inHours(1))));
        assertEquals(msg, err(st.addFood("Pasta", "", FoodCategory.MAIN_DISH, Integer.MAX_VALUE, inHours(1))));
        assertEquals(1, ok(st.addFood("Pasta", "", FoodCategory.MAIN_DISH, 1, inHours(1))).getTotalQuantity());
        FoodItem big = ok(st.addFood("Big Pasta", "", FoodCategory.MAIN_DISH, 500, inHours(1)));
        assertEquals(500, big.getTotalQuantity());

        assertEquals("Quantity must be between 0 and 500", err(st.updateQuantity(big.getId(), -1)));
        assertEquals("Quantity must be between 0 and 500", err(st.updateQuantity(big.getId(), 501)));
        FoodItem zero = ok(st.updateQuantity(big.getId(), 0));
        assertEquals(FoodStatus.SOLD_OUT, zero.getStatus());
        assertEquals(1, err(st.updateQuantity(999_999, 3)).indexOf("ood item #999999 not found"));
    }

    @Test
    void otherAddFoodValidation() throws Exception {
        FoodClient st = login("mainstaff", "staff123");
        assertEquals("Food name must be 2-60 characters", err(st.addFood("X", "", FoodCategory.SOUP, 3, inHours(1))));
        assertEquals("Food name must be 2-60 characters", err(st.addFood("   ", "", FoodCategory.SOUP, 3, inHours(1))));
        assertEquals("Food name must be 2-60 characters", err(st.addFood("x".repeat(61), "", FoodCategory.SOUP, 3, inHours(1))));
        assertEquals("Description must be at most 200 characters",
                err(st.addFood("Soup", "d".repeat(201), FoodCategory.SOUP, 3, inHours(1))));
        assertEquals("Invalid request: Missing parameter 'category'", err(st.addFood("Soup", "", null, 3, inHours(1))));
        assertTrue(err(st.addFood("Soup", "", FoodCategory.SOUP, 3, null)).startsWith("Invalid request"));
    }

    @Test
    void expirationTimeLimits() throws Exception {
        FoodClient st = login("mainstaff", "staff123");
        String past = "Expiration time must be in the future";
        assertEquals(past, err(st.addFood("Soup", "", FoodCategory.SOUP, 3, LocalDateTime.now().minusMinutes(5))));
        assertEquals(past, err(st.addFood("Soup", "", FoodCategory.SOUP, 3, LocalDateTime.now().minusYears(3))));
        assertEquals(past, err(st.addFood("Soup", "", FoodCategory.SOUP, 3, LocalDateTime.now().plusSeconds(30))));
        String far = "Expiration time can be at most 72 hours from now";
        assertEquals(far, err(st.addFood("Soup", "", FoodCategory.SOUP, 3, LocalDateTime.now().plusHours(72).plusMinutes(1))));
        assertEquals(far, err(st.addFood("Soup", "", FoodCategory.SOUP, 3, LocalDateTime.now().plusDays(30))));
        assertNotNull(ok(st.addFood("Soup", "", FoodCategory.SOUP, 3, LocalDateTime.now().plusHours(71))));
        assertNotNull(ok(st.addFood("Soup2", "", FoodCategory.SOUP, 3, LocalDateTime.now().plusMinutes(2))));
    }

    // ------------------------------------------------------------ reservations

    @Test
    void fivePortionLimitPerStudentPerItem() throws Exception {
        FoodClient s = login("student1", "student123");
        FoodItem soup = byName(ok(s.listAvailableFood()), "Lentil Soup");
        assertEquals("You can reserve 1-5 portions", err(s.reserve(soup.getId(), 0)));
        assertEquals("You can reserve 1-5 portions", err(s.reserve(soup.getId(), -2)));
        assertEquals("You can reserve 1-5 portions", err(s.reserve(soup.getId(), 6)));
        Reservation r1 = ok(s.reserve(soup.getId(), 3));
        String m = err(s.reserve(soup.getId(), 3));
        assertTrue(m.startsWith("You already reserved 3 portion(s)"), m);
        ok(s.reserve(soup.getId(), 2));
        assertTrue(err(s.reserve(soup.getId(), 1)).startsWith("You already reserved 5 portion(s)"));
        // another item is not affected by the limit
        ok(s.reserve(byName(ok(s.listAvailableFood()), "Simit").getId(), 5));
        // after cancelling, the student may reserve again
        ok(s.cancelReservation(r1.getId()));
        ok(s.reserve(soup.getId(), 3));
        assertEquals(15, byName(ok(s.listAvailableFood()), "Lentil Soup").getAvailableQuantity());
    }

    @Test
    void cancelTwiceCancelForeignCancelCollected() throws Exception {
        FoodClient s1 = login("student1", "student123");
        FoodClient s2 = login("student2", "student123");
        FoodClient st = login("mainstaff", "staff123");
        FoodItem soup = byName(ok(s1.listAvailableFood()), "Lentil Soup");

        Reservation a = ok(s1.reserve(soup.getId(), 2));
        assertEquals("You can only cancel your own reservations", err(s2.cancelReservation(a.getId())));
        assertEquals(ReservationStatus.CANCELLED, ok(s1.cancelReservation(a.getId())).getStatus());
        assertEquals("Reservation is already Cancelled", err(s1.cancelReservation(a.getId())));
        assertEquals(20, byName(ok(s1.listAvailableFood()), "Lentil Soup").getAvailableQuantity(),
                "portions must come back exactly once");
        assertEquals("Reservation is already Cancelled", err(st.markCollected(a.getId())));

        Reservation b = ok(s1.reserve(soup.getId(), 1));
        assertEquals(ReservationStatus.COLLECTED, ok(st.markCollected(b.getId())).getStatus());
        assertEquals("Reservation is already Collected", err(st.markCollected(b.getId())));
        assertEquals("Reservation is already Collected", err(s1.cancelReservation(b.getId())));
        assertEquals("Reservation #424242 not found", err(s1.cancelReservation(424242)));
    }

    @Test
    void concurrentDoubleCancelReleasesOnlyOnce() throws Exception {
        FoodClient s = login("student1", "student123");
        FoodItem soup = byName(ok(s.listAvailableFood()), "Lentil Soup");
        Reservation r = ok(s.reserve(soup.getId(), 4));
        List<FoodClient> same = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            same.add(login("student1", "student123"));
        }
        List<CompletableFuture<Reservation>> fs = new ArrayList<>();
        for (FoodClient c : same) {
            fs.add(c.cancelReservation(r.getId()));
        }
        int okCount = 0;
        for (CompletableFuture<Reservation> f : fs) {
            try {
                f.get(10, TimeUnit.SECONDS);
                okCount++;
            } catch (ExecutionException ignored) {
            }
        }
        assertEquals(1, okCount);
        assertEquals(20, byName(ok(s.listAvailableFood()), "Lentil Soup").getAvailableQuantity());
    }

    @Test
    void removedFoodCannotBeReservedButOldReservationsStay() throws Exception {
        FoodClient st = login("mainstaff", "staff123");
        FoodClient s = login("student1", "student123");
        FoodItem soup = byName(ok(s.listAvailableFood()), "Lentil Soup");
        Reservation before = ok(s.reserve(soup.getId(), 2));
        ok(st.removeFood(soup.getId()));
        assertEquals("This food item is no longer offered", err(s.reserve(soup.getId(), 1)));
        assertTrue(ok(s.listAvailableFood()).stream().noneMatch(f -> f.getId() == soup.getId()));
        assertTrue(ok(st.myFoodItems()).stream().noneMatch(f -> f.getId() == soup.getId()));
        assertTrue(err(st.removeFood(soup.getId())).contains("not found"));
        // the old reservation is still valid and can be collected or cancelled
        assertEquals(ReservationStatus.ACTIVE, ok(s.myReservations()).get(0).getStatus());
        assertEquals(ReservationStatus.CANCELLED, ok(s.cancelReservation(before.getId())).getStatus());
    }

    // ------------------------------------------------------------ registration

    @Test
    void duplicateRegistrationAndStaffCode() throws Exception {
        FoodClient c = connect();
        assertEquals("Username 'student1' is already taken",
                err(c.register("student1", "secret1", "Copy Cat", Role.STUDENT, "99999999", null, null)));
        String caseVariant = err(c.register("STUDENT1", "secret1", "Copy Cat", Role.STUDENT, "99999998", null, null));
        assertTrue(caseVariant.contains("already taken"), caseVariant);
        assertEquals("This student number is already registered",
                err(c.register("newkid", "secret1", "New Kid", Role.STUDENT, "22010001", null, null)));
        assertEquals("This student number is already registered",
                err(c.register("newkid", "secret1", "New Kid", Role.STUDENT, " 22010001 ", null, null)));
        assertEquals("Invalid staff registration code",
                err(c.register("newstaff", "secret1", "New Staff", Role.STAFF, null, "Main Cafeteria", "WRONG")));
        assertEquals("Invalid staff registration code",
                err(c.register("newstaff", "secret1", "New Staff", Role.STAFF, null, "Main Cafeteria", null)));
        assertEquals("Student number must contain 6-12 digits",
                err(c.register("newkid", "secret1", "New Kid", Role.STUDENT, "12ab", null, null)));
        assertEquals("Password must be at least 6 characters",
                err(c.register("newkid", "12345", "New Kid", Role.STUDENT, "12345678", null, null)));
        assertEquals("Username must be 3-20 characters (letters, digits, _ or .)",
                err(c.register("a b", "secret1", "New Kid", Role.STUDENT, "12345678", null, null)));
        // valid ones work, and a new staff account works with the right code
        User u = ok(c.register("newkid", "secret1", "New Kid", Role.STUDENT, "12345678", null, null));
        assertTrue(u.getId() > 0);
        assertNotNull(ok(c.register("newstaff", "secret1", "New Staff", Role.STAFF, null, "Library Cafe", " CODE ")));
        // the password hash never travels to the client
        assertFalse(u.toString().contains(":"));
    }

    @Test
    void concurrentRegistrationOfTheSameUsername() throws Exception {
        List<FoodClient> cs = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            cs.add(connect());
        }
        List<CompletableFuture<User>> fs = new ArrayList<>();
        for (int i = 0; i < cs.size(); i++) {
            fs.add(cs.get(i).register("racer", "secret1", "Racer", Role.STUDENT, "5555000" + i, null, null));
        }
        int okCount = 0;
        for (CompletableFuture<User> f : fs) {
            try {
                f.get(10, TimeUnit.SECONDS);
                okCount++;
            } catch (ExecutionException ignored) {
            }
        }
        assertEquals(1, okCount);
    }

    // ------------------------------------------------------------ expiration

    @Test
    void expiredFoodDisappearsFromTheList() throws Exception {
        FoodClient st = login("mainstaff", "staff123");
        FoodClient s = login("student1", "student123");
        BlockingQueue<ServerEvent> events = new LinkedBlockingQueue<>();
        s.addEventListener(events::add);
        FoodItem item = ok(st.addFood("Short Soup", "", FoodCategory.SOUP, 7, inHours(2)));
        assertTrue(ok(s.listAvailableFood()).stream().anyMatch(f -> f.getId() == item.getId()));

        int expired = service.checkExpirations(LocalDateTime.now().plusHours(2).plusMinutes(1));
        assertTrue(expired >= 1);
        assertTrue(ok(s.listAvailableFood()).stream().noneMatch(f -> f.getId() == item.getId()));
        assertEquals(FoodStatus.EXPIRED, byName(ok(st.myFoodItems()), "Short Soup").getStatus());
        String m = err(s.reserve(item.getId(), 1));
        assertTrue(m.contains("no longer offered"), m);

        boolean gotExpiredEvent = false;
        ServerEvent e;
        while ((e = events.poll(2, TimeUnit.SECONDS)) != null) {
            if (e.getType() == EventType.FOOD_UPDATED && e.getData() instanceof FoodItem
                    && ((FoodItem) e.getData()).getId() == item.getId()
                    && ((FoodItem) e.getData()).getStatus() == FoodStatus.EXPIRED) {
                gotExpiredEvent = true;
                break;
            }
        }
        assertTrue(gotExpiredEvent, "clients must be told that the item expired");
        SharingStats stats = ok(s.getStats());
        // the demo items Vegetable Wrap (10, +90 min) and Chicken with Rice (12, +2 h) expire too
        assertEquals(7 + 10 + 12, stats.getExpiredPortions());
        assertEquals("Cannot change the quantity of an item that is Expired"
                , err(st.updateQuantity(item.getId(), 5)));
    }

    @Test
    void expiryWarningIsSentOnce() throws Exception {
        FoodClient st = login("mainstaff", "staff123");
        FoodClient s = login("student1", "student123");
        BlockingQueue<ServerEvent> events = new LinkedBlockingQueue<>();
        s.addEventListener(events::add);
        ok(st.addFood("Warn Soup", "", FoodCategory.SOUP, 4, LocalDateTime.now().plusMinutes(20)));
        service.checkExpirations(LocalDateTime.now());
        service.checkExpirations(LocalDateTime.now());
        Thread.sleep(500);
        long warnings = events.stream().filter(e -> e.getType() == EventType.NOTIFICATION
                && e.getMessage().contains("Warn Soup")).count();
        assertEquals(1, warnings);
    }

    // ------------------------------------------------------------ concurrency

    @Test
    void sameStudentManyConnectionsSameItemRespectsLimit() throws Exception {
        List<FoodClient> same = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            same.add(login("student1", "student123"));
        }
        int soupId = byName(ok(same.get(0).listAvailableFood()), "Lentil Soup").getId();
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(same.size());
        for (FoodClient c : same) {
            pool.execute(() -> {
                try {
                    go.await();
                    c.reserve(soupId, 1).get(10, TimeUnit.SECONDS);
                    succeeded.incrementAndGet();
                } catch (Exception ignored) {
                }
            });
        }
        go.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(20, TimeUnit.SECONDS));
        assertEquals(5, succeeded.get(), "a student may never hold more than 5 portions of one item");
        int held = ok(same.get(0).myReservations()).stream()
                .filter(r -> r.getStatus() == ReservationStatus.ACTIVE).mapToInt(Reservation::getQuantity).sum();
        assertEquals(5, held);
        assertEquals(15, byName(ok(same.get(0).listAvailableFood()), "Lentil Soup").getAvailableQuantity());
    }

    @Test
    void parallelReservationsOnDifferentItems() throws Exception {
        FoodClient st = login("mainstaff", "staff123");
        int items = 4;
        int portions = 10;
        int students = 30;
        List<Integer> ids = new ArrayList<>();
        for (int i = 0; i < items; i++) {
            ids.add(ok(st.addFood("Par " + i, "", FoodCategory.SALAD, portions, inHours(1))).getId());
        }
        List<FoodClient> cs = new ArrayList<>();
        for (int i = 0; i < students; i++) {
            FoodClient c = connect();
            ok(c.register("par" + i, "secret1", "Par " + i, Role.STUDENT, "77700" + (100 + i), null, null));
            ok(c.login("par" + i, "secret1"));
            cs.add(c);
        }
        Map<Integer, AtomicInteger> perItem = new ConcurrentHashMap<>();
        ids.forEach(id -> perItem.put(id, new AtomicInteger()));
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(students * items);
        for (FoodClient c : cs) {
            for (int id : ids) {
                pool.execute(() -> {
                    try {
                        go.await();
                        c.reserve(id, 1).get(15, TimeUnit.SECONDS);
                        perItem.get(id).incrementAndGet();
                    } catch (Exception ignored) {
                    }
                });
            }
        }
        go.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));
        List<FoodItem> mine = ok(st.myFoodItems());
        for (int id : ids) {
            assertEquals(portions, perItem.get(id).get(), "item " + id);
            FoodItem f = mine.stream().filter(x -> x.getId() == id).findFirst().orElseThrow();
            assertEquals(0, f.getAvailableQuantity());
            assertEquals(FoodStatus.SOLD_OUT, f.getStatus());
        }
        SharingStats stats = ok(st.getStats());
        assertEquals(items * portions, stats.getPortionsByCategory().get("Salad"));
    }

    // ------------------------------------------------------------ connection handling

    @Test
    void abruptDisconnectDoesNotHurtOthers() throws Exception {
        FoodClient other = login("student2", "student123");
        BlockingQueue<ServerEvent> events = new LinkedBlockingQueue<>();
        other.addEventListener(events::add);
        int before = server.getConnectedClientCount();

        // 1) RST in the middle of a session
        Socket raw = new Socket("localhost", port);
        ObjectOutputStream out = new ObjectOutputStream(raw.getOutputStream());
        out.writeObject(new Request(RequestType.LOGIN).with("username", "student1").with("password", "student123"));
        out.flush();
        Thread.sleep(300);
        raw.setSoLinger(true, 0);
        raw.close();

        // 2) half a message, then gone
        Socket half = new Socket("localhost", port);
        half.getOutputStream().write(new byte[]{(byte) 0xAC, (byte) 0xED, 0, 5, 0x73, 0x72, 0, 0x30});
        half.getOutputStream().flush();
        half.setSoLinger(true, 0);
        half.close();

        // 3) garbage that is not a Java stream at all
        Socket junk = new Socket("localhost", port);
        junk.getOutputStream().write("GET / HTTP/1.1\r\nHost: x\r\n\r\n".getBytes());
        junk.getOutputStream().flush();
        Thread.sleep(300);
        junk.close();

        // 4) a real client killed without logout
        FoodClient victim = login("student1", "student123");
        victim.close();

        Thread.sleep(1000);
        assertEquals(before, server.getConnectedClientCount(), "dead connections must be removed");
        assertFalse(ok(other.listAvailableFood()).isEmpty());
        FoodClient st = login("mainstaff", "staff123");
        ok(st.addFood("After Crash", "", FoodCategory.OTHER, 3, inHours(1)));
        ServerEvent e;
        boolean seen = false;
        while ((e = events.poll(3, TimeUnit.SECONDS)) != null) {
            if (e.getType() == EventType.FOOD_ADDED) {
                seen = true;
                break;
            }
        }
        assertTrue(seen, "the surviving client still gets live events");
    }

    @Test
    void clientThatNeverReadsIsDroppedWithoutBlockingOthers() throws Exception {
        Socket lazy = new Socket();
        lazy.setReceiveBufferSize(2048);
        lazy.connect(new java.net.InetSocketAddress("localhost", port));
        ObjectOutputStream out = new ObjectOutputStream(lazy.getOutputStream());
        out.writeObject(new Request(RequestType.LOGIN).with("username", "student2").with("password", "student123"));
        out.flush();
        Thread.sleep(300);
        int withLazy = server.getConnectedClientCount();

        FoodClient st = login("mainstaff", "staff123");
        FoodClient probe = login("student1", "student123");
        int soupId = byName(ok(st.myFoodItems()), "Lentil Soup").getId();
        long worstProbe = 0;
        int dropAt = -1;
        for (int i = 0; i < 4000 && dropAt < 0; i++) { // 2 events per update
            ok(st.updateQuantity(soupId, (i % 20) + 1));
            if (server.getConnectedClientCount() < withLazy + 2) {
                dropAt = i;
            }
            if (i % 250 == 0) {
                long t = System.nanoTime();
                ok(probe.listAvailableFood());
                worstProbe = Math.max(worstProbe, (System.nanoTime() - t) / 1_000_000);
            }
        }
        System.out.println("   [lazy client] dropped after update #" + dropAt + ", worst probe latency " + worstProbe + " ms");
        assertTrue(dropAt > 0, "the lazy client must be disconnected");
        assertTrue(worstProbe < 2000, "other clients must stay responsive");
        lazy.close();
    }

    // ------------------------------------------------------------ statistics

    @Test
    void statisticsMatchHandCalculation() throws Exception {
        FoodClient s1 = login("student1", "student123");
        FoodClient s2 = login("student2", "student123");
        FoodClient main = login("mainstaff", "staff123");
        List<FoodItem> list = ok(s1.listAvailableFood());
        Reservation soup = ok(s1.reserve(byName(list, "Lentil Soup").getId(), 3));     // SOUP 0.30
        ok(s1.reserve(byName(list, "Simit").getId(), 2));                                // BAKERY 0.12
        ok(s2.reserve(byName(list, "Apples").getId(), 4));                               // FRUIT 0.18
        Reservation pud = ok(s2.reserve(byName(list, "Rice Pudding").getId(), 1));       // DESSERT, cancelled
        ok(s2.cancelReservation(pud.getId()));
        ok(main.markCollected(soup.getId()));

        SharingStats st = ok(s1.getStats());
        assertEquals(9, st.getTotalPortionsShared());
        assertEquals(3, st.getTotalReservations());
        assertEquals(3, st.getPortionsCollected());
        assertEquals(3 * 0.30 + 2 * 0.12 + 4 * 0.18, st.getFoodSavedKg(), 1e-9);    // 1.86
        assertEquals(1.86 * 2.5, st.getCo2SavedKg(), 1e-9);                         // 4.65
        assertEquals(Map.of("Fruit", 4, "Soup", 3, "Bakery", 2), st.getPortionsByCategory());
        assertEquals(List.of("Fruit", "Soup", "Bakery"), new ArrayList<>(st.getPortionsByCategory().keySet()));
        assertEquals(Map.of("Main Cafeteria", 5, "Engineering Cafeteria", 4), st.getPortionsByCafeteria());
        assertEquals(6, st.getAvailableItems());
        assertEquals(6, st.getTotalItemsOffered());
        assertEquals(112 - 9, st.getAvailablePortions());
        assertEquals(0, st.getExpiredPortions());
    }

    @Test
    void statsArePushedLiveToOtherClients() throws Exception {
        FoodClient watcher = login("mainstaff", "staff123");
        BlockingQueue<ServerEvent> events = new LinkedBlockingQueue<>();
        watcher.addEventListener(events::add);
        FoodClient s = login("student1", "student123");
        ok(s.reserve(byName(ok(s.listAvailableFood()), "Simit").getId(), 2));
        ServerEvent e;
        SharingStats pushed = null;
        while ((e = events.poll(3, TimeUnit.SECONDS)) != null) {
            if (e.getType() == EventType.STATS_UPDATED) {
                pushed = (SharingStats) e.getData();
                break;
            }
        }
        assertNotNull(pushed);
        assertEquals(2, pushed.getTotalPortionsShared());
    }

    // ------------------------------------------------------------ cafeteria names

    @Test
    void staffRegisteredWithDifferentSpellingJoinsTheExistingCafeteria() throws Exception {
        FoodClient reg = connect();
        User created = ok(reg.register("mainlower", "secret1", "Lower Case", Role.STAFF, null,
                "  main   CAFETERIA ", "CODE"));
        assertEquals("Main Cafeteria", ((CafeteriaStaff) created).getCafeteriaName());
        FoodClient lower = login("mainlower", "secret1");
        FoodClient s = login("student1", "student123");

        List<FoodItem> visible = ok(lower.myFoodItems());
        assertEquals(3, visible.size());
        Reservation r = ok(s.reserve(byName(visible, "Lentil Soup").getId(), 1));
        assertTrue(ok(lower.cafeteriaReservations()).stream().anyMatch(x -> x.getId() == r.getId()),
                "staff who can manage an item must also see its reservations");
        assertEquals(ReservationStatus.COLLECTED, ok(lower.markCollected(r.getId())).getStatus());

        FoodItem own = ok(lower.addFood("Lower Pasta", "", FoodCategory.MAIN_DISH, 5, inHours(1)));
        ok(s.reserve(own.getId(), 1));
        assertEquals(Map.of("Main Cafeteria", 2), ok(s.getStats()).getPortionsByCafeteria());
    }

    /** Data written before names were normalized: different case must still count as one cafeteria. */
    @Test
    void mixedCaseCafeteriaDataIsTreatedAsOneCafeteria() throws Exception {
        CafeteriaStaff staff = (CafeteriaStaff) service.login("mainstaff", "staff123");
        User student = service.login("student1", "student123");
        FoodItem legacy = new FoodItem("Legacy Soup", "", FoodCategory.SOUP, 5, "MAIN CAFETERIA",
                staff.getId(), LocalDateTime.now(), LocalDateTime.now().plusHours(2));
        db.insertFood(legacy);
        server.stop();
        FoodService fresh = new FoodService(db, "CODE");
        Reservation a = fresh.reserve(student, legacy.getId(), 1);
        FoodItem simit = fresh.listCafeteriaFood(staff).stream().filter(f -> f.getName().equals("Simit"))
                .findFirst().orElseThrow();
        fresh.reserve(student, simit.getId(), 1);
        assertTrue(fresh.listCafeteriaReservations(staff).stream().anyMatch(r -> r.getId() == a.getId()));
        assertEquals(1, fresh.getStatistics().getPortionsByCafeteria().size());
        assertEquals(2, fresh.getStatistics().getPortionsByCafeteria().values().iterator().next());
    }

    // ------------------------------------------------------------ sold out items and expiry

    @Test
    void soldOutItemExpiresToo() throws Exception {
        CafeteriaStaff staff = (CafeteriaStaff) service.login("mainstaff", "staff123");
        FoodItem old = new FoodItem(0, "Old Soup", "", FoodCategory.SOUP, 5, 0, "Main Cafeteria",
                staff.getId(), LocalDateTime.now().minusHours(3), LocalDateTime.now().minusHours(1), FoodStatus.SOLD_OUT);
        db.insertFood(old);
        server.stop();
        FoodService fresh = new FoodService(db, "CODE");
        assertEquals(1, fresh.checkExpirations(LocalDateTime.now()));
        FoodItem after = fresh.listCafeteriaFood(staff).stream().filter(f -> f.getName().equals("Old Soup"))
                .findFirst().orElseThrow();
        assertEquals(FoodStatus.EXPIRED, after.getStatus());
        assertEquals(0, fresh.getStatistics().getExpiredPortions(), "no portion was left, so nothing was wasted");
        // the change is stored
        assertEquals(FoodStatus.EXPIRED, new FoodService(db, "CODE").listCafeteriaFood(staff).stream()
                .filter(f -> f.getName().equals("Old Soup")).findFirst().orElseThrow().getStatus());
    }

    @Test
    void quantityOfExpiredItemCannotBeChangedEvenBeforeTheBackgroundCheck() throws Exception {
        CafeteriaStaff staff = (CafeteriaStaff) service.login("mainstaff", "staff123");
        FoodItem soldOut = new FoodItem(0, "Old Soup", "", FoodCategory.SOUP, 5, 0, "Main Cafeteria",
                staff.getId(), LocalDateTime.now().minusHours(3), LocalDateTime.now().minusHours(1), FoodStatus.SOLD_OUT);
        FoodItem available = new FoodItem(0, "Old Rice", "", FoodCategory.MAIN_DISH, 5, 5, "Main Cafeteria",
                staff.getId(), LocalDateTime.now().minusHours(3), LocalDateTime.now().minusMinutes(1), FoodStatus.AVAILABLE);
        db.insertFood(soldOut);
        db.insertFood(available);
        server.stop();
        FoodService fresh = new FoodService(db, "CODE"); // no expiration check has run yet
        for (FoodItem f : List.of(soldOut, available)) {
            com.campusfood.exception.ValidationException e = assertThrows(
                    com.campusfood.exception.ValidationException.class, () -> fresh.updateQuantity(staff, f.getId(), 5));
            assertEquals("Cannot change the quantity of an item that has expired", e.getMessage());
        }
    }

    // ------------------------------------------------------------ oversized messages

    /** 30 bytes that announce a 200 MB array must not make the server reserve 200 MB. */
    @Test
    void hugeArrayIsRejectedBeforeAnyMemoryIsReserved() throws Exception {
        try (Socket raw = new Socket("localhost", port)) {
            raw.setSoTimeout(5000);
            java.io.DataOutputStream out = new java.io.DataOutputStream(raw.getOutputStream());
            raw.getInputStream().readNBytes(4); // server stream header
            out.write(new byte[]{(byte) 0xAC, (byte) 0xED, 0, 5});
            out.write(new byte[]{0x75, 0x72, 0, 2, '[', 'B'});              // TC_ARRAY, class "[B"
            out.write(new byte[]{(byte) 0xAC, (byte) 0xF3, 0x17, (byte) 0xF8, 0x06, 0x08, 0x54, (byte) 0xE0});
            out.write(new byte[]{0x02, 0, 0, 0x78, 0x70});                  // flags, no fields, end, no super
            out.writeInt(200_000_000);                                       // length; data is never sent
            out.flush();
            // the server must close the connection at once instead of waiting for 200 MB of data
            try {
                assertEquals(-1, raw.getInputStream().read());
            } catch (java.net.SocketTimeoutException e) {
                fail("server is still waiting for the array data");
            } catch (java.net.SocketException e) {
                // connection reset: also fine
            }
        }
        assertFalse(ok(login("student1", "student123").listAvailableFood()).isEmpty());
    }

    @Test
    void oversizedRequestClosesOnlyThatConnection() throws Exception {
        FoodClient other = login("student2", "student123");
        FoodClient big = connect();
        String m = err(big.register("bigone", "secret1", "x".repeat(300_000), Role.STUDENT, "12345678", null, null));
        assertTrue(m.contains("lost") || m.contains("closed") || m.contains("send"), m);
        assertFalse(big.isConnected());
        assertFalse(ok(other.listAvailableFood()).isEmpty());
    }

    /** The size limit is per request: a long session with many small requests keeps working. */
    @Test
    void longSessionIsNotCutOff() throws Exception {
        FoodClient c = login("student1", "student123");
        for (int batch = 0; batch < 20; batch++) {
            List<CompletableFuture<List<FoodItem>>> fs = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                fs.add(c.listAvailableFood());
            }
            for (CompletableFuture<List<FoodItem>> f : fs) {
                assertEquals(6, ok(f).size());
            }
        }
        assertTrue(c.isConnected());
    }

    // ------------------------------------------------------------ start-up and connection errors

    @Test
    void secondServerOnTheSamePortFailsWhenBindingWithoutTouchingTheFirst() throws Exception {
        FoodServer second = new FoodServer(port, service, Duration.ofHours(1));
        assertThrows(java.net.BindException.class, second::bind);
        assertFalse(second.isRunning());
        ok(connect().login("student1", "student123")); // the first server still works
    }

    @Test
    void refusedConnectionIsDescribedInEnglishWhateverTheSystemLanguage() throws Exception {
        int freePort;
        try (java.net.ServerSocket s = new java.net.ServerSocket(0)) {
            freePort = s.getLocalPort();
        } // closed again: nobody listens there now
        int closedPort = freePort;
        java.io.IOException e = assertThrows(java.io.IOException.class, () -> FoodClient.connect("localhost", closedPort));
        assertEquals("connection refused, is the server running?", FoodClient.connectionFailureReason(e));
        assertEquals("unknown host name",
                FoodClient.connectionFailureReason(new java.net.UnknownHostException("no.such.host")));
        assertEquals("no answer within 5 seconds", FoodClient.connectionFailureReason(
                new java.util.concurrent.ExecutionException(new java.net.SocketTimeoutException("Connect timed out"))));
    }
}
