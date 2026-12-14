package com.campusfood.server;

import com.campusfood.exception.AccessDeniedException;
import com.campusfood.exception.AuthenticationException;
import com.campusfood.exception.CampusFoodException;
import com.campusfood.exception.InsufficientQuantityException;
import com.campusfood.exception.ReservationException;
import com.campusfood.exception.ValidationException;
import com.campusfood.model.FoodCategory;
import com.campusfood.model.FoodItem;
import com.campusfood.model.FoodStatus;
import com.campusfood.model.Reservation;
import com.campusfood.model.ReservationStatus;
import com.campusfood.model.Role;
import com.campusfood.model.SharingStats;
import com.campusfood.model.User;
import com.campusfood.network.EventType;
import com.campusfood.network.ServerEvent;
import com.campusfood.server.db.DatabaseManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FoodServiceTest {

    private static final String CODE = "TEST-CODE";

    @TempDir
    Path tmp;

    private DatabaseManager db;
    private FoodService service;
    private User staff;
    private User student;

    @BeforeEach
    void setUp() throws Exception {
        db = new DatabaseManager(tmp.resolve("test.db").toString());
        service = new FoodService(db, CODE);
        staff = service.register("staff", "secret1", "Staff One", Role.STAFF, null, "Main", CODE);
        student = service.register("stud", "secret1", "Student One", Role.STUDENT, "22010001", null, null);
    }

    @AfterEach
    void tearDown() throws Exception {
        db.close();
    }

    private FoodItem addSoup(int qty) throws CampusFoodException {
        return service.addFood(staff, "Soup", "hot", FoodCategory.SOUP, qty, LocalDateTime.now().plusHours(2));
    }

    @Test
    void loginWorksAndWrongPasswordFails() throws Exception {
        User u = service.login("stud", "secret1");
        assertEquals("Student One", u.getFullName());
        assertThrows(AuthenticationException.class, () -> service.login("stud", "wrong!!"));
        assertThrows(AuthenticationException.class, () -> service.login("nobody", "secret1"));
    }

    @Test
    void duplicateUsernameRejected() {
        assertThrows(ValidationException.class, () -> service.register("STUD", "secret1", "Other", Role.STUDENT,
                "22010009", null, null));
    }

    @Test
    void duplicateStudentNumberRejected() {
        assertThrows(ValidationException.class, () -> service.register("other", "secret1", "Other", Role.STUDENT,
                "22010001", null, null));
    }

    @Test
    void staffRegistrationNeedsCode() {
        assertThrows(AccessDeniedException.class, () -> service.register("fake", "secret1", "Fake", Role.STAFF,
                null, "Main", "guess"));
    }

    @Test
    void addFoodValidation() {
        assertThrows(ValidationException.class, () -> service.addFood(staff, "", "", FoodCategory.SOUP, 5,
                LocalDateTime.now().plusHours(1)));
        assertThrows(ValidationException.class, () -> service.addFood(staff, "Soup", "", FoodCategory.SOUP, 0,
                LocalDateTime.now().plusHours(1)));
        assertThrows(ValidationException.class, () -> service.addFood(staff, "Soup", "", FoodCategory.SOUP, 5,
                LocalDateTime.now().minusHours(1)));
        assertThrows(ValidationException.class, () -> service.addFood(staff, "Soup", "", FoodCategory.SOUP, 5,
                LocalDateTime.now().plusDays(10)));
    }

    @Test
    void rolesAreEnforced() throws Exception {
        FoodItem soup = addSoup(5);
        assertThrows(AccessDeniedException.class, () -> service.addFood(student, "X", "", FoodCategory.SOUP, 1,
                LocalDateTime.now().plusHours(1)));
        assertThrows(AccessDeniedException.class, () -> service.reserve(staff, soup.getId(), 1));
        assertThrows(AuthenticationException.class, () -> service.reserve(null, soup.getId(), 1));
    }

    @Test
    void reserveAndCancelUpdateQuantitiesAndStats() throws Exception {
        FoodItem soup = addSoup(10);
        Reservation r = service.reserve(student, soup.getId(), 3);
        assertEquals(6, r.getPickupCode().length());
        assertEquals(7, service.listAvailableFood().get(0).getAvailableQuantity());

        SharingStats stats = service.getStatistics();
        assertEquals(3, stats.getTotalPortionsShared());
        assertEquals(0.9, stats.getFoodSavedKg(), 1e-9);  // 3 x 0.30 kg soup

        service.cancelReservation(student, r.getId());
        assertEquals(10, service.listAvailableFood().get(0).getAvailableQuantity());
        assertEquals(0, service.getStatistics().getTotalPortionsShared());
        assertThrows(ReservationException.class, () -> service.cancelReservation(student, r.getId()));
    }

    @Test
    void perStudentLimitIsEnforced() throws Exception {
        FoodItem soup = addSoup(50);
        service.reserve(student, soup.getId(), 4);
        assertThrows(ReservationException.class, () -> service.reserve(student, soup.getId(), 2));
        assertThrows(ValidationException.class, () -> service.reserve(student, soup.getId(), 6));
    }

    @Test
    void cannotReserveMoreThanLeft() throws Exception {
        FoodItem soup = addSoup(2);
        assertThrows(InsufficientQuantityException.class, () -> service.reserve(student, soup.getId(), 3));
    }

    @Test
    void markCollectedCountsAsCollected() throws Exception {
        FoodItem soup = addSoup(5);
        Reservation r = service.reserve(student, soup.getId(), 2);
        Reservation done = service.markCollected(staff, r.getId());
        assertEquals(ReservationStatus.COLLECTED, done.getStatus());
        assertEquals(2, service.getStatistics().getPortionsCollected());
        assertThrows(ReservationException.class, () -> service.cancelReservation(student, r.getId()));
    }

    @Test
    void dataSurvivesRestart() throws Exception {
        FoodItem soup = addSoup(8);
        service.reserve(student, soup.getId(), 2);
        db.close();

        db = new DatabaseManager(tmp.resolve("test.db").toString());
        FoodService reopened = new FoodService(db, CODE);
        assertEquals(6, reopened.listAvailableFood().get(0).getAvailableQuantity());
        assertEquals(1, reopened.listStudentReservations(reopened.login("stud", "secret1")).size());
    }

    @Test
    void eventsAreFired() throws Exception {
        List<ServerEvent> events = new CopyOnWriteArrayList<>();
        service.addListener(events::add);
        FoodItem soup = addSoup(5);
        service.reserve(student, soup.getId(), 1);
        assertTrue(events.stream().anyMatch(e -> e.getType() == EventType.FOOD_ADDED));
        assertTrue(events.stream().anyMatch(e -> e.getType() == EventType.FOOD_UPDATED));
        assertTrue(events.stream().anyMatch(e -> e.getType() == EventType.STATS_UPDATED));
    }

    @Test
    void expirationCheckMarksItemsExpired() throws Exception {
        FoodItem soup = addSoup(5);
        int expired = service.checkExpirations(LocalDateTime.now().plusHours(3));
        assertEquals(1, expired);
        assertTrue(service.listAvailableFood().isEmpty());
        assertEquals(FoodStatus.EXPIRED, service.listCafeteriaFood(staff).get(0).getStatus());
        assertEquals(5, service.getStatistics().getExpiredPortions());
        assertEquals(soup.getId(), service.listCafeteriaFood(staff).get(0).getId());
    }

    /**
     * 60 students try to get 1 portion each of an item with 25 portions, all at the
     * same moment. Exactly 25 must succeed, and memory and database must agree.
     */
    @Test
    void concurrentReservationsNeverOversell() throws Exception {
        int portions = 25;
        int students = 60;
        FoodItem soup = addSoup(portions);
        List<User> users = new ArrayList<>();
        for (int i = 0; i < students; i++) {
            users.add(service.register("stud" + i, "secret1", "Student " + i, Role.STUDENT,
                    String.format("30%06d", i), null, null));
        }

        ExecutorService pool = Executors.newFixedThreadPool(students);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger soldOut = new AtomicInteger();
        for (User u : users) {
            pool.execute(() -> {
                try {
                    go.await();
                    service.reserve(u, soup.getId(), 1);
                    ok.incrementAndGet();
                } catch (InsufficientQuantityException e) {
                    soldOut.incrementAndGet();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }
        go.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));

        assertEquals(portions, ok.get());
        assertEquals(students - portions, soldOut.get());
        FoodItem after = service.listCafeteriaFood(staff).get(0);
        assertEquals(0, after.getAvailableQuantity());
        assertEquals(FoodStatus.SOLD_OUT, after.getStatus());
        assertEquals(portions, service.getStatistics().getTotalPortionsShared());
    }
}
