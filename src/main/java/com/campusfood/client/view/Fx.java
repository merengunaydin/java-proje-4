package com.campusfood.client.view;

import com.campusfood.client.net.FoodClient;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.layout.Region;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

/** Small JavaFX helpers shared by all screens. */
public final class Fx {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private Fx() {
    }

    /**
     * Waits for a server call in the background and runs the callback on the JavaFX
     * Application Thread. JavaFX controls may only be touched from that thread, so
     * every network result goes through {@link Platform#runLater(Runnable)}.
     */
    public static <T> void handle(CompletableFuture<T> future, Consumer<T> onSuccess, Consumer<String> onError) {
        future.whenComplete((value, error) -> Platform.runLater(() -> {
            if (error == null) {
                onSuccess.accept(value);
            } else {
                onError.accept(FoodClient.errorMessage(error));
            }
        }));
    }

    public static void showError(String header, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR, message, ButtonType.OK);
        alert.setTitle("Error");
        alert.setHeaderText(header);
        alert.showAndWait();
    }

    public static void showInfo(String header, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, message, ButtonType.OK);
        alert.setTitle("Campus Food Sharing");
        alert.setHeaderText(header);
        alert.showAndWait();
    }

    public static boolean confirm(String header, String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.YES, ButtonType.NO);
        alert.setTitle("Please confirm");
        alert.setHeaderText(header);
        Optional<ButtonType> answer = alert.showAndWait();
        return answer.isPresent() && answer.get() == ButtonType.YES;
    }

    public static String formatDateTime(LocalDateTime t) {
        if (t == null) {
            return "";
        }
        return t.toLocalDate().equals(LocalDateTime.now().toLocalDate())
                ? "Today " + t.format(TIME)
                : t.format(DATE_TIME);
    }

    public static String formatTimeLeft(LocalDateTime expiresAt) {
        Duration left = Duration.between(LocalDateTime.now(), expiresAt);
        if (left.isNegative() || left.isZero()) {
            return "expired";
        }
        long hours = left.toHours();
        long minutes = left.toMinutesPart();
        if (hours >= 24) {
            return (hours / 24) + " d " + (hours % 24) + " h";
        }
        return hours > 0 ? hours + " h " + minutes + " min" : Math.max(1, minutes) + " min";
    }

    /** Creates a table column from a getter, optionally with a custom text format. */
    public static <S, T> TableColumn<S, T> column(String title, Function<S, T> getter,
                                                  Function<T, String> formatter, double width) {
        TableColumn<S, T> col = new TableColumn<>(title);
        col.setCellValueFactory(data -> new ReadOnlyObjectWrapper<>(getter.apply(data.getValue())));
        if (formatter != null) {
            col.setCellFactory(c -> new TableCell<>() {
                @Override
                protected void updateItem(T item, boolean empty) {
                    super.updateItem(item, empty);
                    setText(empty || item == null ? null : formatter.apply(item));
                }
            });
        }
        col.setPrefWidth(width);
        return col;
    }

    public static <S, T> TableColumn<S, T> column(String title, Function<S, T> getter, double width) {
        return column(title, getter, null, width);
    }

    public static Label title(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("section-title");
        return l;
    }

    public static Label hint(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("hint");
        l.setWrapText(true);
        // never squeezed to one truncated line when the window is small
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }
}
