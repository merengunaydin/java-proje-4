package com.campusfood.client.view;

import com.campusfood.client.CampusFoodApp;
import com.campusfood.client.net.FoodClient;
import com.campusfood.model.CafeteriaStaff;
import com.campusfood.model.FoodItem;
import com.campusfood.network.ServerEvent;
import javafx.scene.control.Tab;

import java.util.List;

/** Main screen of cafeteria staff: publish food, manage items, hand out reservations. */
public class StaffDashboard extends DashboardView {

    private final CafeteriaStaff staff;
    private ManageFoodPane managePane;
    private StaffReservationsPane reservationsPane;

    public StaffDashboard(CampusFoodApp app, FoodClient client, CafeteriaStaff staff) {
        super(app, client, staff);
        this.staff = staff;
    }

    @Override
    public String getTitle() {
        return "Cafeteria Staff";
    }

    @Override
    protected List<Tab> createTabs() {
        AddFoodPane addPane = new AddFoodPane(client, staff.getCafeteriaName());
        managePane = register(new ManageFoodPane(client));
        reservationsPane = register(new StaffReservationsPane(client));
        return List.of(new Tab("Add Food", addPane), new Tab("Our Food Items", managePane),
                new Tab("Reservations", reservationsPane));
    }

    @Override
    protected void onServerEvent(ServerEvent event) {
        switch (event.getType()) {
            case FOOD_ADDED:
            case FOOD_UPDATED:
                if (event.getData() instanceof FoodItem
                        && ((FoodItem) event.getData()).getCafeteria().equalsIgnoreCase(staff.getCafeteriaName())) {
                    managePane.refresh();
                }
                break;
            case RESERVATIONS_CHANGED:
                reservationsPane.refresh();
                managePane.refresh();
                break;
            default:
                break;
        }
    }
}
