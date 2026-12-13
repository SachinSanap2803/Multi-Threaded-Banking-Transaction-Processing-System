import React, { useEffect, useState } from "react";

import {
    Menu,
    RefreshCw,
    CalendarDays
} from "lucide-react";

const pageTitles = {
    dashboard: "Dashboard",
    accounts: "My Accounts",
    transactions: "Make Transaction",
    history: "Transaction History"
};

function getGreeting(date) {
    const hour = date.getHours();

    if (hour < 12) {
        return "Good morning";
    }

    if (hour < 17) {
        return "Good afternoon";
    }

    return "Good evening";
}

export default function Header({
    activePage,
    onMenuClick,
    onRefresh,
    isRefreshing,
    isSidebarOpen,
    customerName = "Demo Customer"
}) {
    const [currentDate, setCurrentDate] = useState(
        () => new Date()
    );

    useEffect(() => {
        const timer = setInterval(() => {
            setCurrentDate(new Date());
        }, 60000);

        return () => clearInterval(timer);
    }, []);

    const formattedDate = currentDate.toLocaleDateString(
        "en-IN",
        {
            weekday: "long",
            day: "numeric",
            month: "long",
            year: "numeric"
        }
    );

    const initials = customerName
        .trim()
        .split(/\s+/)
        .slice(0, 2)
        .map((word) => word.charAt(0).toUpperCase())
        .join("");

    return (
        <header className="dashboard-header">

            <div className="header-left">

                <button
                    type="button"
                    className="mobile-menu-button"
                    onClick={onMenuClick}
                    aria-label="Open navigation menu"
                    aria-controls="dashboard-sidebar"
                    aria-expanded={isSidebarOpen}
                >
                    <Menu size={24} aria-hidden="true" />
                </button>

                <div className="header-title">

                    <h1>
                        {pageTitles[activePage] ?? "Dashboard"}
                    </h1>

                    <p className="header-greeting">
                        {getGreeting(currentDate)}, {customerName}!
                    </p>

                </div>

            </div>

            <div className="header-right">

                <div className="header-date">

                    <CalendarDays
                        size={18}
                        aria-hidden="true"
                    />

                    <span>{formattedDate}</span>

                </div>

                <button
                    type="button"
                    className="header-refresh"
                    onClick={onRefresh}
                    disabled={isRefreshing}
                    aria-label="Refresh account and transaction data"
                    title="Refresh data"
                >
                    <RefreshCw
                        size={20}
                        className={isRefreshing ? "spin" : ""}
                        aria-hidden="true"
                    />
                </button>

                <div className="header-divider" />

                <div className="header-profile">

                    <div
                        className="header-avatar"
                        aria-hidden="true"
                    >
                        {initials}
                    </div>

                    <div className="header-profile-info">

                        <span className="header-profile-name">
                            {customerName}
                        </span>

                        <span className="header-profile-role">
                            Personal Banking
                        </span>

                    </div>

                </div>

            </div>

        </header>
    );
}