package ca.campusbank.atm.controller;

import ca.campusbank.atm.model.Account;
import ca.campusbank.atm.model.BankTransaction;
import ca.campusbank.atm.service.AtmService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CountDownLatch;

public class DashboardController {
    private final AtmService atmService;
    private final Account currentAccount;
    private final Runnable onLogout;

    private final Label balanceLabel = new Label();
    private final TextField amountField = new TextField();
    private final Button depositButton = new Button("Deposit");
    private final Button withdrawButton = new Button("Withdraw");
    private final Button refreshButton = new Button("Refresh Balance");
    private final Button historyButton = new Button("Transaction History");
    private final Button logoutButton = new Button("Logout");
    private final Button concurrencyButton = new Button("Concurrency Test");
    private record ConcurrencyReport(String text, BigDecimal finalBalance) {}
    private final ProgressIndicator progress = new ProgressIndicator();
    private final Label statusLabel = new Label("Ready");

    private final ObservableList<BankTransaction> transactions = FXCollections.observableArrayList();
    private final TableView<BankTransaction> historyTable = new TableView<>(transactions);

    public DashboardController(AtmService atmService, Account currentAccount, Runnable onLogout) {
        this.atmService = atmService;
        this.currentAccount = currentAccount;
        this.onLogout = onLogout;
    }

    public Parent createView() {
        Label userLabel = new Label("Customer: " + currentAccount.getCustomerName()
                + " | Account: " + currentAccount.getMaskedAccountNumber());
        updateBalanceLabel(currentAccount.getBalance());

        amountField.setPromptText("Amount (e.g. 50.00)");
        depositButton.setOnAction(e -> handleTransaction(true));
        withdrawButton.setOnAction(e -> handleTransaction(false));
        refreshButton.setOnAction(e -> loadBalance());
        historyButton.setOnAction(e -> loadHistory());
        logoutButton.setOnAction(e -> onLogout.run());
        concurrencyButton.setOnAction(e -> runConcurrencyTest());

        HBox actionRow = new HBox(8, amountField, depositButton, withdrawButton, refreshButton, historyButton, concurrencyButton, logoutButton);

        progress.setPrefSize(20, 20);
        progress.setVisible(false);
        statusLabel.setWrapText(true);
        HBox statusRow = new HBox(8, progress, statusLabel);

        setupTable();

        VBox root = new VBox(12, userLabel, balanceLabel, actionRow, statusRow, historyTable);
        VBox.setVgrow(historyTable, Priority.ALWAYS);
        root.setPadding(new Insets(16));

        loadHistory();
        return root;
    }

