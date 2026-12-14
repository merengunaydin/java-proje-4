package com.campusfood.integration;

import com.campusfood.client.net.FoodClient;
import com.campusfood.client.net.ServerErrorException;
import com.campusfood.model.FoodCategory;
import com.campusfood.model.FoodItem;
import com.campusfood.model.Reservation;
import com.campusfood.model.SharingStats;
import com.campusfood.network.EventType;
import com.campusfood.network.ServerEvent;
import com.campusfood.server.DemoDataSeeder;
import com.campusfood.server.FoodServer;
import com.campusfood.server.FoodService;
import com.campusfood.server.db.DatabaseManager;
import com.campusfood.tools.LoadSimulator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Starts a real server on a free port and talks to it over real sockets. */
class ClientServerIntegrationTest {

    @TempDir
    Path tmp;

    private DatabaseManager db;
    private FoodServer server;
    private int port;

    @BeforeEach
    void start() throws Exception {
        db = new DatabaseManager(tmp.resolve("it.db").toString());
        FoodService service = new FoodService(db, "CODE");
        DemoDataSeeder.seedIfEmpty(db, service, "CODE");
        server = new FoodServer(0, service, Duration.ofSeconds(1));
        server.start();
        port = server.getPort();
    }

    @AfterEach
    void stop() throws Exception {
        server.stop();
        db.close();
    }

    private static <T> T await(java.util.concurrent.CompletableFuture<T> f) throws Exception {
        return f.get(10, TimeUnit.SECONDS);
    }

    @Test
    void studentSeesFoodPublishedByStaffLive() throws Exception {
        try (FoodClient staff = FoodClient.connect("localhost", port);
             FoodClient student = FoodClient.connect("localhost", port)) {
            await(staff.login("mainstaff", "staff123"));
            await(student.login("student1", "student123"));

            BlockingQueue<ServerEvent> events = new LinkedBlockingQueue<>();
            student.addEventListener(events::add);

            int before = await(student.listAvailableFood()).size();
            FoodItem pasta = await(staff.addFood("Pasta", "", FoodCategory.MAIN_DISH, 8,
                    LocalDateTime.now().plusHours(1)));

            ServerEvent e = events.poll(5, TimeUnit.SECONDS);
            while (e != null && e.getType() != EventType.FOOD_ADDED) {
                e = events.poll(5, TimeUnit.SECONDS);
            }
            assertNotNull(e, "student must receive a FOOD_ADDED push event");
            assertEquals("Pasta", ((FoodItem) e.getData()).getName());
            assertEquals(before + 1, await(student.listAvailableFood()).size());

            Reservation r = await(student.reserve(pasta.getId(), 2));
            assertEquals(2, r.getQuantity());
            List<Reservation> forStaff = await(staff.cafeteriaReservations());
            assertTrue(forStaff.stream().anyMatch(x -> x.getId() == r.getId()));

            SharingStats stats = await(student.getStats());
            assertEquals(2, stats.getTotalPortionsShared());
        }
    }

    @Test
    void errorsComeBackAsMessages() throws Exception {
        try (FoodClient student = FoodClient.connect("localhost", port)) {
            ExecutionException notLoggedIn = assertThrows(ExecutionException.class,
                    () -> await(student.listAvailableFood()));
            assertInstanceOf(ServerErrorException.class, notLoggedIn.getCause());

            ExecutionException badLogin = assertThrows(ExecutionException.class,
                    () -> await(student.login("student1", "wrong")));
            assertEquals("Invalid username or password", badLogin.getCause().getMessage());

            await(student.login("student1", "student123"));
            ExecutionException denied = assertThrows(ExecutionException.class,
                    () -> await(student.addFood("X", "", FoodCategory.OTHER, 1, LocalDateTime.now().plusHours(1))));
            assertEquals("Only cafeteria staff can do this", denied.getCause().getMessage());
        }
    }

    @Test
    void manyClientsReserveSimultaneouslyOverTheNetwork() throws Exception {
        LoadSimulator.Result r = LoadSimulator.run("localhost", port, 40, 15, "mainstaff", "staff123");
        assertEquals(15, r.succeeded());
        assertEquals(25, r.rejected());
        assertEquals(0, r.portionsLeft());
        assertTrue(r.consistent());
    }

    /** The server must refuse to deserialize classes that are not part of the protocol. */
    @Test
    void serverRejectsForeignClasses() throws Exception {
        try (java.net.Socket raw = new java.net.Socket("localhost", port)) {
            raw.setSoTimeout(5000);
            java.io.ObjectOutputStream out = new java.io.ObjectOutputStream(raw.getOutputStream());
            out.flush();
            java.io.ObjectInputStream in = new java.io.ObjectInputStream(raw.getInputStream());
            // The server rejects the class as soon as it has read the class descriptor and
            // closes the socket, so the rest of our write may fail as well as the read.
            assertThrows(java.io.IOException.class, () -> {
                out.writeObject(new java.net.InetSocketAddress("localhost", 1)); // not whitelisted
                out.flush();
                in.readObject();
            }, "server must close the connection");
        }
    }

    @Test
    void clientNoticesServerShutdown() throws Exception {
        FoodClient client = FoodClient.connect("localhost", port);
        await(client.login("student1", "student123"));
        java.util.concurrent.CountDownLatch lost = new java.util.concurrent.CountDownLatch(1);
        client.addDisconnectListener(lost::countDown);
        server.stop();
        assertTrue(lost.await(5, TimeUnit.SECONDS));
        assertFalse(client.isConnected());
    }
}
