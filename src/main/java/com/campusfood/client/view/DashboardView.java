package com.campusfood.client.view;

import com.campusfood.client.CampusFoodApp;
import com.campusfood.client.net.FoodClient;
import com.campusfood.model.SharingStats;
import com.campusfood.model.User;
import com.campusfood.network.EventType;
import com.campusfood.network.ServerEvent;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Abstract main screen shared by students and staff: header, tabs, a live activity
 * feed fed by server push events, and the statistics tab. Subclasses only provide
 * their own tabs ({@link #createTabs()}) and react to events ({@link #onServerEvent}).
 */
public abstract class DashboardView extends BaseView {

    private static final DateTimeFormatter FEED_TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int FEED_SIZE = 100;

    protected final FoodClient client;
    protected final User user;
    protected final StatisticsPane statisticsPane;

    private final List<Refreshable> refreshables = new ArrayList<>();
    private final ObservableList<String> feed = FXCollections.observableArrayList();
    private final Consumer<ServerEvent> eventListener = e -> Platform.runLater(() -> dispatch(e));
    private Timeline ticker;
    private Label connectionLabel;

    protected DashboardView(CampusFoodApp app, FoodClient client, User user) {
        super(app);
        this.client = client;
        this.user = user;
        this.statisticsPane = new StatisticsPane(client);
    }

    /** @return the role-specific tabs (the statistics tab is added automatically) */
    protected abstract List<Tab> createTabs();

    /** Called on the JavaFX thread for every event the server pushes. */
    protected abstract void onServerEvent(ServerEvent event);

    /** Registers a pane so it is refreshed on show and ticked every 30 seconds. */
    protected <T extends Refreshable> T register(T pane) {
        refreshables.add(pane);
        return pane;
    }

    @Override
    protected Parent createContent() {
        BorderPane root = new BorderPane();
        root.setTop(createHeader());

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(createTabs());
        tabs.getTabs().add(new Tab("Statistics", statisticsPane));
        register(statisticsPane);
        root.setCenter(tabs);
        root.setRight(createFeed());
        return root;
    }

    private Parent createHeader() {
        Label title = new Label("Campus Food Sharing");
        title.getStyleClass().add("header-title");
        Label who = new Label(user.getFullName() + "  |  " + user.getRole().getDisplayName()
                + "  |  " + user.getDisplayInfo());
        who.getStyleClass().add("header-user");
        connectionLabel = new Label("Connected to " + client.getServerAddress());
        connectionLabel.getStyleClass().add("connection-ok");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button logout = new Button("Log out");
        logout.setOnAction(e -> app.logout());
        VBox left = new VBox(2, title, who);
        HBox header = new HBox(16, left, spacer, connectionLabel, logout);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(12, 18, 12, 18));
        header.getStyleClass().add("header");
        return header;
    }

    private Parent createFeed() {
        ListView<String> list = new ListView<>(feed);
        list.setPlaceholder(new Label("Live updates appear here"));
        list.getStyleClass().add("feed");
        VBox.setVgrow(list, Priority.ALWAYS);
        VBox box = new VBox(8, Fx.title("Live updates"), list);
        box.setPadding(new Insets(12));
        box.setPrefWidth(270);
        box.getStyleClass().add("feed-box");
        return box;
    }

    protected void addToFeed(String text) {
        feed.add(0, java.time.LocalTime.now().format(FEED_TIME) + "  " + text);
        if (feed.size() > FEED_SIZE) {
            feed.remove(FEED_SIZE, feed.size());
        }
    }

    private void dispatch(ServerEvent event) {
        if (event.getType() == EventType.STATS_UPDATED && event.getData() instanceof SharingStats) {
            statisticsPane.update((SharingStats) event.getData());
        }
        if (event.getMessage() != null) {
            addToFeed(event.getMessage());
        }
        onServerEvent(event);
    }

    @Override
    public void onShow() {
        client.addEventListener(eventListener);
        client.addDisconnectListener(() -> Platform.runLater(() -> {
            if (ticker != null) {
                connectionLabel.setText("Disconnected");
                connectionLabel.getStyleClass().setAll("connection-lost");
                Fx.showError("Connection lost", "The connection to the server was lost. Please log in again.");
                app.connectionLost();
            }
        }));
        refreshables.forEach(Refreshable::refresh);
        // JavaFX animation timer: runs on the FX thread every 30 s
        ticker = new Timeline(new KeyFrame(Duration.seconds(30), e -> refreshables.forEach(Refreshable::tick)));
        ticker.setCycleCount(Timeline.INDEFINITE);
        ticker.play();
        addToFeed("Logged in as " + user.getUsername());
    }

    @Override
    public void onHide() {
        client.removeEventListener(eventListener);
        if (ticker != null) {
            ticker.stop();
            ticker = null;
        }
    }
}
