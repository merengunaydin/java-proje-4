package com.campusfood.client.net;

import com.campusfood.model.FoodCategory;
import com.campusfood.model.FoodItem;
import com.campusfood.model.Reservation;
import com.campusfood.model.Role;
import com.campusfood.model.SharingStats;
import com.campusfood.model.User;
import com.campusfood.network.Request;
import com.campusfood.network.RequestType;
import com.campusfood.network.ServerEvent;

import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Typed, asynchronous API of the server, used by the JavaFX screens (and by tests
 * and the load simulator). Every method returns immediately with a
 * {@link CompletableFuture}; if the server answers with an error the future fails
 * with a {@link ServerErrorException} that carries the server's message.
 */
public class FoodClient implements AutoCloseable {

    private final ServerConnection connection;
    private volatile User currentUser;

    private FoodClient(ServerConnection connection) {
        this.connection = connection;
    }

    public static FoodClient connect(String host, int port) throws IOException {
        return new FoodClient(ServerConnection.connect(host, port));
    }

    // ------------------------------------------------------------ account

    public CompletableFuture<User> register(String username, String password, String fullName, Role role,
                                            String studentNumber, String cafeteria, String staffCode) {
        return call(new Request(RequestType.REGISTER)
                .with("username", username).with("password", password).with("fullName", fullName)
                .with("role", role).with("studentNumber", studentNumber)
                .with("cafeteria", cafeteria).with("staffCode", staffCode));
    }

    public CompletableFuture<User> login(String username, String password) {
        CompletableFuture<User> f = call(new Request(RequestType.LOGIN)
                .with("username", username).with("password", password));
        return f.thenApply(user -> {
            currentUser = user;
            return user;
        });
    }

    public CompletableFuture<Void> logout() {
        CompletableFuture<Void> f = call(new Request(RequestType.LOGOUT));
        return f.whenComplete((v, e) -> currentUser = null);
    }

    // ------------------------------------------------------------ shared

    public CompletableFuture<List<FoodItem>> listAvailableFood() {
        return call(new Request(RequestType.LIST_AVAILABLE_FOOD));
    }

    public CompletableFuture<SharingStats> getStats() {
        return call(new Request(RequestType.GET_STATS));
    }

    // ------------------------------------------------------------ student

    public CompletableFuture<Reservation> reserve(int foodId, int quantity) {
        return call(new Request(RequestType.RESERVE_FOOD).with("foodId", foodId).with("quantity", quantity));
    }

    public CompletableFuture<Reservation> cancelReservation(int reservationId) {
        return call(new Request(RequestType.CANCEL_RESERVATION).with("reservationId", reservationId));
    }

    public CompletableFuture<List<Reservation>> myReservations() {
        return call(new Request(RequestType.MY_RESERVATIONS));
    }

    // ------------------------------------------------------------ staff

    public CompletableFuture<FoodItem> addFood(String name, String description, FoodCategory category,
                                               int quantity, LocalDateTime expiresAt) {
        return call(new Request(RequestType.ADD_FOOD)
                .with("name", name).with("description", description).with("category", category)
                .with("quantity", quantity).with("expiresAt", expiresAt));
    }

    public CompletableFuture<FoodItem> updateQuantity(int foodId, int quantity) {
        return call(new Request(RequestType.UPDATE_QUANTITY).with("foodId", foodId).with("quantity", quantity));
    }

    public CompletableFuture<Void> removeFood(int foodId) {
        return call(new Request(RequestType.REMOVE_FOOD).with("foodId", foodId));
    }

    public CompletableFuture<List<FoodItem>> myFoodItems() {
        return call(new Request(RequestType.MY_FOOD_ITEMS));
    }

    public CompletableFuture<List<Reservation>> cafeteriaReservations() {
        return call(new Request(RequestType.CAFETERIA_RESERVATIONS));
    }

    public CompletableFuture<Reservation> markCollected(int reservationId) {
        return call(new Request(RequestType.MARK_COLLECTED).with("reservationId", reservationId));
    }

    // ------------------------------------------------------------ plumbing

    @SuppressWarnings("unchecked")
    private <T> CompletableFuture<T> call(Request request) {
        return connection.send(request).thenApply(response -> {
            if (!response.isSuccess()) {
                throw new ServerErrorException(response.getMessage());
            }
            return (T) response.getData();
        });
    }

    public void addEventListener(Consumer<ServerEvent> listener) {
        connection.addEventListener(listener);
    }

    public void removeEventListener(Consumer<ServerEvent> listener) {
        connection.removeEventListener(listener);
    }

    public void addDisconnectListener(Runnable listener) {
        connection.addDisconnectListener(listener);
    }

    public User getCurrentUser() {
        return currentUser;
    }

    public boolean isConnected() {
        return connection.isOpen();
    }

    public String getServerAddress() {
        return connection.getRemoteAddress();
    }

    /**
     * Says in English why a connection could not be opened. The messages of these
     * exceptions come from the operating system and are in its language
     * (e.g. "Bağlantı reddedildi" on a Turkish system), so they are not shown.
     */
    public static String connectionFailureReason(Throwable t) {
        Throwable cause = unwrap(t);
        if (cause instanceof UnknownHostException) {
            return "unknown host name";
        }
        if (cause instanceof NoRouteToHostException) {
            return "no route to the host, check the network connection";
        }
        if (cause instanceof ConnectException) {
            return "connection refused, is the server running?";
        }
        if (cause instanceof SocketTimeoutException) {
            return "no answer within 5 seconds";
        }
        if (cause instanceof IOException) {
            return "network error (" + cause.getClass().getSimpleName() + ")";
        }
        return errorMessage(cause);
    }

    private static Throwable unwrap(Throwable t) {
        Throwable cause = t;
        while ((cause instanceof java.util.concurrent.CompletionException
                || cause instanceof java.util.concurrent.ExecutionException) && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

    /** Unwraps CompletionException/ExecutionException to get a message for the user. */
    public static String errorMessage(Throwable t) {
        Throwable cause = unwrap(t);
        if (cause instanceof java.util.concurrent.TimeoutException) {
            return "The server did not answer in time";
        }
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }

    @Override
    public void close() {
        connection.close();
    }
}
