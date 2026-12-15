import React, { useEffect, useState } from "react";

import {
    Search,
    ArrowDownLeft,
    ArrowUpRight,
    ArrowLeftRight,
    ChevronLeft,
    ChevronRight,
    CheckCircle2,
    XCircle,
    AlertCircle,
    Clock,
    History,
    FilterX,
    LoaderCircle
} from "lucide-react";

const rupees = new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
});

const dateFormatter = new Intl.DateTimeFormat("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric"
});

const timeFormatter = new Intl.DateTimeFormat("en-IN", {
    hour: "2-digit",
    minute: "2-digit",
    hour12: true
});

const ITEMS_PER_PAGE = 5;

const operationConfig = {
    DEPOSIT: {
        label: "Deposit",
        icon: ArrowDownLeft,
        className: "history-deposit"
    },
    WITHDRAWAL: {
        label: "Withdrawal",
        icon: ArrowUpRight,
        className: "history-withdrawal"
    },
    TRANSFER: {
        label: "Transfer",
        icon: ArrowLeftRight,
        className: "history-transfer"
    }
};

const statusConfig = {
    SUCCESS: {
        label: "Success",
        icon: CheckCircle2,
        className: "history-success"
    },
    REJECTED: {
        label: "Rejected",
        icon: XCircle,
        className: "history-rejected"
    },
    FAILED: {
        label: "Failed",
        icon: AlertCircle,
        className: "history-failed"
    },
    PENDING: {
        label: "Pending",
        icon: Clock,
        className: "history-pending"
    }
};

