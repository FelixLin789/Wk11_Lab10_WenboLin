CREATE DATABASE IF NOT EXISTS campus_atm_db;
USE campus_atm_db;

DROP TABLE IF EXISTS transactions;
DROP TABLE IF EXISTS accounts;

CREATE TABLE accounts (
                          account_id INT PRIMARY KEY AUTO_INCREMENT,
                          account_number VARCHAR(20) NOT NULL UNIQUE,
                          customer_name VARCHAR(100) NOT NULL,
                          pin_hash VARCHAR(255) NOT NULL,
                          balance DECIMAL(12,2) NOT NULL DEFAULT 0.00,
                          created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE transactions (
                              transaction_id BIGINT PRIMARY KEY AUTO_INCREMENT,
                              account_id INT NOT NULL,
                              transaction_type VARCHAR(20) NOT NULL,
                              amount DECIMAL(12,2) NOT NULL,
                              balance_after DECIMAL(12,2) NOT NULL,
                              transaction_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                              FOREIGN KEY (account_id) REFERENCES accounts(account_id)
);


INSERT INTO accounts (account_number, customer_name, pin_hash, balance) VALUES
('10010001', 'Alex Rivera',  SHA2('1234', 256), 1000.00),
('10010002', 'Maya Lin',     SHA2('5678', 256),  500.00),
('10010003', 'Jordan Patel', SHA2('2468', 256),  250.00);

INSERT INTO transactions (account_id, transaction_type, amount, balance_after) VALUES
(1, 'DEPOSIT', 1000.00, 1000.00),
(2, 'DEPOSIT',  500.00,  500.00),
(3, 'DEPOSIT',  250.00,  250.00);