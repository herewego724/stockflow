(() => {
    "use strict";

    const panel = document.querySelector("#stock-history");
    const rows = document.querySelector("#history-rows");
    const table = document.querySelector("#history-table-wrap");
    const state = document.querySelector("#history-state");
    const pagination = document.querySelector("#history-pagination");
    const previous = document.querySelector("#history-previous");
    const next = document.querySelector("#history-next");
    const retry = document.querySelector("#history-retry");
    const size = document.querySelector("#history-size");
    const count = document.querySelector("#history-count");
    const exportButton = document.querySelector("#history-export");
    const numbers = new Intl.NumberFormat("ko-KR");
    const dates = new Intl.DateTimeFormat("ko-KR", {
        timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit",
        hour: "2-digit", minute: "2-digit", second: "2-digit", hour12: false
    });
    const types = new Map([
        ["INITIAL", { label: "초기 재고", sign: "", className: "initial" }],
        ["INCREASE", { label: "입고", sign: "+", className: "increase" }],
        ["DECREASE", { label: "출고", sign: "−", className: "decrease" }]
    ]);
    let productId = null;
    let busy = false;
    let loaded = false;
    let activePage = 0;
    let requestedPage = 0;
    let totalPages = 0;
    let generation = 0;
    let controller = null;
    let exportRows = [];

    class HttpFailure extends Error {
        constructor(status) { super("Request failed"); this.status = status; }
    }

    function updateControls() {
        panel.setAttribute("aria-busy", String(busy));
        size.disabled = busy || !productId;
        retry.disabled = busy;
        previous.disabled = busy || !loaded || activePage === 0;
        next.disabled = busy || !loaded || activePage + 1 >= totalPages;
        exportButton.disabled = busy || !loaded || !productId || exportRows.length === 0;
    }

    function showState(heading, description, canRetry = false) {
        rows.replaceChildren();
        table.hidden = true;
        pagination.hidden = true;
        state.hidden = false;
        document.querySelector("#history-state-heading").textContent = heading;
        document.querySelector("#history-state-description").textContent = description;
        retry.hidden = !canRetry;
        loaded = false;
        exportRows = [];
    }

    function clearHistory() {
        generation++;
        controller?.abort();
        controller = null;
        productId = null;
        exportRows = [];
        busy = false;
        loaded = false;
        activePage = 0;
        totalPages = 0;
        panel.hidden = true;
        rows.replaceChildren();
        count.textContent = "—";
        pagination.hidden = true;
        document.querySelector("#history-range").textContent = "";
        document.querySelector("#history-page-status").textContent = "";
        updateControls();
    }

    function cell(label, value, className = "") {
        const td = document.createElement("td");
        td.dataset.label = label;
        td.className = className;
        td.textContent = value;
        return td;
    }

    function render(data) {
        activePage = data.page;
        totalPages = data.totalPages;
        count.textContent = numbers.format(data.totalElements);
        if (data.content.length === 0) {
            showState("등록된 재고 이력이 없습니다.", "입출고 이력이 생기면 이곳에서 확인할 수 있어요.");
            return;
        }
        const fragment = document.createDocumentFragment();
        const csvRows = [];
        for (const movement of data.content) {
            const type = types.get(movement.type);
            const date = new Date(movement.createdAt);
            if (!type || typeof movement.createdAt !== "string" || Number.isNaN(date.getTime())) {
                throw new Error("Invalid stock movement");
            }
            const tr = document.createElement("tr");
            csvRows.push([`#${movement.id}`, `#${productId}`, dates.format(date), type.label,
                String(movement.quantity), String(movement.beforeQuantity), String(movement.afterQuantity)]);
            const dateCell = cell("기록 일시", "");
            const time = document.createElement("time");
            time.dateTime = date.toISOString();
            time.textContent = dates.format(date);
            dateCell.append(time);
            const typeCell = cell("구분", "");
            const badge = document.createElement("span");
            badge.className = `movement-badge ${type.className}`;
            badge.textContent = type.label;
            typeCell.append(badge);
            tr.append(dateCell, typeCell,
                cell("변경 수량", `${type.sign}${numbers.format(movement.quantity)}개`, "numeric"),
                cell("변경 전", `${numbers.format(movement.beforeQuantity)}개`, "numeric"),
                cell("변경 후", `${numbers.format(movement.afterQuantity)}개`, "numeric"));
            fragment.append(tr);
        }
        rows.replaceChildren(fragment);
        exportRows = csvRows;
        state.hidden = true;
        table.hidden = false;
        pagination.hidden = false;
        const first = data.page * data.size + 1;
        const last = first + data.content.length - 1;
        document.querySelector("#history-range").textContent = `전체 ${numbers.format(data.totalElements)}건 중 ${numbers.format(first)}–${numbers.format(last)}건`;
        document.querySelector("#history-page-status").textContent = `${numbers.format(data.page + 1)} / ${numbers.format(data.totalPages)} 페이지`;
        loaded = true;
    }

    async function fetchPage(page, signal) {
        const response = await fetch(`/api/products/${productId}/stock/movements?page=${page}&size=${size.value}`, {
            credentials: "same-origin", cache: "no-store", headers: { Accept: "application/json" }, signal
        });
        if (!response.ok) throw new HttpFailure(response.status);
        const data = JSON.parse(await response.text(), (key, value, context) => {
            if (["id", "totalElements"].includes(key) && typeof value === "number" && !Number.isSafeInteger(value)) {
                if (!context?.source) throw new Error("Unsupported integer precision");
                return BigInt(context.source);
            }
            return value;
        });
        if (!Array.isArray(data.content) || !Number.isInteger(data.page) || data.page < 0
                || !Number.isInteger(data.totalPages) || data.totalPages < 0) {
            throw new Error("Invalid movement page");
        }
        return data;
    }

    async function loadPage(page) {
        if (busy || !productId) return;
        const currentGeneration = generation;
        const requestController = new AbortController();
        controller = requestController;
        const timeout = setTimeout(() => requestController.abort(), 10000);
        requestedPage = page;
        busy = true;
        count.textContent = "—";
        showState("이력을 불러오는 중이에요.", "잠시만 기다려 주세요.");
        updateControls();
        try {
            let data = await fetchPage(page, requestController.signal);
            if (currentGeneration !== generation) return;
            if (page > 0 && page >= data.totalPages) {
                requestedPage = Math.max(0, data.totalPages - 1);
                data = await fetchPage(requestedPage, requestController.signal);
                if (currentGeneration !== generation) return;
                if (data.page > 0 && data.page >= data.totalPages) throw new Error("Page changed again");
            }
            render(data);
        } catch (error) {
            if (currentGeneration !== generation) return;
            if (error instanceof HttpFailure && error.status === 401) {
                window.dispatchEvent(new CustomEvent("stockflow:authentication-required"));
            } else if (error instanceof HttpFailure && error.status === 404) {
                window.dispatchEvent(new CustomEvent("stockflow:product-missing"));
            } else if (error instanceof HttpFailure && error.status === 403) {
                showState("이력을 조회할 권한이 없습니다.", "계정 정보를 확인한 뒤 다시 시도해 주세요.", true);
            } else {
                showState("재고 이력을 불러오지 못했습니다.", "서버 연결 상태를 확인하고 다시 시도해 주세요.", true);
            }
        } finally {
            clearTimeout(timeout);
            if (currentGeneration === generation) {
                busy = false;
                controller = null;
                updateControls();
            }
        }
    }

    window.addEventListener("stockflow:product-cleared", clearHistory);
    window.addEventListener("stockflow:product-ready", event => {
        clearHistory();
        productId = event.detail.productId;
        panel.hidden = false;
        loadPage(0);
    });
    previous.addEventListener("click", () => loadPage(Math.max(0, activePage - 1)));
    next.addEventListener("click", () => loadPage(activePage + 1));
    retry.addEventListener("click", () => loadPage(requestedPage));
    size.addEventListener("change", () => loadPage(0));
    exportButton.addEventListener("click", () => {
        if (busy || !loaded || !productId || exportRows.length === 0) return;
        const heading = ["기록 번호", "상품 번호", "기록 일시 (한국 시간)", "구분", "처리 수량", "변경 전 재고", "변경 후 재고"];
        const csv = "\uFEFF" + [heading, ...exportRows]
            .map(row => row.map(value => `"${value.replaceAll('"', '""')}"`).join(","))
            .join("\r\n") + "\r\n";
        const url = URL.createObjectURL(new Blob([csv], { type: "text/csv;charset=utf-8" }));
        const link = document.createElement("a");
        link.href = url;
        link.download = `stockflow-history-${productId}-page-${activePage + 1}.csv`;
        document.body.append(link);
        link.click();
        link.remove();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
    });
})();
