package com.campusfood.server;

import com.campusfood.exception.AccessDeniedException;
import com.campusfood.exception.AuthenticationException;
import com.campusfood.exception.CampusFoodException;
import com.campusfood.exception.FoodExpiredException;
import com.campusfood.exception.ReservationException;
import com.campusfood.exception.ValidationException;
import com.campusfood.model.CafeteriaStaff;
import com.campusfood.model.FoodCategory;
import com.campusfood.model.FoodItem;
import com.campusfood.model.FoodStatus;
import com.campusfood.model.Reservation;
import com.campusfood.model.ReservationStatus;
import com.campusfood.model.Role;
import com.campusfood.model.SharingStats;
import com.campusfood.model.Student;
import com.campusfood.model.User;
import com.campusfood.network.EventType;
import com.campusfood.network.ServerEvent;
import com.campusfood.server.db.DatabaseManager;

import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Business logic of the food sharing system (the "control" object on the server).
 * <p>
 * <b>Thread safety.</b> Many {@code ClientHandler} threads call this service at the
 * same time. Food items are kept in a {@link ConcurrentHashMap}; every operation that
 * changes an item runs inside {@code synchronized (item)}. That is a <i>per-item</i>
 * lock: two students reserving the same soup are serialized, but reservations for
 * different items run in parallel. Inside the lock the in-memory change and the
 * database transaction happen together; if the database write fails the in-memory
 * change is undone, so memory and database never disagree.
 * Lock order is always item lock first, database lock second (no deadlocks).
 */
public class FoodService {

    private static final Logger LOG = Logger.getLogger(FoodService.class.getName());

    public static final int MAX_PORTIONS_PER_STUDENT_PER_ITEM = FoodItem.MAX_PORTIONS_PER_STUDENT;
    public static final int MAX_QUANTITY_PER_ITEM = 500;
    public static final Duration MAX_SHELF_TIME = Duration.ofHours(72);
    public static final Duration EXPIRY_WARNING = Duration.ofMinutes(30);

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DatabaseManager db;
    private final String staffRegistrationCode;
    private final Map<Integer, FoodItem> foodItems = new ConcurrentHashMap<>();
    private final List<FoodEventListener> listeners = new CopyOnWriteArrayList<>();
    private final Set<Integer> expiryWarningSent = ConcurrentHashMap.newKeySet();

    /**
     * @param db                    storage
     * @param staffRegistrationCode secret code required to create a staff account
     */
    public FoodService(DatabaseManager db, String staffRegistrationCode) throws SQLException {
        this.db = db;
        this.staffRegistrationCode = staffRegistrationCode;
        for (FoodItem item : db.loadAllFood()) {
            foodItems.put(item.getId(), item);
        }
        LOG.info("Loaded " + foodItems.size() + " food items from the database");
    }

    public void addListener(FoodEventListener listener) {
        listeners.add(listener);
    }

    public void removeListener(FoodEventListener listener) {
        listeners.remove(listener);
    }

    // ============================================================ users

    public User register(String username, String password, String fullName, Role role,
                         String studentNumber, String cafeteria, String staffCode) throws CampusFoodException {
        username = trim(username);
        if (!username.matches("[A-Za-z0-9_.]{3,20}")) {
            throw new ValidationException("Username must be 3-20 characters (letters, digits, _ or .)");
        }
        if (password == null || password.length() < 6) {
            throw new ValidationException("Password must be at least 6 characters");
        }
        if (trim(fullName).length() < 2) {
            throw new ValidationException("Please enter your full name");
        }
        if (role == null) {
            throw new ValidationException("Please choose a role");
        }
        if (role == Role.STAFF && (staffCode == null || !staffCode.trim().equals(staffRegistrationCode))) {
            throw new AccessDeniedException("Invalid staff registration code");
        }
        if (role == Role.STAFF && trim(cafeteria).length() > 60) {
            throw new ValidationException("Cafeteria name must be at most 60 characters");
        }
        User user;
        try {
            synchronized (db) { // check + insert must not interleave with another registration
                try {
                    if (role == Role.STAFF) {
                        user = new CafeteriaStaff(0, username, fullName, canonicalCafeteriaName(cafeteria));
                    } else {
                        user = new Student(0, username, fullName, studentNumber);
                    }
                } catch (IllegalArgumentException e) {
                    throw new ValidationException(e.getMessage());
                }
                if (db.usernameExists(username)) {
                    throw new ValidationException("Username '" + username + "' is already taken");
                }
                if (user instanceof Student && db.studentNumberExists(((Student) user).getStudentNumber())) {
                    throw new ValidationException("This student number is already registered");
                }
                db.insertUser(user, PasswordHasher.hash(password));
            }
        } catch (SQLException e) {
            throw databaseError("register", e);
        }
        LOG.info("Registered " + user);
        return user;
    }

