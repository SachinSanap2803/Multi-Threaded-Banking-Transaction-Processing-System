import React, { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";

import Sidebar from "./Sidebar.jsx";
import Header from "./Header.jsx";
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

    const [activePage, setActivePage] = useState("dashboard");
    const [isSidebarOpen, setIsSidebarOpen] = useState(false);

    // Load customer accounts from the backend.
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
                    throw new Error(
                        `Unable to load accounts (HTTP ${response.status}).`
                    );
                }

                const data = await response.json();

                if (!Array.isArray(data)) {
                    throw new Error(
                        "The accounts API returned an unexpected response."
                    );
                }

                if (!controller.signal.aborted) {
                    setAccounts(data);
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

        loadAccounts();

        return () => controller.abort();

    }, [refreshCount]);

    // Close mobile navigation when Escape is pressed
    // or the screen returns to desktop width.
    useEffect(() => {
        const desktop = window.matchMedia("(min-width: 901px)");

        function handleResize(event) {
            if (event.matches) {
                setIsSidebarOpen(false);
            }
        }

        function handleEscape(event) {
            if (event.key === "Escape") {
                setIsSidebarOpen(false);
            }
        }

        desktop.addEventListener("change", handleResize);
        window.addEventListener("keydown", handleEscape);

        return () => {
            desktop.removeEventListener("change", handleResize);
            window.removeEventListener("keydown", handleEscape);
        };
    }, []);

    // Refresh account balances and transaction history.
    function refreshData() {
        setRefreshCount((count) => count + 1);
    }

    // Handle sidebar navigation.
    function handleNavigation(page) {
        setActivePage(page);
        setIsSidebarOpen(false);

        window.scrollTo({
            top: 0,
            behavior: "instant"
        });
    }

    const showAccounts =
        activePage === "dashboard" || activePage === "accounts";

    const showTransactions =
        activePage === "dashboard" || activePage === "transactions";

    const showHistory =
        activePage === "dashboard" || activePage === "history";

    return (
        <div className="dashboard-layout">

            {/* Sidebar navigation */}
            <Sidebar
                activePage={activePage}
                onNavigate={handleNavigation}
                isOpen={isSidebarOpen}
                onClose={() => setIsSidebarOpen(false)}
            />

            {/* Main dashboard area */}
            <div
                className="dashboard-content"
                inert={isSidebarOpen}
            >

                <Header
                    activePage={activePage}
                    onMenuClick={() => setIsSidebarOpen(true)}
                    onRefresh={refreshData}
                    isRefreshing={loading}
                    isSidebarOpen={isSidebarOpen}
                    customerName="Demo Customer"
                />

                <main>

                    {/* Loading indicator */}
                    {loading && accounts.length === 0 && (
                        <p role="status">
                            Loading accounts...
                        </p>
                    )}

                    {/* Error message */}
                    {error && (
                        <div role="alert">
                            <p>{error}</p>

                            <button
                                type="button"
                                onClick={refreshData}
                            >
                                Retry
                            </button>
                        </div>
                    )}

                    {/* Account information */}
                    {showAccounts && !loading && !error && (
                        <section aria-labelledby="accounts-heading">

                            <h2 id="accounts-heading">
                                My Accounts
                            </h2>

                            {accounts.length === 0 ? (
                                <p>No accounts found.</p>
                            ) : (
                                <table aria-label="My accounts">

                                    <thead>
                                        <tr>
                                            <th scope="col">
                                                Account number
                                            </th>

                                            <th scope="col">
                                                Balance
                                            </th>

                                            <th scope="col">
                                                Status
                                            </th>
                                        </tr>
                                    </thead>

                                    <tbody>
                                        {accounts.map((account) => (
                                            <tr key={account.accountId}>

                                                <td>
                                                    {account.accountId}
                                                </td>

                                                <td>
                                                    {rupees.format(
                                                        account.balance
                                                    )}
                                                </td>

                                                <td>
                                                    {account.status}
                                                </td>

                                            </tr>
                                        ))}
                                    </tbody>

                                </table>
                            )}

                        </section>
                    )}

                    {/* Transaction form */}
                    <div hidden={!showTransactions}>

                        {!loading && !error && accounts.length === 0 && (
                            <p>
                                No accounts are available for transactions.
                            </p>
                        )}

                        {accounts.length > 0 && (
                            <TransactionForm
                                accounts={accounts}
                                onCompleted={refreshData}
                            />
                        )}

                    </div>

                    {/* Transaction history */}
                    <div hidden={!showHistory}>
                        <TransactionHistory
                            refreshCount={refreshCount}
                        />
                    </div>

                </main>

            </div>

        </div>
    );
}

createRoot(document.getElementById("root")).render(<App />);