package com.campusfood.client.view;

import com.campusfood.client.net.FoodClient;
import com.campusfood.model.SharingStats;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import javafx.util.StringConverter;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shows the total amount of food shared, with KPI cards and two charts. It is
 * updated live whenever the server pushes new statistics.
 */
public class StatisticsPane extends ScrollPane implements Refreshable {

    private final FoodClient client;
    private final Label sharedValue = new Label("-");
    private final Label kgValue = new Label("-");
    private final Label co2Value = new Label("-");
    private final Label reservationsValue = new Label("-");
    private final Label collectedValue = new Label("-");
    private final Label availableValue = new Label("-");
    private final Label wastedValue = new Label("-");
    private final PieChart categoryChart = new PieChart();
    private final BarChart<String, Number> cafeteriaChart;
    private final NumberAxis portionsAxis = new NumberAxis();

    public StatisticsPane(FoodClient client) {
        this.client = client;

        GridPane cards = new GridPane();
        cards.setHgap(14);
        cards.setVgap(14);
        cards.add(card("Total portions shared", sharedValue, "big"), 0, 0, 1, 2);
        cards.add(card("Food saved from waste", kgValue, null), 1, 0);
        cards.add(card("CO₂e emissions avoided", co2Value, null), 2, 0);
        cards.add(card("Reservations", reservationsValue, null), 3, 0);
        cards.add(card("Portions picked up", collectedValue, null), 1, 1);
        cards.add(card("Portions available now", availableValue, null), 2, 1);
        cards.add(card("Portions expired unclaimed", wastedValue, null), 3, 1);
        // four equal columns that shrink with the window instead of forcing a horizontal scroll bar
        for (int i = 0; i < 4; i++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(25);
            column.setHgrow(Priority.ALWAYS);
            cards.getColumnConstraints().add(column);
        }

        categoryChart.setTitle("Shared portions by category");
        categoryChart.setLegendVisible(false);
        categoryChart.setPrefHeight(320);

        CategoryAxis x = new CategoryAxis();
        NumberAxis y = portionsAxis;
        y.setLabel("Portions");
        y.setMinorTickVisible(false);
        // portions are whole numbers: fixed integer ticks instead of "2,5" / "12,5"
        y.setAutoRanging(false);
        y.setLowerBound(0);
        y.setUpperBound(5);
        y.setTickUnit(1);
        y.setTickLabelFormatter(new StringConverter<>() {
            @Override
            public String toString(Number n) {
                return String.valueOf(n.intValue());
            }

            @Override
            public Number fromString(String text) {
                return Integer.valueOf(text.trim());
            }
        });
        cafeteriaChart = new BarChart<>(x, y);
        cafeteriaChart.setTitle("Shared portions by cafeteria");
        cafeteriaChart.setLegendVisible(false);
        cafeteriaChart.setAnimated(false);
        cafeteriaChart.setPrefHeight(320);

        categoryChart.setMinWidth(0);
        cafeteriaChart.setMinWidth(0);
        HBox charts = new HBox(16, categoryChart, cafeteriaChart);
        HBox.setHgrow(categoryChart, Priority.ALWAYS);
        HBox.setHgrow(cafeteriaChart, Priority.ALWAYS);

        Label note = Fx.hint("Food saved is estimated from average portion weights per category; "
                + "CO₂e uses " + SharingStats.CO2_KG_PER_KG_FOOD
                + " kg CO₂e per kg of wasted food. The numbers update live.");

        VBox content = new VBox(18, Fx.title("How much food did the campus share?"), cards, charts, note);
        content.setPadding(new Insets(18));
        setContent(content);
        setFitToWidth(true);
    }

    private static VBox card(String caption, Label value, String extraStyle) {
        value.getStyleClass().add("kpi-value");
        if (extraStyle != null) {
            value.getStyleClass().add("kpi-" + extraStyle);
        }
        Label c = new Label(caption);
        c.getStyleClass().add("kpi-caption");
        c.setWrapText(true);
        c.setMinHeight(Region.USE_PREF_SIZE);
        VBox box = new VBox(4, value, c);
        box.getStyleClass().add("kpi-card");
        box.setMaxHeight(Double.MAX_VALUE);
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    @Override
    public void refresh() {
        Fx.handle(client.getStats(), this::update, err -> { });
    }

    /** Must be called on the JavaFX thread. */
    public void update(SharingStats s) {
        sharedValue.setText(String.valueOf(s.getTotalPortionsShared()));
        // the UI is in English: always "2.7 kg", also on a computer with a Turkish locale
        kgValue.setText(String.format(Locale.ROOT, "%.1f kg", s.getFoodSavedKg()));
        co2Value.setText(String.format(Locale.ROOT, "%.1f kg", s.getCo2SavedKg()));
        reservationsValue.setText(String.valueOf(s.getTotalReservations()));
        collectedValue.setText(String.valueOf(s.getPortionsCollected()));
        availableValue.setText(String.valueOf(s.getAvailablePortions()));
        wastedValue.setText(String.valueOf(s.getExpiredPortions()));

        updatePie(s.getPortionsByCategory());

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        for (Map.Entry<String, Integer> e : s.getPortionsByCafeteria().entrySet()) {
            series.getData().add(new XYChart.Data<>(e.getKey(), e.getValue()));
        }
        int max = s.getPortionsByCafeteria().values().stream().mapToInt(Integer::intValue).max().orElse(0);
        int step = Math.max(1, (int) Math.ceil(max / 8.0)); // about 8 ticks at most
        portionsAxis.setTickUnit(step);
        portionsAxis.setUpperBound(Math.max(5, (max / step + 1) * step));
        cafeteriaChart.getData().setAll(List.of(series));
    }

    /**
     * Updates the slices in place. Creating new {@code PieChart.Data} objects on every
     * update triggers a JavaFX bug: PieChart only positions the labels when their
     * computed layout differs from the previous one, so when the numbers did not change
     * (e.g. after "mark as collected") the new labels stayed in the top-left corner.
     * Existing slices keep their already positioned label; a changed number of slices
     * always gives a new layout, so new labels are positioned too.
     */
    private void updatePie(Map<String, Integer> portionsByCategory) {
        ObservableList<PieChart.Data> slices = categoryChart.getData();
        int i = 0;
        for (Map.Entry<String, Integer> e : portionsByCategory.entrySet()) {
            String name = e.getKey() + " (" + e.getValue() + ")";
            if (i < slices.size()) {
                PieChart.Data slice = slices.get(i);
                if (!slice.getName().equals(name)) {
                    slice.setName(name);
                }
                if (slice.getPieValue() != e.getValue()) {
                    slice.setPieValue(e.getValue());
                }
            } else {
                slices.add(new PieChart.Data(name, e.getValue()));
            }
            i++;
        }
        if (i < slices.size()) {
            slices.remove(i, slices.size());
        }
    }
}