    public User login(String username, String password) throws CampusFoodException {
        try {
            Optional<DatabaseManager.StoredUser> stored = db.findUserByUsername(trim(username));
            if (stored.isEmpty() || !PasswordHasher.verify(password, stored.get().passwordHash())) {
                throw new AuthenticationException("Invalid username or password");
            }
            return stored.get().user();
        } catch (SQLException e) {
            throw databaseError("login", e);
        }
    }

    // ============================================================ food (staff)

    public FoodItem addFood(User user, String name, String description, FoodCategory category,
                            int quantity, LocalDateTime expiresAt) throws CampusFoodException {
        CafeteriaStaff staff = requireStaff(user);
        LocalDateTime now = LocalDateTime.now();
        name = trim(name);
        description = trim(description);
        if (name.length() < 2 || name.length() > 60) {
            throw new ValidationException("Food name must be 2-60 characters");
        }
        if (description.length() > 200) {
            throw new ValidationException("Description must be at most 200 characters");
        }
        if (category == null) {
            throw new ValidationException("Please choose a category");
        }
        if (quantity < 1 || quantity > MAX_QUANTITY_PER_ITEM) {
            throw new ValidationException("Quantity must be between 1 and " + MAX_QUANTITY_PER_ITEM);
        }
        if (expiresAt == null || !expiresAt.isAfter(now.plusMinutes(1))) {
            throw new ValidationException("Expiration time must be in the future");
        }
        if (expiresAt.isAfter(now.plus(MAX_SHELF_TIME))) {
            throw new ValidationException("Expiration time can be at most "
                    + MAX_SHELF_TIME.toHours() + " hours from now");
        }
        FoodItem item = new FoodItem(name, description, category, quantity,
                staff.getCafeteriaName(), staff.getId(), now, expiresAt);
        try {
            db.insertFood(item);
        } catch (SQLException e) {
            throw databaseError("add food", e);
        }
        foodItems.put(item.getId(), item);
        LOG.info(staff.getUsername() + " added " + item);
        fire(new ServerEvent(EventType.FOOD_ADDED,
                "New: " + quantity + " x " + name + " at " + staff.getCafeteriaName(), item.snapshot()));
        fireStats();
        return item.snapshot();
    }

    public FoodItem updateQuantity(User user, int foodId, int newQuantity) throws CampusFoodException {
        CafeteriaStaff staff = requireStaff(user);
        FoodItem item = findOwnItem(staff, foodId);
        if (newQuantity < 0 || newQuantity > MAX_QUANTITY_PER_ITEM) {
            throw new ValidationException("Quantity must be between 0 and " + MAX_QUANTITY_PER_ITEM);
        }
        FoodItem snapshot;
        synchronized (item) {
            FoodItem backup = item.snapshot();
            try {
                item.updateAvailableQuantity(newQuantity);
            } catch (IllegalStateException e) {
                throw new ValidationException(e.getMessage());
            }
            try {
                db.updateFood(item);
            } catch (SQLException e) {
                item.restoreFrom(backup); // undo
                throw databaseError("update quantity", e);
            }
            snapshot = item.snapshot();
        }
        fire(new ServerEvent(EventType.FOOD_UPDATED, null, snapshot));
        fireStats();
        return snapshot;
    }

