package com.campusfood.client.view;

import com.campusfood.client.net.FoodClient;
import com.campusfood.model.FoodCategory;
import com.campusfood.model.FoodItem;
import com.campusfood.model.FoodStatus;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/** Staff tab: all items of the staff member's cafeteria; update quantity or remove. */
public class ManageFoodPane extends VBox implements Refreshable {

    private final FoodClient client;
    private final TableView<FoodItem> table = new TableView<>();
    private final Spinner<Integer> quantitySpinner = new Spinner<>(0, 500, 0);
    private final Label summary = new Label();

    public ManageFoodPane(FoodClient client) {
        this.client = client;
        setSpacing(12);
        setPadding(new Insets(16));

        TableColumn<FoodItem, Integer> id = Fx.column("#", FoodItem::getId, 50);
        TableColumn<FoodItem, String> name = Fx.column("Food", FoodItem::getName, 170);
        TableColumn<FoodItem, FoodCategory> cat = Fx.column("Category", FoodItem::getCategory, 100);
        TableColumn<FoodItem, Integer> avail = Fx.column("Available", FoodItem::getAvailableQuantity, 80);
        TableColumn<FoodItem, Integer> reserved = Fx.column("Reserved", FoodItem::getReservedQuantity, 80);
        TableColumn<FoodItem, Integer> total = Fx.column("Total offered", FoodItem::getTotalQuantity, 100);
        TableColumn<FoodItem, LocalDateTime> exp = Fx.column("Expires", FoodItem::getExpiresAt, Fx::formatDateTime, 130);
        TableColumn<FoodItem, LocalDateTime> left = Fx.column("Time left", FoodItem::getExpiresAt, Fx::formatTimeLeft, 95);
        TableColumn<FoodItem, FoodStatus> status = Fx.column("Status", FoodItem::getStatus, 110);
        status.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(FoodStatus s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || s == null) {
                    setGraphic(null);
                } else {
                    Label badge = new Label(s.getDisplayName());
                    badge.getStyleClass().addAll("badge", "badge-" + s.name().toLowerCase(Locale.ROOT));
                    setGraphic(badge);
                }
                setText(null);
            }
        });
        table.getColumns().addAll(List.of(id, name, cat, avail, reserved, total, exp, left, status));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("Nothing shared yet. Use the 'Add Food' tab."));
        table.getSelectionModel().selectedItemProperty().addListener((o, a, item) -> {
            if (item != null) {
                quantitySpinner.getValueFactory().setValue(item.getAvailableQuantity());
            }
        });

        quantitySpinner.setEditable(true);
        quantitySpinner.setPrefWidth(100);
        Button update = new Button("Set available portions");
        update.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        update.setOnAction(e -> updateSelected());
        Button remove = new Button("Remove item");
        remove.getStyleClass().add("danger");
        remove.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        remove.setOnAction(e -> removeSelected());
        Button refresh = new Button("Refresh");
        refresh.setOnAction(e -> refresh());
        Label portionsLabel = new Label("Portions:");
        // buttons keep their full text; the summary goes to its own line when space runs out
        for (Region r : List.of(portionsLabel, quantitySpinner, update, remove, refresh)) {
            r.setMinWidth(Region.USE_PREF_SIZE);
        }
        summary.getStyleClass().add("hint");
        summary.setWrapText(true);
        HBox buttons = new HBox(10, portionsLabel, quantitySpinner, update, remove, refresh);
        buttons.setAlignment(Pos.CENTER_LEFT);
        FlowPane actions = new FlowPane(16, 8, buttons, summary);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().addAll(Fx.title("Our food items"),
                Fx.hint("Update the number of portions when you add more food or when some was used up."),
                table, actions);
    }

    @Override
    public void refresh() {
        Fx.handle(client.myFoodItems(), list -> {
            int selected = table.getSelectionModel().getSelectedItem() == null
                    ? -1 : table.getSelectionModel().getSelectedItem().getId();
            table.getItems().setAll(list);
            table.getItems().stream().filter(f -> f.getId() == selected).findFirst()
                    .ifPresent(f -> table.getSelectionModel().select(f));
            int active = (int) list.stream().filter(f -> f.getStatus() == FoodStatus.AVAILABLE).count();
            int shared = list.stream().mapToInt(FoodItem::getReservedQuantity).sum();
            summary.setText(active + " active item(s)  |  " + shared + " portion(s) reserved by students");
        }, err -> summary.setText("Could not load: " + err));
    }

    @Override
    public void tick() {
        table.refresh();
    }

    private void updateSelected() {
        FoodItem item = table.getSelectionModel().getSelectedItem();
        int qty;
        try {
            qty = Integer.parseInt(quantitySpinner.getEditor().getText().trim());
        } catch (NumberFormatException e) {
            Fx.showError("Invalid quantity", "Please enter a whole number");
            return;
        }
        Fx.handle(client.updateQuantity(item.getId(), qty), x -> refresh(),
                err -> Fx.showError("Update failed", err));
    }

    private void removeSelected() {
        FoodItem item = table.getSelectionModel().getSelectedItem();
        if (!Fx.confirm("Remove '" + item.getName() + "'?",
                "Students will no longer see this item. Existing reservations stay valid.")) {
            return;
        }
        Fx.handle(client.removeFood(item.getId()), x -> refresh(),
                err -> Fx.showError("Remove failed", err));
    }
}
