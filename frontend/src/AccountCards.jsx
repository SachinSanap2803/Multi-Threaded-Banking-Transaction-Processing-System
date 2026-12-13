import React, { useState } from "react";

import {
    Wallet,
    Eye,
    EyeOff,
    Landmark,
    CreditCard,
    CheckCircle2,
    CircleAlert
} from "lucide-react";

const rupees = new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
});

export default function AccountCards({ accounts }) {
    const [showBalance, setShowBalance] = useState(true);

    // Calculate the total in paise to reduce rounding errors.
    const totalBalancePaise = accounts.reduce(
        (total, account) =>
            total + Math.round(Number(account.balance) * 100),
        0
    );

    const totalBalance = totalBalancePaise / 100;

    const activeAccounts = accounts.filter(
        (account) => account.status === "ACTIVE"
    ).length;

    function formatBalance(balance) {
        return showBalance
            ? rupees.format(balance)
            : "₹ ••••••";
    }

    function formatAccountNumber(accountId) {
        return String(accountId).slice(-4);
    }

    if (accounts.length === 0) {
        return (
            <section className="empty-accounts">
                <Landmark size={40} aria-hidden="true" />
                <h2>No accounts found</h2>
                <p>You currently have no linked bank accounts.</p>
            </section>
        );
    }

    return (
        <div className="account-overview">

            {/* Total balance overview */}
            <div className="total-balance-card">

                <div className="balance-card-content">

                    <div className="balance-card-heading">

                        <div className="balance-label">
                            <Wallet size={22} aria-hidden="true" />
                            <span>Total Balance</span>
                        </div>

                        <button
                            type="button"
                            className="balance-toggle"
                            onClick={() => setShowBalance(
                                (visible) => !visible
                            )}
                            aria-label={
                                showBalance
                                    ? "Hide account balances"
                                    : "Show account balances"
                            }
                            title={
                                showBalance
                                    ? "Hide balances"
                                    : "Show balances"
                            }
                        >
                            {showBalance ? (
                                <Eye size={21} aria-hidden="true" />
                            ) : (
                                <EyeOff size={21} aria-hidden="true" />
                            )}
                        </button>

                    </div>

                    <div className="total-balance-amount">
                        {formatBalance(totalBalance)}
                    </div>

                    <div className="balance-card-footer">

                        <span>
                            {accounts.length} linked
                            {accounts.length === 1
                                ? " account"
                                : " accounts"}
                        </span>

                        <span className="balance-footer-divider">
                            •
                        </span>

                        <span>
                            {activeAccounts} active
                        </span>

                    </div>

                </div>

                <div
                    className="balance-decoration"
                    aria-hidden="true"
                >
                    <Landmark size={110} strokeWidth={1.2} />
                </div>

            </div>

            {/* Individual account cards */}
            <div className="accounts-heading">

                <h2>My Accounts</h2>

                <span className="account-count">
                    {accounts.length}
                </span>

            </div>

            <div className="account-cards-grid">

                {accounts.map((account, index) => {
                    const isActive = account.status === "ACTIVE";

                    return (
                        <article
                            key={account.accountId}
                            className={`account-card ${
                                index % 2 === 0
                                    ? "account-card-blue"
                                    : "account-card-teal"
                            }`}
                        >
                            <div className="account-card-header">

                                <div className="account-card-icon">
                                    <CreditCard
                                        size={24}
                                        aria-hidden="true"
                                    />
                                </div>

                                <span
                                    className={`account-status ${
                                        isActive
                                            ? "status-active"
                                            : "status-inactive"
                                    }`}
                                >
                                    {isActive ? (
                                        <CheckCircle2
                                            size={14}
                                            aria-hidden="true"
                                        />
                                    ) : (
                                        <CircleAlert
                                            size={14}
                                            aria-hidden="true"
                                        />
                                    )}

                                    {isActive ? "Active" : "Inactive"}

                                </span>

                            </div>

                            <div className="account-card-body">

                                <h3 className="account-number">
                                    Account ending in{" "}
                                    {formatAccountNumber(
                                        account.accountId
                                    )}
                                </h3>

                                <p className="account-balance-label">
                                    Account balance
                                </p>

                                <div className="account-balance-amount">
                                    {formatBalance(account.balance)}
                                </div>

                            </div>

                            <div className="account-card-footer">

                                <Landmark
                                    size={16}
                                    aria-hidden="true"
                                />

                                <span>NexaBank</span>

                                <span className="account-currency">
                                    INR
                                </span>

                            </div>

                        </article>
                    );
                })}

            </div>

        </div>
    );
}