    public void removeFood(User user, int foodId) throws CampusFoodException {
        CafeteriaStaff staff = requireStaff(user);
        FoodItem item = findOwnItem(staff, foodId);
        FoodItem snapshot;
        synchronized (item) {
            FoodItem backup = item.snapshot();
            item.markRemoved();
            try {
                db.updateFood(item);
            } catch (SQLException e) {
                item.restoreFrom(backup); // undo
                throw databaseError("remove food", e);
            }
            snapshot = item.snapshot();
        }
        foodItems.remove(foodId);
        fire(new ServerEvent(EventType.FOOD_UPDATED, null, snapshot));
        fireStats();
    }

    /** All non-removed items of the staff member's cafeteria, newest first. */
    public List<FoodItem> listCafeteriaFood(User user) throws CampusFoodException {
        CafeteriaStaff staff = requireStaff(user);
        return foodItems.values().stream()
                .filter(f -> f.getCafeteria().equalsIgnoreCase(staff.getCafeteriaName()))
                .map(FoodItem::snapshot)
                .sorted(Comparator.comparing(FoodItem::getCreatedAt).reversed())
                .collect(Collectors.toCollection(ArrayList::new));
    }

    public List<Reservation> listCafeteriaReservations(User user) throws CampusFoodException {
        CafeteriaStaff staff = requireStaff(user);
        try {
            return new ArrayList<>(db.findReservationsByCafeteria(staff.getCafeteriaName()));
        } catch (SQLException e) {
            throw databaseError("load reservations", e);
        }
    }

    public Reservation markCollected(User user, int reservationId) throws CampusFoodException {
        CafeteriaStaff staff = requireStaff(user);
        Reservation r = findReservation(reservationId);
        if (!r.getCafeteria().equalsIgnoreCase(staff.getCafeteriaName())) {
            throw new AccessDeniedException("This reservation belongs to another cafeteria");
        }
        FoodItem lock = foodItems.getOrDefault(r.getFoodItemId(), null);
        synchronized (lock != null ? lock : this) {
            r = findReservation(reservationId); // re-read inside the lock
            if (r.getStatus() != ReservationStatus.ACTIVE) {
                throw new ReservationException("Reservation is already " + r.getStatus().getDisplayName());
            }
            r.setStatus(ReservationStatus.COLLECTED);
            try {
                db.updateReservationStatus(r, null);
            } catch (SQLException e) {
                throw databaseError("mark collected", e);
            }
        }
        fire(new ServerEvent(EventType.RESERVATIONS_CHANGED, null, null));
        fireStats();
        return r;
    }

    // ============================================================ food (students)

