(function () {
    "use strict";

    var STATUS_BADGES = {
        "RECEIVED": "badge-info",
        "ADDRESS_VALID": "badge-info",
        "VALID": "badge-ok",
        "NOTIFIED": "badge-ok",
        "SENT": "badge-ok",
        "COMPLETED": "badge-ok",
        "WORKFLOW_EXECUTION_STATUS_COMPLETED": "badge-ok",
        "WORKFLOW_EXECUTION_STATUS_RUNNING": "badge-info",
        "PENDING": "badge-warn",
        "INVALID": "badge-err",
        "INVALID_ADDRESS": "badge-err",
        "VALIDATION_UNAVAILABLE": "badge-err",
        "NOTIFICATION_NOT_SENT": "badge-err",
        "FAILED": "badge-err"
    };

    function badge(status) {
        if (!status) { return ""; }
        var cls = STATUS_BADGES[status];
        if (!cls) { return document.createTextNode(status).textContent; }
        return '<span class="badge ' + cls + '">' + esc(status) + '</span>';
    }

    function esc(v) {
        return String(v == null ? "" : v)
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;");
    }

    // New Order page line item controls
    var addBtn = document.getElementById("add-item");
    var itemsContainer = document.getElementById("line-items");
    if (addBtn && itemsContainer) {
        addBtn.addEventListener("click", function () {
            var row = document.createElement("div");
            row.className = "line-item-row";
            row.innerHTML =
                '<input type="text" name="sku" required placeholder="SKU">' +
                '<input type="number" name="quantity" required min="1" step="1" value="1">' +
                '<button type="button" class="btn-secondary remove-item">Remove</button>';
            itemsContainer.appendChild(row);
        });
        itemsContainer.addEventListener("click", function (e) {
            if (e.target && e.target.classList.contains("remove-item")) {
                var rows = itemsContainer.querySelectorAll(".line-item-row");
                if (rows.length > 1) {
                    e.target.parentElement.remove();
                }
            }
        });
    }

    // Order Status page (loaded once + manual Refresh, no polling loop)
    var statusRoot = document.getElementById("order-status-page");
    if (statusRoot) {
        var orderId = statusRoot.getAttribute("data-order-id");
        var loadStatus = function () {
            fetch("/eflow/api/orders/" + encodeURIComponent(orderId))
                .then(function (r) {
                    if (!r.ok) { throw new Error("HTTP " + r.status); }
                    return r.json();
                })
                .then(function (data) {
                    document.getElementById("status-error").classList.add("hidden");
                    var o = data.order || {};
                    document.getElementById("order-summary").innerHTML =
                        "<p><strong>Order:</strong> " + esc(o.order_number) +
                        " | <strong>Account:</strong> " + esc(o.customer_account) +
                        " | <strong>Amount:</strong> $" + esc(o.amount) +
                        " | <strong>Status:</strong> " + badge(o.status) + "</p>";

                    var wf1 = data.liveWorkflowWf01 || {};
                    var wf2 = data.liveWorkflowWf02 || {};
                    document.getElementById("temporal-state").innerHTML =
                        "<p><strong>WF-01 (" + esc(wf1.workflowId) + "):</strong> " + badge(wf1.executionStatus) +
                        " outcome=" + badge(wf1.outcome) + "</p>" +
                        "<p><strong>WF-02 (" + esc(wf2.workflowId) + "):</strong> " + badge(wf2.executionStatus) +
                        " outcome=" + badge(wf2.outcome) + "</p>";

                    var av = data.addressValidation;
                    document.getElementById("address-validation").innerHTML = av
                        ? "<p><strong>Outcome:</strong> " + badge(av.outcome) +
                          " | <strong>Normalized:</strong> " + esc(av.normalized_address) + "</p>"
                        : "<p>No address validation record.</p>";

                    var histBody = document.getElementById("history-body");
                    histBody.innerHTML = (data.history || []).map(function (h) {
                        return "<tr><td>" + esc(h.from_status || "-") + "</td><td>" + badge(h.to_status) +
                            "</td><td>" + esc(h.actor) + "</td><td>" + esc(h.changed_at) + "</td></tr>";
                    }).join("");

                    var notifBody = document.getElementById("notifications-body");
                    notifBody.innerHTML = (data.notifications || []).map(function (n) {
                        return "<tr><td>" + esc(n.notification_id) + "</td><td>" + esc(n.notification_type) +
                            "</td><td>" + esc(n.destination) + "</td><td>" + badge(n.status) +
                            "</td><td>" + esc(n.error_message || "") + "</td><td>" + esc(n.created_at) + "</td></tr>";
                    }).join("");
                })
                .catch(function (err) {
                    var box = document.getElementById("status-error");
                    box.textContent = "Failed to load order status: " + err.message;
                    box.classList.remove("hidden");
                });
        };
        var refreshBtn = document.getElementById("refresh-status");
        if (refreshBtn) { refreshBtn.addEventListener("click", loadStatus); }
        loadStatus();
    }
})();
