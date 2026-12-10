import React, { useEffect, useState } from "react";

const rupees = new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR"
});

const dateTime = new Intl.DateTimeFormat("en-IN", {
    dateStyle: "medium",
    timeStyle: "short"
});

export default function TransactionHistory({ refreshCount = 0 }) {
    const [transactions, setTransactions] = useState([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");

    useEffect(() => {
        const controller = new AbortController();

        async function loadHistory() {
            setLoading(true);
            setError("");

            try {
                const response = await fetch("/api/transactions", {
                    signal: controller.signal
                });

                if (!response.ok) {
                    throw new Error(`Could not load history (HTTP ${response.status}).`);
                }

                const data = await response.json();
                if (!Array.isArray(data)) {
                    throw new Error("The history API returned an unexpected response.");
                }

                if (!controller.signal.aborted) {
                    setTransactions(data);
                }
            } catch (err) {
                if (!controller.signal.aborted) {
                    setError(err.message);
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);
                }
            }
        }

        loadHistory();
        return () => controller.abort();
    }, [refreshCount]);

    return (
        <section aria-labelledby="history-heading">
            <h2 id="history-heading">Recent transactions</h2>

            {loading && <p role="status">Loading transaction history…</p>}
            {error && <p role="alert">{error}</p>}

            {!loading && !error && transactions.length === 0 && (
                <p>No transactions yet.</p>
            )}

            {!loading && !error && transactions.length > 0 && (
                <table aria-labelledby="history-heading">
                    <thead>
                        <tr>
                            <th scope="col">Date</th>
                            <th scope="col">Transaction ID</th>
                            <th scope="col">Operation</th>
                            <th scope="col">From</th>
                            <th scope="col">To</th>
                            <th scope="col">Amount</th>
                            <th scope="col">Status</th>
                            <th scope="col">Reason</th>
                        </tr>
                    </thead>
                    <tbody>
                        {transactions.map((transaction) => (
                            <tr key={transaction.transactionId}>
                                <td>{dateTime.format(new Date(transaction.createdAt))}</td>
                                <td>{transaction.transactionId}</td>
                                <td>{transaction.type}</td>
                                <td>{transaction.sourceAccountId ?? "—"}</td>
                                <td>{transaction.destinationAccountId ?? "—"}</td>
                                <td>{rupees.format(transaction.amount)}</td>
                                <td>{transaction.status}</td>
                                <td>{transaction.reason ?? "—"}</td>
                            </tr>
                        ))}
                    </tbody>
                </table>
            )}
        </section>
    );
}