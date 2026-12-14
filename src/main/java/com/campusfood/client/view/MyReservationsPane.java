package com.campusfood.client.view;

import com.campusfood.client.net.FoodClient;
import com.campusfood.model.Reservation;
import com.campusfood.model.ReservationStatus;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.List;

/** Student tab: the student's own reservations, with cancel. */
public class MyReservationsPane extends VBox implements Refreshable {

    private final FoodClient client;
    private final ReservationTable table = new ReservationTable(false);
    private final Label summary = new Label();

    public MyReservationsPane(FoodClient client) {
        this.client = client;
        setSpacing(12);
        setPadding(new Insets(16));

        Button cancel = new Button("Cancel reservation");
        cancel.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        cancel.setOnAction(e -> cancelSelected());
        Button refresh = new Button("Refresh");
        refresh.setOnAction(e -> refresh());
        summary.getStyleClass().add("hint");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox actions = new HBox(10, cancel, refresh, spacer, summary);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().addAll(Fx.title("My reservations"),
                Fx.hint("Show the pickup code at the cafeteria counter. If you cannot come, "
                        + "cancel the reservation so somebody else can have the food."),
                table, actions);
    }

    @Override
    public void refresh() {
        Fx.handle(client.myReservations(), this::show, err -> summary.setText("Could not load: " + err));
    }

    private void show(List<Reservation> list) {
        table.getItems().setAll(list);
        int portions = list.stream().filter(r -> r.getStatus().countsAsShared())
                .mapToInt(Reservation::getQuantity).sum();
        long waiting = list.stream().filter(r -> r.getStatus() == ReservationStatus.ACTIVE).count();
        summary.setText(waiting + " waiting for pickup  |  you saved " + portions + " portion(s) from waste");
    }

    private void cancelSelected() {
        Reservation r = table.getSelectionModel().getSelectedItem();
        if (r == null) {
            return;
        }
        if (r.getStatus() != ReservationStatus.ACTIVE) {
            Fx.showError("Cannot cancel", "Only reservations that are waiting for pickup can be cancelled.");
            return;
        }
        if (!Fx.confirm("Cancel reservation?", r.getQuantity() + " x " + r.getFoodName()
                + " will be offered to other students again.")) {
            return;
        }
        Fx.handle(client.cancelReservation(r.getId()), x -> refresh(),
                err -> Fx.showError("Cancel failed", err));
    }
}