    /** Food that can be reserved right now, the soonest-expiring first. */
    public List<FoodItem> listAvailableFood() {
        LocalDateTime now = LocalDateTime.now();
        return foodItems.values().stream()
                .map(FoodItem::snapshot)
                .filter(f -> f.getStatus() == FoodStatus.AVAILABLE && !f.isExpired(now))
                .sorted(Comparator.comparing(FoodItem::getExpiresAt))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    /**
     * Reserves portions for a student. This is the critical section of the whole
     * system: see the class comment for how concurrent calls are handled.
     */
    public Reservation reserve(User user, int foodId, int quantity) throws CampusFoodException {
        Student student = requireStudent(user);
        if (quantity < 1 || quantity > MAX_PORTIONS_PER_STUDENT_PER_ITEM) {
            throw new ValidationException("You can reserve 1-" + MAX_PORTIONS_PER_STUDENT_PER_ITEM + " portions");
        }
        FoodItem item = foodItems.get(foodId);
        if (item == null) {
            throw new ReservationException("This food item is no longer offered");
        }
        Reservation reservation;
        FoodItem snapshot;
        boolean expiredNow = false;
        synchronized (item) {
            try {
                int alreadyHeld = db.activePortions(student.getId(), foodId);
                if (alreadyHeld + quantity > MAX_PORTIONS_PER_STUDENT_PER_ITEM) {
                    throw new ReservationException("You already reserved " + alreadyHeld + " portion(s) of '"
                            + item.getName() + "'. Limit is " + MAX_PORTIONS_PER_STUDENT_PER_ITEM + " per student.");
                }
                FoodStatus before = item.getStatus();
                FoodItem backup = item.snapshot();
                try {
                    item.reserve(quantity); // atomic check-and-decrement
                } catch (FoodExpiredException e) {
                    if (before != FoodStatus.EXPIRED) {
                        db.updateFood(item);
                        expiredNow = true;
                    }
                    throw e;
                }
                reservation = new Reservation(0, foodId, item.getName(), item.getCafeteria(),
                        student.getId(), student.getFullName(), quantity, LocalDateTime.now(),
                        newPickupCode(), ReservationStatus.ACTIVE);
                try {
                    db.insertReservation(reservation, item);
                } catch (SQLException e) {
                    item.restoreFrom(backup); // undo the in-memory decrement
                    throw e;
                }
                snapshot = item.snapshot();
            } catch (SQLException e) {
                throw databaseError("reserve", e);
            } finally {
                if (expiredNow) {
                    fire(new ServerEvent(EventType.FOOD_UPDATED, null, item.snapshot()));
                }
            }
        }
        LOG.info(student.getUsername() + " reserved " + quantity + " x " + snapshot.getName()
                + " (" + snapshot.getAvailableQuantity() + " left) on " + Thread.currentThread().getName());
        fire(new ServerEvent(EventType.FOOD_UPDATED, null, snapshot));
        fire(new ServerEvent(EventType.RESERVATIONS_CHANGED, quantity + " x " + snapshot.getName() + " reserved at "
                + snapshot.getCafeteria() + " (" + snapshot.getAvailableQuantity() + " left)", null));
        fireStats();
        return reservation;
    }

    public Reservation cancelReservation(User user, int reservationId) throws CampusFoodException {
        Student student = requireStudent(user);
        Reservation r = findReservation(reservationId);
        if (r.getStudentId() != student.getId()) {
            throw new AccessDeniedException("You can only cancel your own reservations");
        }
        FoodItem item = foodItems.get(r.getFoodItemId());
        FoodItem snapshot = null;
        synchronized (item != null ? item : this) {
            r = findReservation(reservationId); // re-read inside the lock: prevents double cancel
            if (r.getStatus() != ReservationStatus.ACTIVE) {
                throw new ReservationException("Reservation is already " + r.getStatus().getDisplayName());
            }
            r.setStatus(ReservationStatus.CANCELLED);
            FoodItem backup = item == null ? null : item.snapshot();
            if (item != null) {
                item.release(r.getQuantity());
            }
            try {
                db.updateReservationStatus(r, item);
            } catch (SQLException e) {
                if (backup != null) {
                    item.restoreFrom(backup); // undo
                }
                throw databaseError("cancel reservation", e);
            }
            if (item != null) {
                snapshot = item.snapshot();
            }
        }
        if (snapshot != null) {
            fire(new ServerEvent(EventType.FOOD_UPDATED, null, snapshot));
        }
        fire(new ServerEvent(EventType.RESERVATIONS_CHANGED, null, null));
        fireStats();
        return r;
    }

    public List<Reservation> listStudentReservations(User user) throws CampusFoodException {
        Student student = requireStudent(user);
        try {
            return new ArrayList<>(db.findReservationsByStudent(student.getId()));
        } catch (SQLException e) {
            throw databaseError("load reservations", e);
        }
    }

    // ============================================================ statistics & background work

    public SharingStats getStatistics() throws CampusFoodException {
        try {
            return db.computeStats();
        } catch (SQLException e) {
            throw databaseError("compute statistics", e);
        }
    }

    /**
     * Called periodically by the {@link ExpirationMonitor} background thread.
     * Marks expired items and warns students about food that expires soon.
     *
     * @return number of items that expired in this run
     */
    public int checkExpirations(LocalDateTime now) {
        int expired = 0;
        for (FoodItem item : foodItems.values()) {
            FoodItem snapshot = null;
            String warning = null;
            synchronized (item) {
                FoodStatus status = item.getStatus();
                // SOLD_OUT items expire too: otherwise they stay "All Reserved" forever and
                // staff could raise their quantity after the expiration time
                if (status != FoodStatus.AVAILABLE && status != FoodStatus.SOLD_OUT) {
                    continue;
                }
                if (item.isExpired(now)) {
                    item.markExpired();
                    try {
                        db.updateFood(item);
                    } catch (SQLException e) {
                        LOG.log(Level.WARNING, "Could not store expiration of " + item, e);
                    }
                    snapshot = item.snapshot();
                    expired++;
                } else if (status == FoodStatus.AVAILABLE
                        && item.timeUntilExpiry(now).compareTo(EXPIRY_WARNING) <= 0
                        && expiryWarningSent.add(item.getId())) {
                    warning = "Hurry! " + item.getAvailableQuantity() + " x " + item.getName() + " at "
                            + item.getCafeteria() + " expires in "
                            + Math.max(1, item.timeUntilExpiry(now).toMinutes()) + " min";
                }
            }
            if (snapshot != null) {
                LOG.info("Expired: " + snapshot);
                fire(new ServerEvent(EventType.FOOD_UPDATED, snapshot.getName() + " has expired", snapshot));
            }
            if (warning != null) {
                fire(new ServerEvent(EventType.NOTIFICATION, warning, null));
            }
        }
        if (expired > 0) {
            fireStats();
        }
        return expired;
    }

    // ============================================================ helpers

    private CafeteriaStaff requireStaff(User user) throws CampusFoodException {
        if (user == null) {
            throw new AuthenticationException("Please log in first");
        }
        if (!user.canManageFood() || !(user instanceof CafeteriaStaff)) {
            throw new AccessDeniedException("Only cafeteria staff can do this");
        }
        return (CafeteriaStaff) user;
    }

    private Student requireStudent(User user) throws CampusFoodException {
        if (user == null) {
            throw new AuthenticationException("Please log in first");
        }
        if (!user.canReserveFood() || !(user instanceof Student)) {
            throw new AccessDeniedException("Only students can reserve food");
        }
        return (Student) user;
    }

    private FoodItem findOwnItem(CafeteriaStaff staff, int foodId) throws CampusFoodException {
        FoodItem item = foodItems.get(foodId);
        if (item == null) {
            throw new ValidationException("Food item #" + foodId + " not found");
        }
        if (!item.getCafeteria().equalsIgnoreCase(staff.getCafeteriaName())) {
            throw new AccessDeniedException("This item belongs to another cafeteria");
        }
        return item;
    }

    private Reservation findReservation(int id) throws CampusFoodException {
        try {
            return db.findReservation(id)
                    .orElseThrow(() -> new ReservationException("Reservation #" + id + " not found"));
        } catch (SQLException e) {
            throw databaseError("load reservation", e);
        }
    }

    private void fire(ServerEvent event) {
        for (FoodEventListener l : listeners) {
            try {
                l.onEvent(event);
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "Event listener failed", e);
            }
        }
    }

    private void fireStats() {
        try {
            fire(new ServerEvent(EventType.STATS_UPDATED, null, getStatistics()));
        } catch (CampusFoodException e) {
            LOG.log(Level.WARNING, "Could not compute statistics", e);
        }
    }

    private static CampusFoodException databaseError(String action, SQLException e) {
        LOG.log(Level.SEVERE, "Database error during " + action, e);
        return new CampusFoodException("A database error occurred, please try again", e);
    }

    private static String newPickupCode() {
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    /**
     * Returns the spelling under which a cafeteria is already known, so that "main cafeteria"
     * and "Main  Cafeteria" end up as the same cafeteria as "Main Cafeteria". Items,
     * reservations and statistics are grouped by this name. Caller holds the db lock.
     */
    private String canonicalCafeteriaName(String name) throws SQLException {
        String cleaned = trim(name).replaceAll("\\s+", " ");
        for (String known : db.findCafeteriaNames()) {
            if (known.equalsIgnoreCase(cleaned)) {
                return known;
            }
        }
        return cleaned;
    }
}
