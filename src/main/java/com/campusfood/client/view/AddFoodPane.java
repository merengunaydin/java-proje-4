package com.campusfood.client.view;

import com.campusfood.client.net.FoodClient;
import com.campusfood.exception.ValidationException;
import com.campusfood.model.FoodCategory;
import com.campusfood.model.FoodItem;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import javafx.util.StringConverter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;

/** Staff tab: form for publishing a new food item with quantity and expiration time. */
public class AddFoodPane extends VBox {

    private final FoodClient client;
    private final TextField nameField = new TextField();
    private final ComboBox<FoodCategory> categoryBox = new ComboBox<>();
    private final Spinner<Integer> quantitySpinner = new Spinner<>(1, 500, 10);
    private final TextArea descriptionArea = new TextArea();
    private final DatePicker datePicker = new DatePicker();
    private final Spinner<Integer> hourSpinner = new Spinner<>(0, 23, 12);
    private final Spinner<Integer> minuteSpinner = new Spinner<>(0, 55, 0, 5);
    private final Label messageLabel = new Label();
    private final Button publishButton = new Button("Publish food");

    public AddFoodPane(FoodClient client, String cafeteria) {
        this.client = client;
        setSpacing(14);
        setPadding(new Insets(16));

        nameField.setPromptText("e.g. Lentil Soup");
        categoryBox.getItems().setAll(FoodCategory.values());
        categoryBox.setValue(FoodCategory.MAIN_DISH);
        quantitySpinner.setEditable(true);
        quantitySpinner.setPrefWidth(110);
        descriptionArea.setPromptText("Optional: ingredients, allergens, packaging...");
        descriptionArea.setPrefRowCount(3);
        descriptionArea.setWrapText(true);
        hourSpinner.setPrefWidth(80);
        minuteSpinner.setPrefWidth(80);
        hourSpinner.setEditable(true);
        minuteSpinner.setEditable(true);
        StringConverter<Integer> twoDigits = new StringConverter<>() {
            @Override
            public String toString(Integer v) {
                return v == null ? "" : String.format("%02d", v);
            }

            @Override
            public Integer fromString(String s) {
                try {
                    return Integer.parseInt(s.trim());
                } catch (NumberFormatException e) {
                    return 0; // invalid text is reported by readExpiry()
                }
            }
        };
        hourSpinner.getValueFactory().setConverter(twoDigits);
        minuteSpinner.getValueFactory().setConverter(twoDigits);

        HBox timeRow = new HBox(8, datePicker, hourSpinner, new Label(":"), minuteSpinner);
        timeRow.setAlignment(Pos.CENTER_LEFT);
        HBox quickRow = new HBox(8, quick("+1 hour", 1), quick("+2 hours", 2), quick("+4 hours", 4),
                quickAt("Today 22:00", LocalTime.of(22, 0)));

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(12);
        ColumnConstraints c1 = new ColumnConstraints(150);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setHgrow(Priority.ALWAYS);
        form.getColumnConstraints().addAll(c1, c2);
        form.addRow(0, new Label("Food name *"), nameField);
        form.addRow(1, new Label("Category *"), categoryBox);
        form.addRow(2, new Label("Quantity (portions) *"), quantitySpinner);
        form.addRow(3, new Label("Expires at *"), timeRow);
        form.addRow(4, new Label(""), quickRow);
        form.addRow(5, new Label("Description"), descriptionArea);
        form.setMaxWidth(720);

        publishButton.getStyleClass().add("primary");
        publishButton.setOnAction(e -> publish());
        Button clearButton = new Button("Clear");
        clearButton.setOnAction(e -> clear());
        HBox buttons = new HBox(10, publishButton, clearButton);
        messageLabel.setWrapText(true);

        getChildren().addAll(Fx.title("Share unused food from " + cafeteria),
                Fx.hint("Published food appears instantly on every connected student's screen. "
                        + "After the expiration time it is removed automatically."),
                form, buttons, messageLabel);
        setExpiry(LocalDateTime.now().plusHours(2));
    }

    private Button quick(String text, int hours) {
        Button b = new Button(text);
        b.setOnAction(e -> setExpiry(LocalDateTime.now().plusHours(hours)));
        return b;
    }

    private Button quickAt(String text, LocalTime time) {
        Button b = new Button(text);
        b.setOnAction(e -> setExpiry(LocalDate.now().atTime(time)));
        return b;
    }

    private void setExpiry(LocalDateTime t) {
        // round up to the next 5 minutes so that it fits the minute spinner
        LocalDateTime rounded = t.truncatedTo(ChronoUnit.MINUTES);
        int extra = (5 - rounded.getMinute() % 5) % 5;
        rounded = rounded.plusMinutes(extra);
        datePicker.setValue(rounded.toLocalDate());
        hourSpinner.getValueFactory().setValue(rounded.getHour());
        minuteSpinner.getValueFactory().setValue(rounded.getMinute());
    }

    private LocalDateTime readExpiry() throws ValidationException {
        if (datePicker.getValue() == null) {
            throw new ValidationException("Please choose an expiration date");
        }
        int hour;
        int minute;
        try {
            hour = Integer.parseInt(hourSpinner.getEditor().getText().trim());
            minute = Integer.parseInt(minuteSpinner.getEditor().getText().trim());
        } catch (NumberFormatException e) {
            throw new ValidationException("Hour and minute must be numbers");
        }
        FormValidator.requireRange(hour, 0, 23, "Hour");
        FormValidator.requireRange(minute, 0, 59, "Minute");
        return datePicker.getValue().atTime(hour, minute);
    }

    private void publish() {
        String name;
        int quantity;
        LocalDateTime expiresAt;
        try {
            name = FormValidator.requireText(nameField.getText(), "Food name", 2, 60);
            FormValidator.requireText(descriptionArea.getText(), "Description", 0, 200);
            if (categoryBox.getValue() == null) {
                throw new ValidationException("Please choose a category");
            }
            // the editor text is only committed on Enter; read it explicitly
            quantity = Integer.parseInt(quantitySpinner.getEditor().getText().trim());
            FormValidator.requireRange(quantity, 1, 500, "Quantity");
            expiresAt = FormValidator.requireFuture(readExpiry(), "Expiration time");
        } catch (NumberFormatException e) {
            showMessage("Quantity must be a whole number", true);
            return;
        } catch (ValidationException e) {
            showMessage(e.getMessage(), true);
            return;
        }

        publishButton.setDisable(true);
        Fx.handle(client.addFood(name, descriptionArea.getText(), categoryBox.getValue(), quantity, expiresAt),
                (FoodItem item) -> {
                    publishButton.setDisable(false);
                    showMessage("Published: " + item.getAvailableQuantity() + " x " + item.getName()
                            + " (expires " + Fx.formatDateTime(item.getExpiresAt()) + ")", false);
                    clear();
                },
                err -> {
                    publishButton.setDisable(false);
                    showMessage(err, true);
                });
    }

    private void clear() {
        nameField.clear();
        descriptionArea.clear();
        quantitySpinner.getValueFactory().setValue(10);
        categoryBox.setValue(FoodCategory.MAIN_DISH);
        setExpiry(LocalDateTime.now().plusHours(2));
        nameField.requestFocus();
    }

    private void showMessage(String text, boolean error) {
        messageLabel.setText(text);
        messageLabel.getStyleClass().removeAll("error-text", "success-text");
        messageLabel.getStyleClass().add(error ? "error-text" : "success-text");
    }
}
