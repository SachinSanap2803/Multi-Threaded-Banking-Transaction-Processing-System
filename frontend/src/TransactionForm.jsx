import React, { useRef, useState } from "react";

export default function TransactionForm({ accounts, onCompleted }) {
    const [type, setType] = useState("DEPOSIT");
    const [source, setSource] = useState("");
    const [destination, setDestination] = useState("");
    const [amount, setAmount] = useState("");
    const [sending, setSending] = useState(false);
    const [result, setResult] = useState(null);

    const inFlight = useRef(false);
    const pendingRequest = useRef(null);

    const needsSource = type !== "DEPOSIT";
    const needsDestination = type !== "WITHDRAWAL";
    const retrying = pendingRequest.current !== null;
    const activeAccounts = accounts.filter((account) => account.status === "ACTIVE");

    async function handleSubmit(event) {
        event.preventDefault();
        if (inFlight.current) return;

        if (!pendingRequest.current) {
            if (type === "TRANSFER" && source === destination) {
                setResult({ message: "Choose two different accounts for a transfer." });
                return;
            }

            pendingRequest.current = {
                transactionId: crypto.randomUUID(),
                type,
                sourceAccountId: needsSource ? Number(source) : null,
                destinationAccountId: needsDestination ? Number(destination) : null,
                amount
            };
        }

        const request = pendingRequest.current;
        inFlight.current = true;
        setSending(true);
        setResult(null);

        try {
            const response = await fetch("/api/transactions", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(request)
            });

            const data = await response.json();

            if (data.transactionId !== request.transactionId || !data.status) {
                throw new Error("Unexpected transaction response");
            }

            setResult(data);

            if (["SUCCESS", "REJECTED", "INVALID", "FAILED", "DUPLICATE"].includes(data.status)) {
                pendingRequest.current = null;
                setAmount("");
            }

            if (["SUCCESS", "REJECTED", "DUPLICATE"].includes(data.status)) {
                onCompleted?.();
            }
        } catch {
            setResult({
                transactionId: request.transactionId,
                status: "UNCONFIRMED",
                message: "Could not confirm the outcome. Retry using the same transaction ID."
            });
        } finally {
            inFlight.current = false;
            setSending(false);
        }
    }

    function accountOptions() {
        return activeAccounts.map((account) => (
            <option key={account.accountId} value={account.accountId}>
                Account {account.accountId}
            </option>
        ));
    }

    return (
        <section aria-labelledby="transaction-heading">
            <h2 id="transaction-heading">Make a transaction</h2>

            <form onSubmit={handleSubmit}>
                <fieldset disabled={sending || retrying}>
                    <legend>Transaction details</legend>

                    <label>
                        Operation
                        <select
                            value={type}
                            onChange={(event) => {
                                setType(event.target.value);
                                setResult(null);
                            }}
                        >
                            <option value="DEPOSIT">Deposit</option>
                            <option value="WITHDRAWAL">Withdrawal</option>
                            <option value="TRANSFER">Transfer</option>
                        </select>
                    </label>

                    {needsSource && (
                        <label>
                            From account
                            <select required value={source}
                                    onChange={(event) => setSource(event.target.value)}>
                                <option value="">Select an account</option>
                                {accountOptions()}
                            </select>
                        </label>
                    )}

                    {needsDestination && (
                        <label>
                            To account
                            <select required value={destination}
                                    onChange={(event) => setDestination(event.target.value)}>
                                <option value="">Select an account</option>
                                {accountOptions()}
                            </select>
                        </label>
                    )}

                    <label>
                        Amount (₹)
                        <input
                            required
                            type="number"
                            min="0.01"
                            max="9999999999999.99"
                            step="0.01"
                            value={amount}
                            onChange={(event) => setAmount(event.target.value)}
                        />
                    </label>
                </fieldset>

                <button type="submit" disabled={sending || activeAccounts.length === 0}>
                    {sending ? "Submitting…" : retrying ? "Retry same request" : "Submit transaction"}
                </button>
            </form>

            {result && (
                <div role="status">
                    <p>{result.status && <strong>{result.status} · </strong>}{result.message}</p>
                    {result.transactionId && <p>Transaction ID: {result.transactionId}</p>}
                </div>
            )}
        </section>
    );
}