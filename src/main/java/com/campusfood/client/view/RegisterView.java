package com.campusfood.client.view;

import com.campusfood.client.CampusFoodApp;
import com.campusfood.exception.ValidationException;
import com.campusfood.model.Role;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Screen for creating a new student or staff account. */
public class RegisterView extends BaseView {

    private ComboBox<Role> roleBox;
    private TextField fullNameField;
    private TextField usernameField;
    private PasswordField passwordField;
    private PasswordField confirmField;
    private TextField studentNumberField;
    private ComboBox<String> cafeteriaBox;
    private PasswordField staffCodeField;
    private Button createButton;
    private ProgressIndicator progress;
    private Label errorLabel;

    public RegisterView(CampusFoodApp app) {
        super(app);
    }

    @Override
    public String getTitle() {
        return "Create account";
    }

    @Override
    protected Parent createContent() {
        roleBox = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        roleBox.setValue(Role.STUDENT);
        roleBox.setMaxWidth(Double.MAX_VALUE);
        fullNameField = new TextField();
        usernameField = new TextField();
        passwordField = new PasswordField();
        confirmField = new PasswordField();
        studentNumberField = new TextField();
        studentNumberField.setPromptText("e.g. 22010001");
        cafeteriaBox = new ComboBox<>(FXCollections.observableArrayList(
                "Main Cafeteria", "Engineering Cafeteria", "Medical Faculty Cafeteria", "Library Cafe"));
        cafeteriaBox.setEditable(true);
        cafeteriaBox.setMaxWidth(Double.MAX_VALUE);
        staffCodeField = new PasswordField();
        staffCodeField.setPromptText("Given by the campus administration");

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        ColumnConstraints c1 = new ColumnConstraints(130);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(c1, c2);
        int row = 0;
        grid.addRow(row++, new Label("I am a"), roleBox);
        grid.addRow(row++, new Label("Full name"), fullNameField);
        grid.addRow(row++, new Label("Username"), usernameField);
        grid.addRow(row++, new Label("Password"), passwordField);
        grid.addRow(row++, new Label("Repeat password"), confirmField);
        Label studentLabel = new Label("Student number");
        grid.addRow(row++, studentLabel, studentNumberField);
        Label cafeteriaLabel = new Label("Cafeteria");
        grid.addRow(row++, cafeteriaLabel, cafeteriaBox);
        Label codeLabel = new Label("Staff code");
        grid.addRow(row, codeLabel, staffCodeField);

        Runnable updateRoleFields = () -> {
            boolean student = roleBox.getValue() == Role.STUDENT;
            setShown(student, studentLabel, studentNumberField);
            setShown(!student, cafeteriaLabel, cafeteriaBox, codeLabel, staffCodeField);
        };
        roleBox.valueProperty().addListener((obs, o, n) -> updateRoleFields.run());
        updateRoleFields.run();

        createButton = new Button("Create account");
        createButton.getStyleClass().add("primary");
        createButton.setDefaultButton(true);
        createButton.setOnAction(e -> register());
        Button backButton = new Button("Back to login");
        backButton.setOnAction(e -> app.showLogin(null));
        progress = new ProgressIndicator();
        progress.setPrefSize(22, 22);
        progress.setVisible(false);
        HBox buttons = new HBox(10, createButton, backButton, progress);
        buttons.setAlignment(Pos.CENTER_LEFT);

        errorLabel = new Label();
        errorLabel.getStyleClass().add("error-text");
        errorLabel.setWrapText(true);

        Label title = new Label("Create an account");
        title.getStyleClass().add("app-title");
        VBox card = new VBox(14, title, grid, buttons, errorLabel);
        card.getStyleClass().add("card");
        card.setMaxWidth(520);
        card.setPadding(new Insets(28));
        card.setMaxHeight(Region.USE_PREF_SIZE);
        StackPane root = new StackPane(card);
        root.getStyleClass().add("login-background");
        return root;
    }

    private static void setShown(boolean shown, Node... nodes) {
        for (Node n : nodes) {
            n.setVisible(shown);
            n.setManaged(shown);
        }
    }

    private void register() {
        Role role = roleBox.getValue();
        String fullName;
        String username;
        String password;
        String studentNumber = null;
        String cafeteria = null;
        String staffCode = null;
        try {
            fullName = FormValidator.requireText(fullNameField.getText(), "Full name", 2, 60);
            username = FormValidator.requirePattern(usernameField.getText(), "[A-Za-z0-9_.]{3,20}",
                    "Username must be 3-20 characters (letters, digits, _ or .)");
            password = passwordField.getText();
            if (password.length() < 6) {
                throw new ValidationException("Password must be at least 6 characters");
            }
            if (!password.equals(confirmField.getText())) {
                throw new ValidationException("Passwords do not match");
            }
            if (role == Role.STUDENT) {
                studentNumber = FormValidator.requirePattern(studentNumberField.getText(), "\\d{6,12}",
                        "Student number must contain 6-12 digits");
            } else {
                cafeteria = FormValidator.requireText(cafeteriaBox.getEditor().getText(), "Cafeteria", 2, 60);
                staffCode = FormValidator.requireText(staffCodeField.getText(), "Staff code", 1, 40);
            }
        } catch (ValidationException ex) {
            errorLabel.setText(ex.getMessage());
            return;
        }

        String sn = studentNumber;
        String caf = cafeteria;
        String code = staffCode;
        setBusy(true);
        app.connect(client -> Fx.handle(client.register(username, password, fullName, role, sn, caf, code),
                user -> {
                    client.close();
                    Fx.showInfo("Account created", "Welcome, " + user.getFullName() + "! You can log in now.");
                    app.showLogin(username);
                },
                error -> {
                    client.close();
                    fail(error);
                }), this::fail);
    }

    private void fail(String message) {
        setBusy(false);
        errorLabel.setText(message);
    }

    private void setBusy(boolean busy) {
        createButton.setDisable(busy);
        progress.setVisible(busy);
        if (busy) {
            errorLabel.setText("");
        }
    }
}
