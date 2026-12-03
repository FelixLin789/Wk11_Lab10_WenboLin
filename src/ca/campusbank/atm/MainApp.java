package ca.campusbank.atm;

import ca.campusbank.atm.controller.DashboardController;
import ca.campusbank.atm.controller.LoginController;
import ca.campusbank.atm.model.Account;
import ca.campusbank.atm.service.AtmService;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class MainApp extends Application {
    private final AtmService atmService = new AtmService();
    private Stage primaryStage;

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;
        stage.setTitle("Campus Bank ATM Simulator");
        showLoginView();
        stage.show();
    }

    private void showLoginView() {
        LoginController loginController = new LoginController(atmService, this::showDashboardView);
        Scene scene = new Scene(loginController.createView(), 520, 440);
        primaryStage.setScene(scene);
        primaryStage.centerOnScreen();
    }

    private void showDashboardView(Account account) {
        DashboardController dashboardController = new DashboardController(atmService, account, this::showLoginView);
        Scene scene = new Scene(dashboardController.createView(), 1000, 600);
        primaryStage.setScene(scene);
        primaryStage.centerOnScreen();
    }

    public static void main(String[] args) {
        launch(args);
    }
}