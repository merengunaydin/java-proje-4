package com.campusfood.client.view;

import com.campusfood.client.net.FoodClient;
import com.campusfood.model.FoodCategory;
import com.campusfood.model.FoodItem;
import com.campusfood.model.FoodStatus;
import com.campusfood.model.Reservation;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/** Student tab: list of food that can be reserved right now, with search and filters. */
public class AvailableFoodPane extends VBox implements Refreshable {

    private final FoodClient client;
    private final ObservableList<FoodItem> items = FXCollections.observableArrayList();
    private final FilteredList<FoodItem> filtered = new FilteredList<>(items);
    private final TableView<FoodItem> table = new TableView<>();
    private final TextField searchField = new TextField();
    private final ComboBox<Object> categoryBox = new ComboBox<>();
    private final Spinner<Integer> quantitySpinner =
            new Spinner<>(1, FoodItem.MAX_PORTIONS_PER_STUDENT, 1);
    private final Button reserveButton = new Button("Reserve");
    private final Label statusLabel = new Label();
    private final BooleanProperty busy = new SimpleBooleanProperty(false);

    public AvailableFoodPane(FoodClient client) {
        this.client = client;
        setSpacing(12);
        setPadding(new Insets(16));

        searchField.setPromptText("Search food or cafeteria...");
        searchField.setPrefWidth(260);
        categoryBox.getItems().add("All categories");
        categoryBox.getItems().addAll((Object[]) FoodCategory.values());
        categoryBox.setValue("All categories");
        Button refreshButton = new Button("Refresh");
        refreshButton.setOnAction(e -> refresh());
        searchField.textProperty().addListener((o, a, b) -> applyFilter());
        categoryBox.valueProperty().addListener((o, a, b) -> applyFilter());
        HBox toolbar = new HBox(10, searchField, categoryBox, refreshButton);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        buildTable();

        reserveButton.getStyleClass().add("primary");
        reserveButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull().or(busy));
        reserveButton.setOnAction(e -> reserveSelected());
        statusLabel.getStyleClass().add("hint");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox actions = new HBox(10, new Label("Portions:"), quantitySpinner, reserveButton, spacer, statusLabel);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().addAll(Fx.title("Food available now"),
                Fx.hint("Select a dish, choose how many portions you need and press Reserve. "
                        + "Rows in orange expire within 30 minutes."),
                toolbar, table, actions);
    }

    private void buildTable() {
        TableColumn<FoodItem, String> name = Fx.column("Food", FoodItem::getName, 170);
        TableColumn<FoodItem, FoodCategory> cat = Fx.column("Category", FoodItem::getCategory, 100);
        TableColumn<FoodItem, String> caf = Fx.column("Cafeteria", FoodItem::getCafeteria, 160);
        TableColumn<FoodItem, Integer> left = Fx.column("Portions left", FoodItem::getAvailableQuantity, 100);
        TableColumn<FoodItem, LocalDateTime> exp = Fx.column("Expires", FoodItem::getExpiresAt, Fx::formatDateTime, 130);
        TableColumn<FoodItem, LocalDateTime> timeLeft = Fx.column("Time left", FoodItem::getExpiresAt, Fx::formatTimeLeft, 100);
        TableColumn<FoodItem, String> desc = Fx.column("Description", FoodItem::getDescription, 260);
        table.getColumns().addAll(List.of(name, cat, caf, left, exp, timeLeft, desc));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("No food is shared at the moment. Check again later!"));

        SortedList<FoodItem> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);

        table.setRowFactory(tv -> new TableRow<>() {
            @Override
            protected void updateItem(FoodItem item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().remove("expiring-soon");
                if (!empty && item != null
                        && item.timeUntilExpiry(LocalDateTime.now()).compareTo(Duration.ofMinutes(30)) <= 0) {
                    getStyleClass().add("expiring-soon");
                }
            }
        });
        table.getSelectionModel().selectedItemProperty().addListener((o, a, item) -> {
            if (item != null) {
                int max = Math.max(1, Math.min(FoodItem.MAX_PORTIONS_PER_STUDENT,
                        item.getAvailableQuantity()));
                quantitySpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, max, 1));
            }
        });
    }

    private void applyFilter() {
        String text = searchField.getText();
        Object cat = categoryBox.getValue();
        filtered.setPredicate(f -> f.matchesSearch(text)
                && (!(cat instanceof FoodCategory) || f.getCategory() == cat));
    }

    @Override
    public void refresh() {
        statusLabel.setText("Loading...");
        Fx.handle(client.listAvailableFood(), list -> {
            items.setAll(list);
            statusLabel.setText(list.size() + " item(s) available");
        }, err -> statusLabel.setText("Could not load: " + err));
    }

    @Override
    public void tick() {
        LocalDateTime now = LocalDateTime.now();
        items.removeIf(f -> f.isExpired(now));
        table.refresh(); // re-render "time left"
    }

    /** Applies a live update pushed by the server to the list without reloading it. */
    public void applyUpdate(FoodItem updated) {
        int selectedId = selectedId();
        boolean reservable = updated.getStatus() == FoodStatus.AVAILABLE
                && updated.getAvailableQuantity() > 0 && !updated.isExpired(LocalDateTime.now());
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).getId() == updated.getId()) {
                if (reservable) {
                    items.set(i, updated);
                } else {
                    items.remove(i);
                }
                reselect(selectedId);
                statusLabel.setText(items.size() + " item(s) available");
                return;
            }
        }
        if (reservable) {
            items.add(updated);
            statusLabel.setText(items.size() + " item(s) available");
        }
    }

    private int selectedId() {
        FoodItem sel = table.getSelectionModel().getSelectedItem();
        return sel == null ? -1 : sel.getId();
    }

    private void reselect(int id) {
        if (id < 0) {
            return;
        }
        for (FoodItem f : table.getItems()) {
            if (f.getId() == id) {
                table.getSelectionModel().select(f);
                return;
            }
        }
    }

    private void reserveSelected() {
        FoodItem item = table.getSelectionModel().getSelectedItem();
        if (item == null) {
            return;
        }
        int qty = quantitySpinner.getValue();
        busy.set(true);
        statusLabel.setText("Reserving...");
        Fx.handle(client.reserve(item.getId(), qty), (Reservation r) -> {
            busy.set(false);
            statusLabel.setText("Reserved " + r.getQuantity() + " x " + r.getFoodName());
            Fx.showInfo("Reservation confirmed",
                    r.getQuantity() + " x " + r.getFoodName() + " at " + r.getCafeteria()
                            + "\n\nYour pickup code:  " + r.getPickupCode()
                            + "\n\nShow this code at the counter. Please pick up your food before it expires ("
                            + Fx.formatDateTime(item.getExpiresAt()) + ").");
        }, err -> {
            busy.set(false);
            statusLabel.setText("");
            Fx.showError("Reservation failed", err);
            refresh();
        });
    }
}
