package com.campusfood.client;

import com.campusfood.CommandLineOptions;
import com.campusfood.client.net.FoodClient;
import com.campusfood.client.view.Fx;
import com.campusfood.client.view.BaseView;
import com.campusfood.client.view.LoginView;
import com.campusfood.client.view.RegisterView;
import com.campusfood.client.view.StaffDashboard;
import com.campusfood.client.view.StudentDashboard;
import com.campusfood.model.CafeteriaStaff;
import com.campusfood.model.Student;
import com.campusfood.model.User;
import com.campusfood.network.NetworkConfig;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.util.function.Consumer;

/**
 * JavaFX entry point of the client. Owns the single window and switches between
 * screens (login, register, student dashboard, staff dashboard).
 * <p>
 * Several clients can run at the same time, on the same or on different computers;
 * start the server first, then any number of clients.
 */
public class CampusFoodApp extends Application {

    private Stage stage;
    private Scene scene;
    private BaseView currentView;
    private FoodClient client;

    private String serverHost = NetworkConfig.DEFAULT_HOST;
    private int serverPort = NetworkConfig.DEFAULT_PORT;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        // optional: --host 192.168.1.20 --port 5555 (or --host=... --port=...)
        try {
            CommandLineOptions options = CommandLineOptions.parse(
                    getParameters().getRaw().toArray(new String[0]), "host", "port");
            serverHost = options.get("host", serverHost);
            serverPort = options.getInt("port", serverPort, 1, 65535);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            System.err.println("Usage: java -jar campus-food.jar client [--host localhost] [--port 5555]");
            Fx.showError("Invalid command line", e.getMessage());
            Platform.exit();
            return;
        }
        stage.setMinWidth(960);
        stage.setMinHeight(640);
        showLogin(null);
        stage.show();
    }

    public void showLogin(String prefilledUsername) {
        setView(new LoginView(this, prefilledUsername));
    }

    public void showRegister() {
        setView(new RegisterView(this));
    }

    /**
     * Opens a connection in a background JavaFX {@link Task} so that the window does
     * not freeze while the client waits for the server.
     */
    public void connect(Consumer<FoodClient> onConnected, Consumer<String> onError) {
        String host = serverHost;
        int port = serverPort;
        Task<FoodClient> task = new Task<>() {
            @Override
            protected FoodClient call() throws Exception {
                return FoodClient.connect(host, port);
            }
        };
        task.setOnSucceeded(e -> onConnected.accept(task.getValue()));
        task.setOnFailed(e -> onError.accept("Cannot reach the server at " + host + ":" + port
                + " (" + FoodClient.connectionFailureReason(task.getException()) + ")"));
        Thread t = new Thread(task, "connect-task");
        t.setDaemon(true);
        t.start();
    }

    /** Polymorphic choice of the dashboard according to the type of the user. */
    public void onLoggedIn(FoodClient client, User user) {
        this.client = client;
        if (user instanceof Student) {
            setView(new StudentDashboard(this, client, (Student) user));
        } else if (user instanceof CafeteriaStaff) {
            setView(new StaffDashboard(this, client, (CafeteriaStaff) user));
        } else {
            throw new IllegalStateException("Unknown user type " + user.getClass());
        }
    }

    public void logout() {
        FoodClient c = client;
        client = null;
        if (c != null) {
            c.logout().whenComplete((v, e) -> c.close());
        }
        showLogin(null);
    }

    /** Called when the server connection dropped unexpectedly. */
    public void connectionLost() {
        if (client != null) {
            client.close();
            client = null;
        }
        showLogin(null);
    }

    private void setView(BaseView view) {
        if (currentView != null) {
            currentView.onHide();
        }
        currentView = view;
        if (scene == null) {
            scene = new Scene(view.getRoot(), 1180, 760);
            scene.getStylesheets().add(CampusFoodApp.class.getResource("styles.css").toExternalForm());
            stage.setScene(scene);
        } else {
            scene.setRoot(view.getRoot());
        }
        stage.setTitle("Campus Food Sharing - " + view.getTitle());
        view.onShow();
    }

    @Override
    public void stop() {
        if (client != null) {
            client.close();
        }
    }

    public String getServerHost() {
        return serverHost;
    }

    public void setServerHost(String serverHost) {
        this.serverHost = serverHost;
    }

    public int getServerPort() {
        return serverPort;
    }

    public void setServerPort(int serverPort) {
        this.serverPort = serverPort;
    }

    public static void main(String[] args) {
        launch(args);
    }
}
