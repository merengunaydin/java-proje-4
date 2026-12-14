package com.campusfood.client.view;

import com.campusfood.client.CampusFoodApp;
import com.campusfood.client.net.FoodClient;
import com.campusfood.model.FoodItem;
import com.campusfood.model.Student;
import com.campusfood.network.ServerEvent;
import javafx.scene.control.Tab;

import java.util.List;

/** Main screen of a student: browse food, reserve, manage own reservations. */
public class StudentDashboard extends DashboardView {

    private AvailableFoodPane availablePane;
    private MyReservationsPane reservationsPane;

    public StudentDashboard(CampusFoodApp app, FoodClient client, Student student) {
        super(app, client, student);
    }

    @Override
    public String getTitle() {
        return "Student";
    }

    @Override
    protected List<Tab> createTabs() {
        availablePane = register(new AvailableFoodPane(client));
        reservationsPane = register(new MyReservationsPane(client));
        return List.of(new Tab("Available Food", availablePane), new Tab("My Reservations", reservationsPane));
    }

    @Override
    protected void onServerEvent(ServerEvent event) {
        switch (event.getType()) {
            case FOOD_ADDED:
            case FOOD_UPDATED:
                if (event.getData() instanceof FoodItem) {
                    availablePane.applyUpdate((FoodItem) event.getData());
                }
                break;
            case RESERVATIONS_CHANGED:
                reservationsPane.refresh();
                break;
            default:
                break;
        }
    }
}
