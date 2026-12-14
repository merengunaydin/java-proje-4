package com.campusfood.server;

import com.campusfood.exception.CampusFoodException;
import com.campusfood.model.FoodCategory;
import com.campusfood.model.Role;
import com.campusfood.model.User;
import com.campusfood.server.db.DatabaseManager;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.logging.Logger;

/**
 * Fills an empty database with demo accounts and food so the system can be shown
 * right after the first start.
 * <pre>
 *   staff:    mainstaff / staff123   (Main Cafeteria)
 *             engstaff  / staff123   (Engineering Cafeteria)
 *   students: student1  / student123
 *             student2  / student123
 * </pre>
 */
public final class DemoDataSeeder {

    private static final Logger LOG = Logger.getLogger(DemoDataSeeder.class.getName());

    private DemoDataSeeder() {
    }

    public static void seedIfEmpty(DatabaseManager db, FoodService service, String staffCode)
            throws SQLException, CampusFoodException {
        if (db.countUsers() > 0) {
            return;
        }
        LOG.info("Empty database: creating demo data");
        User main = service.register("mainstaff", "staff123", "Ayse Yilmaz", Role.STAFF,
                null, "Main Cafeteria", staffCode);
        User eng = service.register("engstaff", "staff123", "Mehmet Demir", Role.STAFF,
                null, "Engineering Cafeteria", staffCode);
        service.register("student1", "student123", "Ali Kaya", Role.STUDENT, "22010001", null, null);
        service.register("student2", "student123", "Zeynep Arslan", Role.STUDENT, "22010002", null, null);

        LocalDateTime now = LocalDateTime.now();
        service.addFood(main, "Lentil Soup", "Fresh from lunch service, bring your own bowl if you can",
                FoodCategory.SOUP, 20, now.plusHours(3));
        service.addFood(main, "Chicken with Rice", "Leftover lunch portions", FoodCategory.MAIN_DISH,
                12, now.plusHours(2));
        service.addFood(main, "Simit", "Baked this morning", FoodCategory.BAKERY, 30, now.plusHours(6));
        service.addFood(eng, "Vegetable Wrap", "Packed, vegetarian", FoodCategory.SANDWICH, 10,
                now.plusMinutes(90));
        service.addFood(eng, "Rice Pudding", "Sutlac, in cups", FoodCategory.DESSERT, 15, now.plusHours(4));
        service.addFood(eng, "Apples", "Seasonal fruit", FoodCategory.FRUIT, 25, now.plusHours(8));
    }
}
