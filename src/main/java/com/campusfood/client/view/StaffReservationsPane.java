package com.campusfood.client.view;

import com.campusfood.client.net.FoodClient;
import com.campusfood.model.Reservation;
import com.campusfood.model.ReservationStatus;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import java.util.Locale;

/** Staff tab: reservations for this cafeteria; hand out food and mark it collected. */
public class StaffReservationsPane extends VBox implements Refreshable {

    private final FoodClient client;
    private final ObservableList<Reservation> all = FXCollections.observableArrayList();
    private final FilteredList<Reservation> filtered = new FilteredList<>(all);
    private final ReservationTable table = new ReservationTable(true);
    private final TextField codeField = new TextField();
    private final CheckBox activeOnly = new CheckBox("Only waiting for pickup");
    private final Label summary = new Label();

    public StaffReservationsPane(FoodClient client) {
        this.client = client;
        setSpacing(12);
        setPadding(new Insets(16));

        codeField.setPromptText("Type pickup code...");
        codeField.textProperty().addListener((o, a, b) -> applyFilter());
        activeOnly.setSelected(true);
        activeOnly.selectedProperty().addListener((o, a, b) -> applyFilter());
        HBox filters = new HBox(12, codeField, activeOnly);
        filters.setAlignment(Pos.CENTER_LEFT);

        table.setItems(filtered);
        Button collected = new Button("Mark as collected");
        collected.getStyleClass().add("primary");
        collected.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        collected.setOnAction(e -> markSelected());
        Button refresh = new Button("Refresh");
        refresh.setOnAction(e -> refresh());
        summary.getStyleClass().add("hint");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox actions = new HBox(10, collected, refresh, spacer, summary);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().addAll(Fx.title("Reservations at our cafeteria"),
                Fx.hint("When a student shows a pickup code, find it here, hand out the food and mark it as collected."),
                filters, table, actions);
        applyFilter();
    }

    private void applyFilter() {
        String code = codeField.getText() == null ? "" : codeField.getText().trim().toUpperCase(Locale.ROOT);
        boolean onlyActive = activeOnly.isSelected();
        filtered.setPredicate(r -> (!onlyActive || r.getStatus() == ReservationStatus.ACTIVE)
                && (code.isEmpty() || r.getPickupCode().startsWith(code)));
        if (filtered.size() == 1) {
            table.getSelectionModel().select(0);
        }
    }

    @Override
    public void refresh() {
        Fx.handle(client.cafeteriaReservations(), list -> {
            all.setAll(list);
            long waiting = list.stream().filter(r -> r.getStatus() == ReservationStatus.ACTIVE).count();
            summary.setText(waiting + " waiting for pickup  |  " + list.size() + " in total");
        }, err -> summary.setText("Could not load: " + err));
    }

    private void markSelected() {
        Reservation r = table.getSelectionModel().getSelectedItem();
        if (r.getStatus() != ReservationStatus.ACTIVE) {
            Fx.showError("Not possible", "This reservation is already " + r.getStatus().getDisplayName());
            return;
        }
        Fx.handle(client.markCollected(r.getId()), x -> {
            codeField.clear();
            refresh();
        }, err -> Fx.showError("Could not update", err));
    }
}
