import React, { useEffect } from "react";

import {
    CheckCircle2,
    XCircle,
    AlertTriangle,
    Info,
    Clock,
    X
} from "lucide-react";

const notificationConfig = {
    SUCCESS: {
        title: "Transaction successful",
        icon: CheckCircle2,
        className: "toast-success"
    },

    REJECTED: {
        title: "Transaction rejected",
        icon: AlertTriangle,
        className: "toast-warning"
    },

    FAILED: {
        title: "Transaction failed",
        icon: XCircle,
        className: "toast-error"
    },

    INVALID: {
        title: "Invalid transaction",
        icon: XCircle,
        className: "toast-error"
    },

    DUPLICATE: {
        title: "Duplicate transaction",
        icon: Info,
        className: "toast-warning"
    },

    BUSY: {
        title: "System busy",
        icon: Clock,
        className: "toast-warning"
    },

    UNCONFIRMED: {
        title: "Confirmation pending",
        icon: AlertTriangle,
        className: "toast-warning"
    }
};

const DEFAULT_DURATION = 5000;

export default function ToastNotification({
    notification,
    onClose
}) {
    useEffect(() => {
        if (!notification) {
            return;
        }

        // Keep uncertain transaction outcomes visible.
        if (notification.status === "UNCONFIRMED") {
            return;
        }

        const timer = setTimeout(() => {
            onClose();
        }, DEFAULT_DURATION);

        return () => clearTimeout(timer);

    }, [notification, onClose]);

    if (!notification) {
        return null;
    }

    const config = notificationConfig[notification.status] ?? {
        title: "Transaction update",
        icon: Info,
        className: "toast-info"
    };

    const Icon = config.icon;

    const isError =
        notification.status === "FAILED" ||
        notification.status === "INVALID" ||
        notification.status === "UNCONFIRMED";

    return (
        <div className="toast-container">

            <div
                className={`toast-notification ${config.className}`}
                role={isError ? "alert" : "status"}
                aria-atomic="true"
            >

                {/* Notification icon */}
                <div className="toast-icon">

                    <Icon
                        size={24}
                        strokeWidth={2}
                        aria-hidden="true"
                    />

                </div>

                {/* Notification content */}
                <div className="toast-content">

                    <h3 className="toast-title">
                        {config.title}
                    </h3>

                    <p className="toast-message">
                        {notification.message}
                    </p>

                    {notification.transactionId && (
                        <span className="toast-reference">
                            Ref: {notification.transactionId.slice(0, 8)}
                            …
                        </span>
                    )}

                </div>

                {/* Close button */}
                <button
                    type="button"
                    className="toast-close"
                    onClick={onClose}
                    aria-label="Close notification"
                >
                    <X size={18} aria-hidden="true" />
                </button>

                {/* Automatic dismissal progress bar */}
                {notification.status !== "UNCONFIRMED" && (
                    <div
                        className="toast-progress"
                        aria-hidden="true"
                        style={{
                            animationDuration: `${DEFAULT_DURATION}ms`
                        }}
                    />
                )}

            </div>

        </div>
    );
}