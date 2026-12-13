import React from "react";
import {
    Landmark,
    LayoutDashboard,
    Wallet,
    ArrowLeftRight,
    History,
    X
} from "lucide-react";

const navigationItems = [
    {
        id: "dashboard",
        label: "Dashboard",
        icon: LayoutDashboard
    },
    {
        id: "accounts",
        label: "My Accounts",
        icon: Wallet
    },
    {
        id: "transactions",
        label: "Make Transaction",
        icon: ArrowLeftRight
    },
    {
        id: "history",
        label: "Transaction History",
        icon: History
    }
];

export default function Sidebar({
    activePage,
    onNavigate,
    isOpen,
    onClose
}) {
    return (
        <>
            {isOpen && (
                <button
                    type="button"
                    className="sidebar-overlay"
                    onClick={onClose}
                    aria-label="Close navigation"
                />
            )}

            <aside
                id="dashboard-sidebar"
                className={`sidebar ${isOpen ? "sidebar-open" : ""}`}
            >
                <div className="sidebar-header">
                    <div className="sidebar-brand">
                        <div className="brand-icon">
                            <Landmark size={26} aria-hidden="true" />
                        </div>

                        <span className="brand-name">
                            Nexa<span>Bank</span>
                        </span>
                    </div>

                    <button
                        type="button"
                        className="sidebar-close"
                        onClick={onClose}
                        aria-label="Close sidebar"
                    >
                        <X size={22} aria-hidden="true" />
                    </button>
                </div>

                <nav
                    className="sidebar-navigation"
                    aria-label="Main navigation"
                >
                    <p className="sidebar-menu-title">
                        Main Menu
                    </p>

                    {navigationItems.map((item) => {
                        const Icon = item.icon;
                        const isActive = activePage === item.id;

                        return (
                            <button
                                key={item.id}
                                type="button"
                                className={`sidebar-item ${
                                    isActive ? "active" : ""
                                }`}
                                aria-current={isActive ? "page" : undefined}
                                onClick={() => {
                                    onNavigate(item.id);
                                    onClose();
                                }}
                            >
                                <Icon
                                    size={20}
                                    strokeWidth={1.8}
                                    aria-hidden="true"
                                />

                                <span>{item.label}</span>
                            </button>
                        );
                    })}
                </nav>

                <div className="sidebar-footer">
                    <div className="sidebar-profile">
                        <div className="profile-avatar">
                            DC
                        </div>

                        <div className="profile-details">
                            <span className="profile-name">
                                Demo Customer
                            </span>

                            <span className="profile-role">
                                Personal Banking
                            </span>
                        </div>
                    </div>
                </div>
            </aside>
        </>
    );
}