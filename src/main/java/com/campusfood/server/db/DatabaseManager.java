package com.campusfood.server.db;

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

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Persistent storage based on an embedded SQLite database file.
 * <p>
 * SQLite allows only one writer at a time, so every public method is
 * {@code synchronized}: the JDBC connection is shared by all server threads and
 * this guarantees that a transaction started by one thread is never mixed with
 * statements from another thread.
 */
public class DatabaseManager implements AutoCloseable {

    /** Fixed-width format so that text comparison equals time comparison. */
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final Connection connection;

    /** A user together with the stored password hash (never leaves the server). */
    public record StoredUser(User user, String passwordHash) {
    }

    /**
     * Opens (or creates) the database file and creates the tables if needed.
     *
     * @param path file path, e.g. {@code campusfood.db}
     */
    public DatabaseManager(String path) throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite:" + path);
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
            st.execute("PRAGMA busy_timeout = 5000");
        }
        createTables();
    }

    private void createTables() throws SQLException {
        try (Statement st = connection.createStatement()) {
            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS users (
                        id             INTEGER PRIMARY KEY AUTOINCREMENT,
                        username       TEXT    NOT NULL UNIQUE COLLATE NOCASE,
                        password_hash  TEXT    NOT NULL,
                        full_name      TEXT    NOT NULL,
                        role           TEXT    NOT NULL,
                        student_number TEXT,
                        cafeteria      TEXT,
                        created_at     TEXT    NOT NULL
                    )""");
            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS food_items (
                        id                 INTEGER PRIMARY KEY AUTOINCREMENT,
                        name               TEXT    NOT NULL,
                        description        TEXT,
                        category           TEXT    NOT NULL,
                        total_quantity     INTEGER NOT NULL CHECK (total_quantity >= 0),
                        available_quantity INTEGER NOT NULL CHECK (available_quantity >= 0),
                        cafeteria          TEXT    NOT NULL,
                        staff_id           INTEGER NOT NULL REFERENCES users(id),
                        created_at         TEXT    NOT NULL,
                        expires_at         TEXT    NOT NULL,
                        status             TEXT    NOT NULL
                    )""");
            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS reservations (
                        id          INTEGER PRIMARY KEY AUTOINCREMENT,
                        food_id     INTEGER NOT NULL REFERENCES food_items(id),
                        student_id  INTEGER NOT NULL REFERENCES users(id),
                        quantity    INTEGER NOT NULL CHECK (quantity > 0),
                        reserved_at TEXT    NOT NULL,
                        pickup_code TEXT    NOT NULL,
                        status      TEXT    NOT NULL
                    )""");
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_res_student ON reservations(student_id)");
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_res_food ON reservations(food_id)");
        }
    }

    // ===================================================================== users

    public synchronized User insertUser(User user, String passwordHash) throws SQLException {
        String sql = "INSERT INTO users (username, password_hash, full_name, role, student_number, cafeteria, created_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, user.getUsername());
            ps.setString(2, passwordHash);
            ps.setString(3, user.getFullName());
            ps.setString(4, user.getRole().name());
            ps.setString(5, user instanceof Student ? ((Student) user).getStudentNumber() : null);
            ps.setString(6, user instanceof CafeteriaStaff ? ((CafeteriaStaff) user).getCafeteriaName() : null);
            ps.setString(7, format(LocalDateTime.now()));
            ps.executeUpdate();
            user.setId(generatedId(ps));
            return user;
        }
    }

    public synchronized Optional<StoredUser> findUserByUsername(String username) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT * FROM users WHERE username = ?")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new StoredUser(mapUser(rs), rs.getString("password_hash")));
            }
        }
    }

    public synchronized boolean usernameExists(String username) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT 1 FROM users WHERE username = ?")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public synchronized boolean studentNumberExists(String studentNumber) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT 1 FROM users WHERE student_number = ?")) {
            ps.setString(1, studentNumber);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Cafeteria names of all staff accounts, the oldest spelling of each name first. */
    public synchronized List<String> findCafeteriaNames() throws SQLException {
        List<String> names = new ArrayList<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT cafeteria FROM users WHERE cafeteria IS NOT NULL"
                     + " GROUP BY cafeteria ORDER BY MIN(id)")) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    public synchronized int countUsers() throws SQLException {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM users")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    /** Factory method: builds the right User subclass for the stored role. */
    private User mapUser(ResultSet rs) throws SQLException {
        Role role = Role.valueOf(rs.getString("role"));
        int id = rs.getInt("id");
        String username = rs.getString("username");
        String fullName = rs.getString("full_name");
        switch (role) {
            case STUDENT:
                return new Student(id, username, fullName, rs.getString("student_number"));
            case STAFF:
                return new CafeteriaStaff(id, username, fullName, rs.getString("cafeteria"));
            default:
                throw new SQLException("Unknown role " + role);
        }
    }

    // ================================================================ food items

    public synchronized FoodItem insertFood(FoodItem item) throws SQLException {
        String sql = "INSERT INTO food_items (name, description, category, total_quantity, available_quantity,"
                + " cafeteria, staff_id, created_at, expires_at, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, item.getName());
            ps.setString(2, item.getDescription());
            ps.setString(3, item.getCategory().name());
            ps.setInt(4, item.getTotalQuantity());
            ps.setInt(5, item.getAvailableQuantity());
            ps.setString(6, item.getCafeteria());
            ps.setInt(7, item.getStaffId());
            ps.setString(8, format(item.getCreatedAt()));
            ps.setString(9, format(item.getExpiresAt()));
            ps.setString(10, item.getStatus().name());
            ps.executeUpdate();
            item.setId(generatedId(ps));
            return item;
        }
    }

    /** Writes quantity and status of the item. */
    public synchronized void updateFood(FoodItem item) throws SQLException {
        updateFoodRow(item);
    }

    private void updateFoodRow(FoodItem item) throws SQLException {
        String sql = "UPDATE food_items SET total_quantity = ?, available_quantity = ?, status = ? WHERE id = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, item.getTotalQuantity());
            ps.setInt(2, item.getAvailableQuantity());
            ps.setString(3, item.getStatus().name());
            ps.setInt(4, item.getId());
            if (ps.executeUpdate() != 1) {
                throw new SQLException("Food item " + item.getId() + " not found");
            }
        }
    }

    public synchronized List<FoodItem> loadAllFood() throws SQLException {
        List<FoodItem> result = new ArrayList<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM food_items WHERE status <> 'REMOVED' ORDER BY expires_at")) {
            while (rs.next()) {
                result.add(new FoodItem(
                        rs.getInt("id"),
                        rs.getString("name"),
                        rs.getString("description"),
                        FoodCategory.valueOf(rs.getString("category")),
                        rs.getInt("total_quantity"),
                        rs.getInt("available_quantity"),
                        rs.getString("cafeteria"),
                        rs.getInt("staff_id"),
                        parse(rs.getString("created_at")),
                        parse(rs.getString("expires_at")),
                        FoodStatus.valueOf(rs.getString("status"))));
            }
        }
        return result;
    }

    // ============================================================== reservations

    /**
     * Stores a new reservation and the item's new quantity in ONE transaction, so the
     * database can never contain a reservation without the matching decrement.
     */
    public synchronized Reservation insertReservation(Reservation r, FoodItem item) throws SQLException {
        return inTransaction(() -> {
            String sql = "INSERT INTO reservations (food_id, student_id, quantity, reserved_at, pickup_code, status)"
                    + " VALUES (?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, r.getFoodItemId());
                ps.setInt(2, r.getStudentId());
                ps.setInt(3, r.getQuantity());
                ps.setString(4, format(r.getReservedAt()));
                ps.setString(5, r.getPickupCode());
                ps.setString(6, r.getStatus().name());
                ps.executeUpdate();
                r.setId(generatedId(ps));
            }
            updateFoodRow(item);
            return r;
        });
    }

    /** Updates a reservation's status and (optionally) the item, in one transaction. */
    public synchronized void updateReservationStatus(Reservation r, FoodItem itemOrNull) throws SQLException {
        inTransaction(() -> {
            try (PreparedStatement ps = connection.prepareStatement("UPDATE reservations SET status = ? WHERE id = ?")) {
                ps.setString(1, r.getStatus().name());
                ps.setInt(2, r.getId());
                ps.executeUpdate();
            }
            if (itemOrNull != null) {
                updateFoodRow(itemOrNull);
            }
            return null;
        });
    }

    /** @return portions a student currently holds (ACTIVE) for one food item */
    public synchronized int activePortions(int studentId, int foodId) throws SQLException {
        String sql = "SELECT COALESCE(SUM(quantity), 0) FROM reservations"
                + " WHERE student_id = ? AND food_id = ? AND status = 'ACTIVE'";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, studentId);
            ps.setInt(2, foodId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private static final String RESERVATION_SELECT =
            "SELECT r.*, f.name AS food_name, f.cafeteria AS cafeteria, u.full_name AS student_name "
                    + "FROM reservations r JOIN food_items f ON f.id = r.food_id JOIN users u ON u.id = r.student_id ";

    public synchronized Optional<Reservation> findReservation(int id) throws SQLException {
        List<Reservation> list = queryReservations(RESERVATION_SELECT + "WHERE r.id = ?", id);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }

    public synchronized List<Reservation> findReservationsByStudent(int studentId) throws SQLException {
        return queryReservations(RESERVATION_SELECT + "WHERE r.student_id = ? ORDER BY r.reserved_at DESC, r.id DESC",
                studentId);
    }

    public synchronized List<Reservation> findReservationsByCafeteria(String cafeteria) throws SQLException {
        return queryReservations(RESERVATION_SELECT + "WHERE f.cafeteria = ? COLLATE NOCASE ORDER BY r.reserved_at DESC, r.id DESC",
                cafeteria);
    }

    private List<Reservation> queryReservations(String sql, Object param) throws SQLException {
        List<Reservation> result = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setObject(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new Reservation(
                            rs.getInt("id"),
                            rs.getInt("food_id"),
                            rs.getString("food_name"),
                            rs.getString("cafeteria"),
                            rs.getInt("student_id"),
                            rs.getString("student_name"),
                            rs.getInt("quantity"),
                            parse(rs.getString("reserved_at")),
                            rs.getString("pickup_code"),
                            ReservationStatus.valueOf(rs.getString("status"))));
                }
            }
        }
        return result;
    }

    // ================================================================ statistics

    public synchronized SharingStats computeStats() throws SQLException {
        int shared = 0;
        int reservations = 0;
        int collected = 0;
        int availableItems = 0;
        int availablePortions = 0;
        int itemsOffered = 0;
        int expiredPortions = 0;
        double kg = 0;
        Map<String, Integer> byCategory = new LinkedHashMap<>();
        Map<String, Integer> byCafeteria = new LinkedHashMap<>();

        try (Statement st = connection.createStatement()) {
            try (ResultSet rs = st.executeQuery(
                    "SELECT COUNT(*), COALESCE(SUM(quantity), 0),"
                            + " COALESCE(SUM(CASE WHEN status = 'COLLECTED' THEN quantity END), 0)"
                            + " FROM reservations WHERE status <> 'CANCELLED'")) {
                if (rs.next()) {
                    reservations = rs.getInt(1);
                    shared = rs.getInt(2);
                    collected = rs.getInt(3);
                }
            }
            try (ResultSet rs = st.executeQuery(
                    "SELECT COUNT(*),"
                            + " COALESCE(SUM(CASE WHEN status = 'AVAILABLE' THEN 1 END), 0),"
                            + " COALESCE(SUM(CASE WHEN status = 'AVAILABLE' THEN available_quantity END), 0),"
                            + " COALESCE(SUM(CASE WHEN status = 'EXPIRED' THEN available_quantity END), 0)"
                            + " FROM food_items WHERE status <> 'REMOVED'")) {
                if (rs.next()) {
                    itemsOffered = rs.getInt(1);
                    availableItems = rs.getInt(2);
                    availablePortions = rs.getInt(3);
                    expiredPortions = rs.getInt(4);
                }
            }
            try (ResultSet rs = st.executeQuery(
                    "SELECT f.category, SUM(r.quantity) FROM reservations r JOIN food_items f ON f.id = r.food_id"
                            + " WHERE r.status <> 'CANCELLED' GROUP BY f.category ORDER BY 2 DESC")) {
                while (rs.next()) {
                    FoodCategory c = FoodCategory.valueOf(rs.getString(1));
                    int portions = rs.getInt(2);
                    byCategory.put(c.getDisplayName(), portions);
                    kg += portions * c.getAveragePortionKg();
                }
            }
            try (ResultSet rs = st.executeQuery(
                    "SELECT f.cafeteria, SUM(r.quantity) FROM reservations r JOIN food_items f ON f.id = r.food_id"
                            + " WHERE r.status <> 'CANCELLED' GROUP BY f.cafeteria COLLATE NOCASE ORDER BY 2 DESC")) {
                while (rs.next()) {
                    byCafeteria.put(rs.getString(1), rs.getInt(2));
                }
            }
        }
        return new SharingStats(shared, collected, reservations, availableItems, availablePortions,
                itemsOffered, expiredPortions, kg, byCategory, byCafeteria);
    }

    // ================================================================== helpers

    @FunctionalInterface
    private interface SqlWork<T> {
        T run() throws SQLException;
    }

    /** Runs {@code work} inside a transaction: commit on success, rollback on any error. */
    private <T> T inTransaction(SqlWork<T> work) throws SQLException {
        boolean oldAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            T result = work.run();
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(oldAutoCommit);
        }
    }

    private static int generatedId(PreparedStatement ps) throws SQLException {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            if (keys.next()) {
                return keys.getInt(1);
            }
            throw new SQLException("No id generated");
        }
    }

    static String format(LocalDateTime t) {
        return t.truncatedTo(ChronoUnit.SECONDS).format(TIME_FORMAT);
    }

    static LocalDateTime parse(String s) {
        return LocalDateTime.parse(s, TIME_FORMAT);
    }

    @Override
    public synchronized void close() throws SQLException {
        if (!connection.isClosed()) {
            connection.close();
        }
    }
}
