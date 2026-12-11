import React, { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import TransactionForm from "./TransactionForm.jsx";
import TransactionHistory from "./TransactionHistory.jsx";
import "./styles.css";

const rupees = new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR"
});

function App() {
    const [accounts, setAccounts] = useState([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");
    const [refreshCount, setRefreshCount] = useState(0);

    useEffect(() => {
        const controller = new AbortController();

        async function loadAccounts() {
            setLoading(true);
            setError("");

            try {
                const response = await fetch("/api/accounts", {
                    signal: controller.signal
                });

                if (!response.ok) {
                    throw new Error(`Unable to load accounts (HTTP ${response.status}).`);
                }

                const data = await response.json();
                if (!Array.isArray(data)) {
                    throw new Error("The accounts API returned an unexpected response.");
                }

                setAccounts(data);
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

        loadAccounts();
        return () => controller.abort();
    }, [refreshCount]);

    return (
        <main>
            <h1>My accounts</h1>

            {loading && <p role="status">Loading accounts…</p>}
            {error && <p role="alert">{error}</p>}

            {!loading && !error && (
                accounts.length === 0 ? (
                    <p>No accounts found.</p>
                ) : (
                    <table aria-label="My accounts">
                        <thead>
                            <tr>
                                <th scope="col">Account number</th>
                                <th scope="col">Balance</th>
                                <th scope="col">Status</th>
                            </tr>
                        </thead>
                        <tbody>
                            {accounts.map((account) => (
                                <tr key={account.accountId}>
                                    <td>{account.accountId}</td>
                                    <td>{rupees.format(account.balance)}</td>
                                    <td>{account.status}</td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                )
            )}

            {accounts.length > 0 && (
                <TransactionForm
                    accounts={accounts}
                    onCompleted={() => setRefreshCount((count) => count + 1)}
                />
            )}

            <TransactionHistory refreshCount={refreshCount} />
        </main>
    );
}

createRoot(document.getElementById("root")).render(<App />);