package ca.campusbank.atm.service;

import ca.campusbank.atm.dao.AccountDao;
import ca.campusbank.atm.dao.DatabaseConnection;
import ca.campusbank.atm.dao.TransactionDao;
import ca.campusbank.atm.model.Account;
import ca.campusbank.atm.model.BankTransaction;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public class AtmService {
    private final AccountDao accountDao = new AccountDao();
    private final TransactionDao transactionDao = new TransactionDao();

    public Account login(String accountNumber, String pin) throws SQLException {
        if (accountNumber == null || accountNumber.isBlank() || pin == null || pin.isBlank()) {
            throw new IllegalArgumentException("Please enter both account number and PIN.");
        }
        String hashedPin = hashPin(pin.trim());
        Account account = accountDao.findByAccountNumberAndPinHash(accountNumber.trim(), hashedPin);
        if (account == null) {
            throw new IllegalArgumentException("Invalid account number or PIN.");
        }
        return account;
    }

    public Account refreshAccount(int accountId) throws SQLException {
        Account account = accountDao.findById(accountId);
        if (account == null) {
            throw new IllegalStateException("Account not found.");
        }
        return account;
    }

    public List<BankTransaction> getTransactionHistory(int accountId) throws SQLException {
        return transactionDao.findByAccountId(accountId);
    }

    public BigDecimal deposit(int accountId, BigDecimal amount) throws SQLException {
        BigDecimal validatedAmount = validatePositiveAmount(amount);
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                BigDecimal currentBalance = accountDao.lockAndGetBalance(conn, accountId);
                if (currentBalance == null) {
                    throw new IllegalStateException("Account not found.");
                }
                BigDecimal newBalance = currentBalance.add(validatedAmount).setScale(2, RoundingMode.HALF_UP);
                accountDao.updateBalance(conn, accountId, newBalance);
                transactionDao.insertTransaction(conn, accountId, "DEPOSIT", validatedAmount, newBalance);
                conn.commit();
                return newBalance;
            } catch (Exception e) {
                rollbackQuietly(conn);
                throw e;
            }
        }
    }

    public BigDecimal withdraw(int accountId, BigDecimal amount) throws SQLException {
        return withdraw(accountId, amount, 0);
    }

    public BigDecimal withdraw(int accountId, BigDecimal amount, long simulatedDelayMs) throws SQLException {
        BigDecimal validatedAmount = validatePositiveAmount(amount);
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                BigDecimal currentBalance = accountDao.lockAndGetBalance(conn, accountId);
                if (currentBalance == null) {
                    throw new IllegalStateException("Account not found.");
                }
                if (simulatedDelayMs > 0) {
                    try {
                        Thread.sleep(simulatedDelayMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Transaction interrupted.");
                    }
                }
                if (currentBalance.compareTo(validatedAmount) < 0) {
                    throw new IllegalArgumentException(
                            "Insufficient funds. Available balance: $" + currentBalance.setScale(2, RoundingMode.HALF_UP)
                    );
                }
                BigDecimal newBalance = currentBalance.subtract(validatedAmount).setScale(2, RoundingMode.HALF_UP);
                accountDao.updateBalance(conn, accountId, newBalance);
                transactionDao.insertTransaction(conn, accountId, "WITHDRAWAL", validatedAmount, newBalance);
                conn.commit();
                return newBalance;
            } catch (Exception e) {
                rollbackQuietly(conn);
                throw e;
            }
        }
    }

    public static BigDecimal parseAmount(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new IllegalArgumentException("Please enter an amount.");
        }
        String trimmed = rawText.trim();
        BigDecimal value;
        try {
            value = new BigDecimal(trimmed);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid amount format. Please enter a valid number.");
        }
        return validatePositiveAmount(value);
    }

    private static BigDecimal validatePositiveAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be greater than 0.");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Amount cannot have more than two decimal places.");
        }
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    public static String hashPin(String rawPin) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] encoded = digest.digest(rawPin.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : encoded) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available.", e);
        }
    }

    private void rollbackQuietly(Connection conn) {
        try {
            conn.rollback();
        } catch (SQLException ignored) {
        }
    }
}