export default function TransactionHistory({ refreshCount = 0 }) {

    const [transactions, setTransactions] = useState([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");

    const [search, setSearch] = useState("");
    const [operationFilter, setOperationFilter] = useState("ALL");
    const [statusFilter, setStatusFilter] = useState("ALL");
    const [currentPage, setCurrentPage] = useState(1);

    // Fetch recent transactions from the backend.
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
                    throw new Error(
                        `Could not load history (HTTP ${response.status}).`
                    );
                }

                const data = await response.json();

                if (!Array.isArray(data)) {
                    throw new Error(
                        "The history API returned an unexpected response."
                    );
                }

                if (!controller.signal.aborted) {
                    setTransactions(data);
                    setCurrentPage(1);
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

    // Search and filter transactions.
    const searchText = search.trim().toLowerCase();

    const filteredTransactions = transactions.filter(
        (transaction) => {

            const matchesSearch =
                transaction.transactionId
                    .toLowerCase()
                    .includes(searchText) ||

                String(transaction.sourceAccountId ?? "")
                    .includes(searchText) ||

                String(transaction.destinationAccountId ?? "")
                    .includes(searchText);

            const matchesOperation =
                operationFilter === "ALL" ||
                transaction.type === operationFilter;

            const matchesStatus =
                statusFilter === "ALL" ||
                transaction.status === statusFilter;

            return matchesSearch &&
                matchesOperation &&
                matchesStatus;
        }
    );

    // Pagination.
    const totalPages = Math.ceil(
        filteredTransactions.length / ITEMS_PER_PAGE
    );

    const startIndex = (currentPage - 1) * ITEMS_PER_PAGE;

    const paginatedTransactions = filteredTransactions.slice(
        startIndex,
        startIndex + ITEMS_PER_PAGE
    );

    const hasFilters =
        search !== "" ||
        operationFilter !== "ALL" ||
        statusFilter !== "ALL";

    function clearFilters() {
        setSearch("");
        setOperationFilter("ALL");
        setStatusFilter("ALL");
        setCurrentPage(1);
    }

    function renderOperation(type) {
        const operation = operationConfig[type];

        if (!operation) {
            return type;
        }

        const Icon = operation.icon;

        return (
            <div className="history-operation">

                <span
                    className={`history-operation-icon ${operation.className}`}
                >
                    <Icon size={18} aria-hidden="true" />
                </span>

                <span>{operation.label}</span>

            </div>
        );
    }

    function renderStatus(status) {
        const configuration = statusConfig[status];

        if (!configuration) {
            return status;
        }

        const Icon = configuration.icon;

        return (
            <span
                className={`history-status ${configuration.className}`}
            >
                <Icon size={14} aria-hidden="true" />

                {configuration.label}
            </span>
        );
    }

    function renderDate(createdAt) {
        const date = new Date(createdAt);

        if (!createdAt || Number.isNaN(date.getTime())) {
            return "—";
        }

        return (
            <div className="history-date">

                <span className="history-date-value">
                    {dateFormatter.format(date)}
                </span>

                <span className="history-time-value">
                    {timeFormatter.format(date)}
                </span>

            </div>
        );
    }

    return (
        <section
            className="history-section"
            aria-labelledby="history-heading"
        >

            {/* Transaction history heading */}
            <div className="history-header">

                <div className="history-heading-group">

                    <h2 id="history-heading">
                        Recent Transactions
                    </h2>

                    {!loading && !error && (
                        <span className="history-count">
                            {filteredTransactions.length}
                        </span>
                    )}

                </div>

            </div>

            {/* Search and filters */}
            <div className="history-toolbar">

                <div className="history-search">

                    <Search
                        size={19}
                        className="history-search-icon"
                        aria-hidden="true"
                    />

                    <input
                        type="search"
                        placeholder="Search transaction ID or account..."
                        aria-label="Search transaction ID or account"
                        value={search}
                        onChange={(event) => {
                            setSearch(event.target.value);
                            setCurrentPage(1);
                        }}
                    />

                </div>

                <div className="history-filters">

                    <select
                        aria-label="Filter by operation"
                        value={operationFilter}
                        onChange={(event) => {
                            setOperationFilter(event.target.value);
                            setCurrentPage(1);
                        }}
                    >
                        <option value="ALL">
                            All operations
                        </option>

                        <option value="DEPOSIT">
                            Deposit
                        </option>

                        <option value="WITHDRAWAL">
                            Withdrawal
                        </option>

                        <option value="TRANSFER">
                            Transfer
                        </option>
                    </select>

                    <select
                        aria-label="Filter by status"
                        value={statusFilter}
                        onChange={(event) => {
                            setStatusFilter(event.target.value);
                            setCurrentPage(1);
                        }}
                    >
                        <option value="ALL">
                            All statuses
                        </option>

                        <option value="SUCCESS">
                            Success
                        </option>

                        <option value="REJECTED">
                            Rejected
                        </option>

                        <option value="FAILED">
                            Failed
                        </option>

                        <option value="PENDING">
                            Pending
                        </option>
                    </select>

                    {hasFilters && (
                        <button
                            type="button"
                            className="history-clear-button"
                            onClick={clearFilters}
                        >
                            <FilterX size={17} aria-hidden="true" />
                            Clear filters
                        </button>
                    )}

                </div>

            </div>

            {/* Loading state */}
            {loading && (
                <div className="history-loading" role="status">

                    <LoaderCircle
                        size={28}
                        className="transaction-spinner"
                        aria-hidden="true"
                    />

                    <p>Loading transaction history...</p>

                </div>
            )}

            {/* Error state */}
            {error && (
                <div role="alert">
                    {error}
                </div>
            )}

            {/* Empty history */}
            {!loading && !error && transactions.length === 0 && (
                <div className="history-empty">

                    <History size={42} aria-hidden="true" />

                    <h3>No transactions yet</h3>

                    <p>Your recent transactions will appear here.</p>

                </div>
            )}

            {/* Empty search results */}
            {!loading &&
                !error &&
                transactions.length > 0 &&
                filteredTransactions.length === 0 && (

                    <div className="history-empty">

                        <Search size={42} aria-hidden="true" />

                        <h3>No matching transactions</h3>

                        <p>Try another transaction ID or filter.</p>

                        <button
                            type="button"
                            className="history-reset-button"
                            onClick={clearFilters}
                        >
                            Clear filters
                        </button>

                    </div>
                )}

            {/* Transaction table */}
            {!loading &&
                !error &&
                filteredTransactions.length > 0 && (

                    <>
                        <div className="history-table-wrapper">

                            <table
                                className="history-table"
                                aria-labelledby="history-heading"
                            >
                                <thead>
                                    <tr>
                                        <th scope="col">Date</th>
                                        <th scope="col">Operation</th>
                                        <th scope="col">Transaction ID</th>
                                        <th scope="col">From</th>
                                        <th scope="col">To</th>
                                        <th scope="col">Amount</th>
                                        <th scope="col">Status</th>
                                        <th scope="col">Reason</th>
                                    </tr>
                                </thead>

                                <tbody>
                                    {paginatedTransactions.map(
                                        (transaction) => (

                                            <tr
                                                key={transaction.transactionId}
                                            >
                                                <td>
                                                    {renderDate(
                                                        transaction.createdAt
                                                    )}
                                                </td>

                                                <td>
                                                    {renderOperation(
                                                        transaction.type
                                                    )}
                                                </td>

                                                <td>
                                                    <span className="history-id">
                                                        {transaction.transactionId}
                                                    </span>
                                                </td>

                                                <td className="history-account">
                                                    {transaction.sourceAccountId
                                                        ?? "—"}
                                                </td>

                                                <td className="history-account">
                                                    {transaction.destinationAccountId
                                                        ?? "—"}
                                                </td>

                                                <td>
                                                    <span className="history-amount">
                                                        {rupees.format(
                                                            transaction.amount
                                                        )}
                                                    </span>
                                                </td>

                                                <td>
                                                    {renderStatus(
                                                        transaction.status
                                                    )}
                                                </td>

                                                <td className="history-reason">
                                                    {transaction.reason ?? "—"}
                                                </td>
                                            </tr>
                                        )
                                    )}
                                </tbody>

                            </table>

                        </div>

                        {/* Pagination */}
                        <div className="history-pagination">

                            <p
                                className="pagination-info"
                                aria-live="polite"
                            >
                                Showing {startIndex + 1}–
                                {Math.min(
                                    startIndex + ITEMS_PER_PAGE,
                                    filteredTransactions.length
                                )} of {filteredTransactions.length} transactions
                            </p>

                            {totalPages > 1 && (
                                <nav
                                    className="pagination-controls"
                                    aria-label="Transaction history pages"
                                >

                                    <button
                                        type="button"
                                        className="pagination-button"
                                        disabled={currentPage === 1}
                                        aria-label="Previous page"
                                        onClick={() =>
                                            setCurrentPage(
                                                (page) => page - 1
                                            )
                                        }
                                    >
                                        <ChevronLeft
                                            size={18}
                                            aria-hidden="true"
                                        />
                                    </button>

                                    {Array.from(
                                        { length: totalPages },
                                        (_, index) => index + 1
                                    ).map((page) => (

                                        <button
                                            key={page}
                                            type="button"
                                            className={`pagination-button ${
                                                currentPage === page
                                                    ? "active"
                                                    : ""
                                            }`}
                                            aria-current={
                                                currentPage === page
                                                    ? "page"
                                                    : undefined
                                            }
                                            aria-label={`Page ${page}`}
                                            onClick={() =>
                                                setCurrentPage(page)
                                            }
                                        >
                                            {page}
                                        </button>

                                    ))}

                                    <button
                                        type="button"
                                        className="pagination-button"
                                        disabled={currentPage === totalPages}
                                        aria-label="Next page"
                                        onClick={() =>
                                            setCurrentPage(
                                                (page) => page + 1
                                            )
                                        }
                                    >
                                        <ChevronRight
                                            size={18}
                                            aria-hidden="true"
                                        />
                                    </button>

                                </nav>
                            )}

                        </div>
                    </>
                )}
        </section>
    );
}