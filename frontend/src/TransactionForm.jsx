import React, { useRef, useState } from "react";

import {
    ArrowDownLeft,
    ArrowUpRight,
    ArrowLeftRight,
    ArrowRight,
    IndianRupee,
    CheckCircle2,
    AlertCircle,
    LoaderCircle,
    RefreshCw,
    X
} from "lucide-react";

const operations = [
    {
        id: "DEPOSIT",
        label: "Deposit",
        icon: ArrowDownLeft,
        className: "operation-deposit"
    },
    {
        id: "WITHDRAWAL",
        label: "Withdrawal",
        icon: ArrowUpRight,
        className: "operation-withdrawal"
    },
    {
        id: "TRANSFER",
        label: "Transfer",
        icon: ArrowLeftRight,
        className: "operation-transfer"
    }
];

const responseCodes = new Map([
    ["SUCCESS", 200],
    ["INVALID", 400],
    ["DUPLICATE", 409],
    ["REJECTED", 422],
    ["FAILED", 500],
    ["BUSY", 503],
    ["UNCONFIRMED", 503]
]);

const quickAmounts = [100, 500, 1000, 5000];

const rupees = new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
});

export default function TransactionForm({
    accounts,
    onCompleted,
    onNotify
}) {
    const [type, setType] = useState("DEPOSIT");
    const [source, setSource] = useState("");
    const [destination, setDestination] = useState("");
    const [amount, setAmount] = useState("");
    const [sending, setSending] = useState(false);
    const [result, setResult] = useState(null);

    const inFlight = useRef(false);
    const pendingRequest = useRef(null);
    const confirmationDialog = useRef(null);

    // Display transaction feedback and trigger a toast notification.
    function displayResult(data) {
        setResult(data);
        onNotify?.(data);
    }

    const needsSource = type !== "DEPOSIT";
    const needsDestination = type !== "WITHDRAWAL";

    const retrying = pendingRequest.current !== null;

    const activeAccounts = accounts.filter(
        (account) => account.status === "ACTIVE"
    );

    const selectedOperation = operations.find(
        (operation) => operation.id === type
    );

    const hasRequiredAccounts =
        activeAccounts.length >= (type === "TRANSFER" ? 2 : 1);

    function handleOperationChange(operation) {
        if (sending || retrying || operation === type) {
            return;
        }

        setType(operation);
        setSource("");
        setDestination("");
        setAmount("");
        setResult(null);
    }

    function handleQuickAmount(value) {
        setAmount(value.toFixed(2));
        setResult(null);
    }

    function accountOptions(excludedAccount = "") {
        return activeAccounts
            .filter(
                (account) =>
                    String(account.accountId) !== excludedAccount
            )
            .map((account) => (
                <option
                    key={account.accountId}
                    value={account.accountId}
                >
                    Account {account.accountId}
                </option>
            ));
    }

    function validateSelection() {
        const isActiveAccount = (accountId) =>
            activeAccounts.some(
                (account) =>
                    String(account.accountId) === accountId
            );

        if (needsSource && !isActiveAccount(source)) {
            return "Please select an active source account.";
        }

        if (needsDestination && !isActiveAccount(destination)) {
            return "Please select an active destination account.";
        }

        if (type === "TRANSFER" && source === destination) {
            return "Choose two different accounts for a transfer.";
        }

        if (!/^\d+(?:\.\d{1,2})?$/.test(amount)
                || Number(amount) <= 0) {
            return "Enter a positive amount with up to two decimal places.";
        }

        return null;
    }

    function handleReview(event) {
        event.preventDefault();

        if (inFlight.current) {
            return;
        }

        // Retry the original request with its original transaction ID.
        if (pendingRequest.current) {
            submitTransaction();
            return;
        }

        const validationError = validateSelection();

        if (validationError) {
            displayResult({
                status: "INVALID",
                message: validationError
            });
            return;
        }

        setResult(null);
        confirmationDialog.current.showModal();
    }

    function handleConfirm() {
        if (inFlight.current) {
            return;
        }

        const validationError = validateSelection();

        confirmationDialog.current.close();

        if (validationError) {
            setResult({
                status: "INVALID",
                message: validationError
            });
            return;
        }

        submitTransaction();
    }

    async function submitTransaction() {
        if (inFlight.current) {
            return;
        }

        if (!pendingRequest.current) {
            pendingRequest.current = {
                transactionId: crypto.randomUUID(),
                type,
                sourceAccountId: needsSource
                    ? Number(source)
                    : null,
                destinationAccountId: needsDestination
                    ? Number(destination)
                    : null,
                amount
            };
        }

        const request = pendingRequest.current;

        inFlight.current = true;
        setSending(true);
        setResult(null);

        let data;
        try {
            const response = await fetch("/api/transactions", {
                method: "POST",
                headers: {
                    "Content-Type": "application/json"
                },
                body: JSON.stringify(request)
            });

            const data = await response.json();

            // Spring can reject the body before it can read a transaction ID.
            const invalidWithoutId =
                response.status === 400 &&
                data?.status === "INVALID" &&
                data.transactionId == null;

            if (
                responseCodes.get(data?.status) !== response.status ||
                (!invalidWithoutId && data.transactionId !== request.transactionId) ||
                typeof data.message !== "string" ||
                !data.message.trim()
            ) {
                throw new Error("Unexpected transaction response");
            }
        } catch {
            displayResult({
                transactionId: request.transactionId,
                status: "UNCONFIRMED",
                message:
                    "Could not confirm the outcome. Retry using the same transaction ID."
            });
            return;
        } finally {
            inFlight.current = false;
            setSending(false);
        }

        if (!["BUSY", "UNCONFIRMED"].includes(data.status)) {
            pendingRequest.current = null;
            if (data.status !== "INVALID") {
                setAmount("");
            }
        }

        displayResult(data);

        if (["SUCCESS", "REJECTED", "DUPLICATE"].includes(data.status)) {
            onCompleted?.();
        }
    }

    return (
        <section
            className="transaction-section"
            aria-labelledby="transaction-heading"
        >
            <div className="transaction-section-header">
                <h2 id="transaction-heading">
                    Make a Transaction
                </h2>
            </div>

            <form
                className="transaction-form"
                onSubmit={handleReview}
            >
                <fieldset
                    className="transaction-fieldset"
                    disabled={sending || retrying}
                >
                    <legend>Choose a transaction type</legend>

                    {/* Operation selection */}
                    <div className="operation-grid">

                        {operations.map((operation) => {
                            const Icon = operation.icon;
                            const isSelected = type === operation.id;

                            return (
                                <button
                                    key={operation.id}
                                    type="button"
                                    className={`operation-button ${
                                        operation.className
                                    } ${isSelected ? "selected" : ""}`}
                                    aria-pressed={isSelected}
                                    onClick={() =>
                                        handleOperationChange(operation.id)
                                    }
                                >
                                    <span className="operation-icon">
                                        <Icon
                                            size={24}
                                            aria-hidden="true"
                                        />
                                    </span>

                                    <span className="operation-name">
                                        {operation.label}
                                    </span>

                                    {isSelected && (
                                        <CheckCircle2
                                            className="operation-check"
                                            size={18}
                                            aria-hidden="true"
                                        />
                                    )}
                                </button>
                            );
                        })}

                    </div>

                    {/* Account selection */}
                    <div className="transaction-account-grid">

                        {needsSource && (
                            <label className="transaction-field">
                                From account

                                <select
                                    required
                                    value={source}
                                    onChange={(event) => {
                                        const selected = event.target.value;

                                        setSource(selected);

                                        if (selected === destination) {
                                            setDestination("");
                                        }

                                        setResult(null);
                                    }}
                                >
                                    <option value="">
                                        Select source account
                                    </option>

                                    {accountOptions()}
                                </select>
                            </label>
                        )}

                        {needsDestination && (
                            <label className="transaction-field">
                                To account

                                <select
                                    required
                                    value={destination}
                                    onChange={(event) => {
                                        setDestination(event.target.value);
                                        setResult(null);
                                    }}
                                >
                                    <option value="">
                                        Select destination account
                                    </option>

                                    {accountOptions(
                                        type === "TRANSFER" ? source : ""
                                    )}
                                </select>
                            </label>
                        )}

                    </div>

                    {/* Amount input */}
                    <div className="transaction-amount-group">

                        <label htmlFor="transaction-amount">
                            Enter amount
                        </label>

                        <div className="amount-input-wrapper">

                            <IndianRupee
                                size={22}
                                className="amount-currency-icon"
                                aria-hidden="true"
                            />

                            <input
                                id="transaction-amount"
                                required
                                type="number"
                                inputMode="decimal"
                                placeholder="0.00"
                                min="0.01"
                                max="9999999999999.99"
                                step="0.01"
                                value={amount}
                                onChange={(event) => {
                                    setAmount(event.target.value);
                                    setResult(null);
                                }}
                            />

                        </div>

                        {/* Quick amount buttons */}
                        <div className="quick-amounts">

                            {quickAmounts.map((value) => (
                                <button
                                    key={value}
                                    type="button"
                                    className={`quick-amount-button ${
                                        Number(amount) === value
                                            ? "selected"
                                            : ""
                                    }`}
                                    onClick={() => handleQuickAmount(value)}
                                >
                                    ₹{value.toLocaleString("en-IN")}
                                </button>
                            ))}

                        </div>

                    </div>

                </fieldset>

                {!hasRequiredAccounts && !retrying && (
                    <p role="alert">
                        {type === "TRANSFER"
                            ? "Two active accounts are required for a transfer."
                            : "An active account is required."}
                    </p>
                )}

                {/* Submit button */}
                <button
                    type="submit"
                    className="transaction-submit"
                    disabled={
                        sending || (!retrying && !hasRequiredAccounts)
                    }
                >
                    {sending ? (
                        <>
                            <LoaderCircle
                                size={20}
                                className="transaction-spinner"
                                aria-hidden="true"
                            />

                            Processing...
                        </>
                    ) : retrying ? (
                        <>
                            <RefreshCw size={20} aria-hidden="true" />

                            Retry same request
                        </>
                    ) : (
                        <>
                            Review {selectedOperation.label}

                            <ArrowRight size={20} aria-hidden="true" />
                        </>
                    )}
                </button>

            </form>

            {/* Transaction result */}
            {result && (
                <div
                    role="status"
                    className={`transaction-result ${
                        result.status === "SUCCESS"
                            ? "result-success"
                            : result.status === "UNCONFIRMED" ||
                              result.status === "BUSY" ||
                              result.status === "DUPLICATE"
                                ? "result-warning"
                                : "result-error"
                    }`}
                >
                    {result.status === "SUCCESS" ? (
                        <CheckCircle2 size={24} aria-hidden="true" />
                    ) : (
                        <AlertCircle size={24} aria-hidden="true" />
                    )}

                    <div className="transaction-result-content">

                        <strong>{result.status}</strong>

                        <p>{result.message}</p>

                        {result.transactionId && (
                            <span className="transaction-reference">
                                Transaction ID: {result.transactionId}
                            </span>
                        )}

                    </div>
                </div>
            )}

            {/* Transaction confirmation popup */}
            <dialog
                ref={confirmationDialog}
                className="confirmation-dialog"
                aria-labelledby="confirmation-title"
            >
                <div className="confirmation-header">

                    <h2 id="confirmation-title">
                        Confirm Transaction
                    </h2>

                    <button
                        type="button"
                        className="confirmation-close"
                        aria-label="Close confirmation"
                        onClick={() => confirmationDialog.current.close()}
                    >
                        <X size={22} aria-hidden="true" />
                    </button>

                </div>

                <div className="confirmation-body">

                    <p>Review your transaction details before confirming.</p>

                    <div className="confirmation-amount">
                        {rupees.format(Number(amount))}
                    </div>

                    <div className="confirmation-row">
                        <span>Transaction type</span>
                        <strong>{selectedOperation.label}</strong>
                    </div>

                    {needsSource && (
                        <div className="confirmation-row">
                            <span>From account</span>
                            <strong>Account {source}</strong>
                        </div>
                    )}

                    {needsDestination && (
                        <div className="confirmation-row">
                            <span>To account</span>
                            <strong>Account {destination}</strong>
                        </div>
                    )}

                </div>

                <div className="confirmation-actions">

                    <button
                        type="button"
                        className="confirmation-cancel"
                        onClick={() => confirmationDialog.current.close()}
                    >
                        Cancel
                    </button>

                    <button
                        type="button"
                        className="confirmation-submit"
                        onClick={handleConfirm}
                        disabled={sending}
                    >
                        Confirm {selectedOperation.label}
                    </button>

                </div>

            </dialog>

        </section>
    );
}