    private void setupTable() {
        TableColumn<BankTransaction, String> idCol = new TableColumn<>("Transaction ID");
        idCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getTransactionId())));

        TableColumn<BankTransaction, String> timeCol = new TableColumn<>("Date/Time");
        timeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFormattedTime()));

        TableColumn<BankTransaction, String> typeCol = new TableColumn<>("Type");
        typeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getTransactionType()));

        TableColumn<BankTransaction, String> amountCol = new TableColumn<>("Amount");
        amountCol.setCellValueFactory(c -> new SimpleStringProperty("$" + format(c.getValue().getAmount())));

        TableColumn<BankTransaction, String> afterCol = new TableColumn<>("Resulting Balance");
        afterCol.setCellValueFactory(c -> new SimpleStringProperty("$" + format(c.getValue().getBalanceAfter())));

        historyTable.getColumns().setAll(idCol, timeCol, typeCol, amountCol, afterCol);
        historyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    }

    private void handleTransaction(boolean isDeposit) {
        BigDecimal amount;
        try {
            amount = AtmService.parseAmount(amountField.getText());
        } catch (IllegalArgumentException ex) {
            statusLabel.setText("Failed: " + ex.getMessage());
            return;
        }

        String op = isDeposit ? "Deposit" : "Withdrawal";
        setBusy(true, "Processing: " + op + "...");

        Task<BigDecimal> task = new Task<>() {
            @Override
            protected BigDecimal call() throws Exception {
                return isDeposit
                        ? atmService.deposit(currentAccount.getAccountId(), amount)
                        : atmService.withdraw(currentAccount.getAccountId(), amount);
            }
        };

        task.setOnSucceeded(e -> {
            BigDecimal newBalance = task.getValue();
            currentAccount.setBalance(newBalance);
            updateBalanceLabel(newBalance);
            amountField.clear();
            setBusy(false, "Successful: " + op + " of $" + format(amount));
            loadHistory();
        });

        task.setOnFailed(e -> setBusy(false, "Failed: " + getErrorMessage(task.getException())));

        startWorker(task, "tx-worker");
    }

    private void loadBalance() {
        setBusy(true, "Processing: Refreshing balance...");
        Task<Account> task = new Task<>() {
            @Override
            protected Account call() throws Exception {
                return atmService.refreshAccount(currentAccount.getAccountId());
            }
        };

        task.setOnSucceeded(e -> {
            BigDecimal latest = task.getValue().getBalance();
            currentAccount.setBalance(latest);
            updateBalanceLabel(latest);
            setBusy(false, "Successful: Balance refreshed.");
        });

        task.setOnFailed(e -> setBusy(false, "Failed: " + getErrorMessage(task.getException())));

        startWorker(task, "balance-worker");
    }

    private void loadHistory() {
        setBusy(true, "Processing: Loading transaction history...");
        Task<List<BankTransaction>> task = new Task<>() {
            @Override
            protected List<BankTransaction> call() throws Exception {
                return atmService.getTransactionHistory(currentAccount.getAccountId());
            }
        };

        task.setOnSucceeded(e -> {
            transactions.setAll(task.getValue());
            setBusy(false, "Successful: Transaction history loaded.");
        });

        task.setOnFailed(e -> setBusy(false, "Failed: " + getErrorMessage(task.getException())));

        startWorker(task, "history-worker");
    }

    private void runConcurrencyTest() {
        BigDecimal amount;
        try {
            amount = AtmService.parseAmount(amountField.getText());
        } catch (IllegalArgumentException ex) {
            statusLabel.setText("Failed: " + ex.getMessage());
            return;
        }

        int accountId = currentAccount.getAccountId();
        setBusy(true, "Processing: ATM-A and ATM-B are withdrawing at the same time...");

        Task<ConcurrencyReport> task = new Task<>() {
            @Override
            protected ConcurrencyReport call() throws Exception {
                BigDecimal startBalance = atmService.refreshAccount(accountId).getBalance();

                String[] results = new String[2];
                CountDownLatch startSignal = new CountDownLatch(1);
                Thread atmA = new Thread(() -> results[0] = tryWithdraw(accountId, amount, startSignal), "ATM-A");
                Thread atmB = new Thread(() -> results[1] = tryWithdraw(accountId, amount, startSignal), "ATM-B");
                atmA.start();
                atmB.start();
                startSignal.countDown();   // release both ATMs at the same moment
                atmA.join();
                atmB.join();

                BigDecimal finalBalance = atmService.refreshAccount(accountId).getBalance();
                String text = "Starting balance: $" + format(startBalance) + "\n"
                        + "Attempted: 2 x $" + format(amount)
                        + " = $" + format(amount.multiply(BigDecimal.TWO)) + "\n"
                        + results[0] + "\n"
                        + results[1] + "\n"
                        + "Final balance: $" + format(finalBalance);
                return new ConcurrencyReport(text, finalBalance);
            }
        };

        task.setOnSucceeded(e -> {
            ConcurrencyReport report = task.getValue();
            currentAccount.setBalance(report.finalBalance());
            updateBalanceLabel(report.finalBalance());
            amountField.clear();
            setBusy(false, "Successful: Concurrency test finished.");
            System.out.println(report.text());

            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("Concurrency Test Result");
            alert.setHeaderText("Two ATMs withdrew from the same account at the same time");
            alert.setContentText(report.text());
            alert.show();

            loadHistory();
        });

        task.setOnFailed(e -> setBusy(false, "Failed: " + getErrorMessage(task.getException())));

        startWorker(task, "concurrency-test");
    }

    private String tryWithdraw(int accountId, BigDecimal amount, CountDownLatch startSignal) {
        String atm = Thread.currentThread().getName();
        try {
            startSignal.await();
            // 2-second delay inside the locked transaction makes the overlap visible
            BigDecimal after = atmService.withdraw(accountId, amount, 2000);
            return atm + ": SUCCESS, balance after = $" + format(after);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return atm + ": FAILED - interrupted";
        } catch (Exception ex) {
            return atm + ": FAILED - " + ex.getMessage();
        }
    }

    private void setBusy(boolean busy, String status) {
        depositButton.setDisable(busy);
        withdrawButton.setDisable(busy);
        refreshButton.setDisable(busy);
        historyButton.setDisable(busy);
        progress.setVisible(busy);
        statusLabel.setText(status);
        concurrencyButton.setDisable(busy);
    }

    private void updateBalanceLabel(BigDecimal balance) {
        balanceLabel.setText("Balance: $" + format(balance));
    }

    private String format(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private String getErrorMessage(Throwable ex) {
        if (ex instanceof SQLException) {
            return "Database unavailable. Please check MySQL.";
        }
        return (ex != null && ex.getMessage() != null) ? ex.getMessage() : "Operation failed.";
    }

    private void startWorker(Task<?> task, String name) {
        Thread worker = new Thread(task, name);
        worker.setDaemon(true);
        worker.start();
    }
}