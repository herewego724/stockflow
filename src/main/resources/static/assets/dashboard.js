(() => {
    "use strict";
    const content = document.querySelector("#dashboard-content");
    const state = document.querySelector("#dashboard-state");
    const refresh = document.querySelector("#refresh-button");
    const retry = document.querySelector("#retry-button");
    const login = document.querySelector("#login-link");
    const rows = document.querySelector("#recent-rows");
    const numbers = new Intl.NumberFormat("ko-KR");
    const dates = new Intl.DateTimeFormat("ko-KR", { timeZone: "Asia/Seoul", year: "numeric", month: "2-digit",
        day: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit", hour12: false });
    let busy = false;
    let authRequired = false;

    class HttpFailure extends Error {
        constructor(status) { super("Request failed"); this.status = status; }
    }

    function showState(heading, description, canRetry = false) {
        content.hidden = true;
        rows.replaceChildren();
        for (const id of ["total-products", "out-of-stock", "total-stock", "dashboard-updated"]) document.getElementById(id).textContent = "";
        state.hidden = false;
        document.querySelector("#state-heading").textContent = heading;
        document.querySelector("#state-description").textContent = description;
        retry.hidden = !canRetry;
        login.hidden = true;
    }

    function controls() {
        content.setAttribute("aria-busy", String(busy));
        refresh.disabled = busy || authRequired;
        retry.disabled = busy;
    }

    async function request(path) {
        const response = await fetch(path, { credentials: "same-origin", cache: "no-store",
            signal: AbortSignal.timeout(10000), headers: { Accept: "application/json" } });
        if (!response.ok) throw new HttpFailure(response.status);
        return response;
    }

    function cell(label, value, className = "") {
        const td = document.createElement("td");
        td.dataset.label = label;
        td.className = className;
        td.textContent = value;
        return td;
    }

    function formattedDate(value) {
        const date = new Date(value);
        if (typeof value !== "string" || Number.isNaN(date.getTime())) throw new Error("Invalid date");
        return dates.format(date);
    }

    function render(data) {
        if (!data.metrics || !Array.isArray(data.recentMovements) || data.recentMovements.length > 10) throw new Error("Invalid dashboard response");
        for (const [key, id] of [["totalProducts", "total-products"], ["outOfStockProducts", "out-of-stock"], ["totalStockQuantity", "total-stock"]]) {
            const value = data.metrics[key];
            if (!(typeof value === "bigint" || Number.isSafeInteger(value)) || value < 0) throw new Error("Invalid summary");
            document.getElementById(id).textContent = numbers.format(value);
        }
        const fragment = document.createDocumentFragment();
        for (const movement of data.recentMovements) {
            if (!["INCREASE", "DECREASE"].includes(movement.type) || !/^[1-9]\d{0,18}$/.test(String(movement.productId))
                    || BigInt(movement.productId) > 9223372036854775807n || typeof movement.productName !== "string") throw new Error("Invalid movement");
            const incoming = movement.type === "INCREASE";
            const tr = document.createElement("tr");
            const nameCell = cell("상품명", "");
            const link = document.createElement("a");
            link.className = "product-name-link";
            link.href = `/product.html?id=${movement.productId}&return=dashboard`;
            link.textContent = movement.productName;
            link.setAttribute("aria-label", `${movement.productName} 상세 보기`);
            nameCell.append(link);
            const typeCell = cell("구분", "");
            const badge = document.createElement("span");
            badge.className = `movement-badge ${incoming ? "increase" : "decrease"}`;
            badge.textContent = incoming ? "입고" : "출고";
            typeCell.append(badge);
            const timeCell = cell("처리 일시", "");
            const time = document.createElement("time");
            time.textContent = formattedDate(movement.createdAt);
            time.dateTime = movement.createdAt;
            timeCell.append(time);
            tr.append(nameCell, typeCell, cell("처리 수량", `${incoming ? "+" : "−"}${numbers.format(movement.quantity)}개`, "numeric"),
                cell("변경 전 → 후", `${numbers.format(movement.beforeQuantity)} → ${numbers.format(movement.afterQuantity)}개`, "numeric"), timeCell);
            fragment.append(tr);
        }
        rows.replaceChildren(fragment);
        document.querySelector("#recent-empty").hidden = data.recentMovements.length !== 0;
        document.querySelector("#recent-table-wrap").hidden = data.recentMovements.length === 0;
        document.querySelector("#dashboard-updated").textContent = `마지막 조회 ${formattedDate(data.generatedAt)} · 한국 시간`;
        state.hidden = true;
        content.hidden = false;
    }

    async function load() {
        if (busy) return;
        busy = true;
        authRequired = false;
        showState("대시보드를 불러오는 중이에요.", "잠시만 기다려 주세요.");
        controls();
        try {
            const member = await (await request("/api/auth/me")).json();
            document.querySelector("#account-name").textContent = member.name;
            document.querySelector("#account-role").textContent = member.role === "ADMIN" ? "관리자" : "일반 회원";
            const response = await request("/api/dashboard");
            const data = JSON.parse(await response.text(), (key, value, context) => {
                if (["id", "productId", "totalProducts", "outOfStockProducts", "totalStockQuantity"].includes(key)
                        && typeof value === "number" && !Number.isSafeInteger(value)) {
                    if (!context?.source) throw new Error("Unsupported integer precision");
                    return BigInt(context.source);
                }
                return value;
            });
            render(data);
        } catch (error) {
            if (error instanceof HttpFailure && error.status === 401) {
                authRequired = true;
                document.querySelector("#account-name").textContent = "내 계정";
                document.querySelector("#account-role").textContent = "";
                showState("로그인이 필요합니다.", "로그인한 뒤 재고 현황을 확인해 주세요.");
                login.hidden = false;
            } else if (error instanceof HttpFailure && error.status === 403) {
                showState("대시보드를 조회할 권한이 없습니다.", "계정 정보를 확인한 뒤 다시 시도해 주세요.", true);
            } else {
                showState("대시보드를 불러오지 못했습니다.", "서버 연결 상태를 확인하고 다시 시도해 주세요.", true);
            }
        } finally { busy = false; controls(); }
    }

    refresh.addEventListener("click", load);
    retry.addEventListener("click", load);
    window.addEventListener("pageshow", event => { if (event.persisted) load(); });
    load();
})();
