package com.campusfood.client.view;

import com.campusfood.model.Reservation;
import com.campusfood.model.ReservationStatus;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/** Table of reservations used by both the student and the staff screens. */
public class ReservationTable extends TableView<Reservation> {

    /**
     * @param forStaff staff see the student's name, students see the cafeteria
     */
    public ReservationTable(boolean forStaff) {
        TableColumn<Reservation, Integer> id = Fx.column("#", Reservation::getId, 50);
        TableColumn<Reservation, String> food = Fx.column("Food", Reservation::getFoodName, 170);
        TableColumn<Reservation, String> who = forStaff
                ? Fx.column("Student", Reservation::getStudentName, 150)
                : Fx.column("Cafeteria", Reservation::getCafeteria, 160);
        TableColumn<Reservation, Integer> qty = Fx.column("Portions", Reservation::getQuantity, 75);
        TableColumn<Reservation, String> code = Fx.column("Pickup code", Reservation::getPickupCode, 100);
        TableColumn<Reservation, LocalDateTime> time =
                Fx.column("Reserved", Reservation::getReservedAt, Fx::formatDateTime, 130);
        TableColumn<Reservation, ReservationStatus> status = Fx.column("Status", Reservation::getStatus, 150);
        status.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(ReservationStatus s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || s == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    Label badge = new Label(s.getDisplayName());
                    badge.getStyleClass().addAll("badge", "badge-" + s.name().toLowerCase(Locale.ROOT));
                    setGraphic(badge);
                    setText(null);
                }
            }
        });
        getColumns().addAll(List.of(id, food, who, qty, code, time, status));
        setColumnResizePolicy(CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        setPlaceholder(new Label("No reservations yet"));
    }
}
