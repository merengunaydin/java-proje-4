package com.campusfood.client.view;

import com.campusfood.client.CampusFoodApp;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** First screen: connect to the server and log in. */
public class LoginView extends BaseView {

    private final String prefilledUsername;

    private TextField usernameField;
    private PasswordField passwordField;
    private TextField hostField;
    private TextField portField;
    private Button loginButton;
    private ProgressIndicator progress;
    private Label errorLabel;

    public LoginView(CampusFoodApp app, String prefilledUsername) {
        super(app);
        this.prefilledUsername = prefilledUsername;
    }

    @Override
    public String getTitle() {
        return "Login";
    }

    @Override
    protected Parent createContent() {
        Label title = new Label("Campus Food Sharing");
        title.getStyleClass().add("app-title");
        Label subtitle = new Label("Unused cafeteria food for students, instead of the bin.");
        subtitle.getStyleClass().add("subtitle");

        usernameField = new TextField(prefilledUsername == null ? "" : prefilledUsername);
        usernameField.setPromptText("Username");
        passwordField = new PasswordField();
        passwordField.setPromptText("Password");

        hostField = new TextField(app.getServerHost());
        portField = new TextField(String.valueOf(app.getServerPort()));
        portField.setPrefColumnCount(6);
        GridPane serverGrid = new GridPane();
        serverGrid.setHgap(8);
        serverGrid.setVgap(8);
        serverGrid.addRow(0, new Label("Host"), hostField);
        serverGrid.addRow(1, new Label("Port"), portField);
        TitledPane serverPane = new TitledPane("Server settings", serverGrid);
        serverPane.setExpanded(false);

        loginButton = new Button("Log in");
        loginButton.setDefaultButton(true);
        loginButton.getStyleClass().add("primary");
        loginButton.setMaxWidth(Double.MAX_VALUE);
        loginButton.setOnAction(e -> login());

        progress = new ProgressIndicator();
        progress.setPrefSize(22, 22);
        progress.setVisible(false);

        errorLabel = new Label();
        errorLabel.getStyleClass().add("error-text");
        errorLabel.setWrapText(true);

        Hyperlink registerLink = new Hyperlink("No account yet? Create one");
        registerLink.setOnAction(e -> app.showRegister());

        Label demo = Fx.hint("Demo accounts:  student1 / student123   |   mainstaff / staff123");

        HBox buttonRow = new HBox(10, loginButton, progress);
        buttonRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(loginButton, Priority.ALWAYS);

        VBox card = new VBox(12, title, subtitle, new Label("Username"), usernameField,
                new Label("Password"), passwordField, serverPane, buttonRow, errorLabel, registerLink, demo);
        card.getStyleClass().add("card");
        card.setMaxWidth(400);
        card.setPadding(new Insets(28));
        card.setMaxHeight(Region.USE_PREF_SIZE);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("login-background");
        return root;
    }

    @Override
    public void onShow() {
        if (usernameField.getText().isEmpty()) {
            usernameField.requestFocus();
        } else {
            passwordField.requestFocus();
        }
    }

    private void login() {
        String username = usernameField.getText().trim();
        String password = passwordField.getText();
        if (username.isEmpty() || password.isEmpty()) {
            errorLabel.setText("Please enter username and password");
            return;
        }
        try {
            int port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) {
                throw new NumberFormatException();
            }
            app.setServerPort(port);
        } catch (NumberFormatException ex) {
            errorLabel.setText("Port must be a number between 1 and 65535");
            return;
        }
        app.setServerHost(hostField.getText().trim().isEmpty() ? "localhost" : hostField.getText().trim());

        setBusy(true);
        app.connect(client -> Fx.handle(client.login(username, password),
                user -> app.onLoggedIn(client, user),
                error -> {
                    client.close();
                    fail(error);
                }), this::fail);
    }

    private void fail(String message) {
        setBusy(false);
        errorLabel.setText(message);
        passwordField.selectAll();
        passwordField.requestFocus();
    }

    private void setBusy(boolean busy) {
        loginButton.setDisable(busy);
        progress.setVisible(busy);
        if (busy) {
            errorLabel.setText("");
        }
    }
}
