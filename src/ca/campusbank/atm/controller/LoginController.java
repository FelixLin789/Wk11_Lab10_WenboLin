package ca.campusbank.atm.controller;

import ca.campusbank.atm.model.Account;
import ca.campusbank.atm.service.AtmService;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.function.Consumer;

public class LoginController {
    private final AtmService atmService;
    private final Consumer<Account> onLoginSuccess;

    private final TextField accountField = new TextField();
    private final PasswordField pinField = new PasswordField();
    private final Button loginButton = new Button("Login");
    private final ProgressIndicator progress = new ProgressIndicator();
    private final Label statusLabel = new Label();

    public LoginController(AtmService atmService, Consumer<Account> onLoginSuccess) {
        this.atmService = atmService;
        this.onLoginSuccess = onLoginSuccess;
    }

    public Parent createView() {
        accountField.setPromptText("Account Number");
        pinField.setPromptText("PIN");
        pinField.setOnAction(e -> handleLogin());
        loginButton.setOnAction(e -> handleLogin());

        progress.setPrefSize(20, 20);
        progress.setVisible(false);
        statusLabel.setWrapText(true);

        HBox statusRow = new HBox(8, progress, statusLabel);

        VBox root = new VBox(10,
                new Label("Campus Bank ATM Login"),
                new Label("Account Number:"), accountField,
                new Label("PIN:"), pinField,
                loginButton,
                statusRow
        );
        root.setPadding(new Insets(20));
        return root;
    }

    private void handleLogin() {
        String accountNumber = accountField.getText();
        String pin = pinField.getText();

        if (accountNumber == null || accountNumber.isBlank() || pin == null || pin.isBlank()) {
            statusLabel.setText("Failed: Please enter both account number and PIN.");
            return;
        }

        setBusy(true, "Processing...");

        Task<Account> task = new Task<>() {
            @Override
            protected Account call() throws Exception {
                return atmService.login(accountNumber, pin);
            }
        };

        task.setOnSucceeded(e -> {
            setBusy(false, "Successful");
            pinField.clear();
            onLoginSuccess.accept(task.getValue());
        });

        task.setOnFailed(e -> {
            Throwable ex = task.getException();
            String msg = (ex instanceof SQLException)
                    ? "Database unavailable. Please check MySQL."
                    : (ex != null ? ex.getMessage() : "Login failed.");
            setBusy(false, "Failed: " + msg);
        });

        Thread worker = new Thread(task, "login-worker");
        worker.setDaemon(true);
        worker.start();
    }

    private void setBusy(boolean busy, String status) {
        loginButton.setDisable(busy);
        accountField.setDisable(busy);
        pinField.setDisable(busy);
        progress.setVisible(busy);
        statusLabel.setText(status);
    }
}